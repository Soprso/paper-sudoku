package paper.server

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import java.util.Base64
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.nio.charset.StandardCharsets

/** Normalized event produced by either RTDN or the Voided Purchases API adapter. */
data class PlayVoidEvent(
    val eventId: String,
    val uid: String,
    val product: String,
    val purchaseToken: String,
    val reason: String,
    val signature: String = "",
    val refundedQuantity: Long = 1L,
    val packageName: String = "com.paper.sudoku",
    val nonce: String = eventId,
    val occurredAtMillis: Long = 0L,
    val expiresAtMillis: Long = 0L
)

fun interface PlayVoidVerifier {
    fun verify(event: PlayVoidEvent)
}

data class PlayVoidEnvelope(
    val eventId: String,
    val packageName: String,
    val product: String,
    val purchaseToken: String,
    val reason: String,
    val signature: String,
    val nonce: String,
    val occurredAtMillis: Long,
    val expiresAtMillis: Long
)

data class VerifiedPlayVoidPurchase(
    val uid: String,
    val product: String,
    val purchaseToken: String,
    val refundedQuantity: Long
)

/**
 * Deployment-specific boundary. The implementation must validate the Pub/Sub
 * OIDC token, expected audience/project/service account, then query the
 * Android Publisher API and return only verified purchase identity and amount.
 */
interface AuthenticatedPlayVoidAdapter {
    fun normalize(
        authorization: String?,
        expectedAudience: String,
        expectedProject: String,
        expectedServiceAccount: String,
        envelope: PlayVoidEnvelope
    ): PlayVoidEvent
}

fun interface PubSubOidcAuthenticator {
    fun verify(authorization: String?, audience: String, project: String, serviceAccount: String): Boolean
}

fun interface PlayPurchaseIdentityVerifier {
    fun verify(packageName: String, product: String, purchaseToken: String): VerifiedPlayVoidPurchase
}

/** Framework-neutral adapter used by the deployed Pub/Sub relay. */
class GooglePlayVoidAdapter(
    private val oidc: PubSubOidcAuthenticator,
    private val play: PlayPurchaseIdentityVerifier
) : AuthenticatedPlayVoidAdapter {
    override fun normalize(
        authorization: String?,
        expectedAudience: String,
        expectedProject: String,
        expectedServiceAccount: String,
        envelope: PlayVoidEnvelope
    ): PlayVoidEvent {
        ensure(expectedAudience.isNotBlank() && expectedProject.isNotBlank() &&
            expectedServiceAccount.isNotBlank(), 503, "VERIFICATION_NOT_CONFIGURED")
        ensure(oidc.verify(authorization, expectedAudience, expectedProject, expectedServiceAccount),
            401, "UNAUTHENTICATED")
        ensure(envelope.packageName == "com.paper.sudoku" &&
            envelope.eventId.matches(Regex("[A-Za-z0-9._:-]{4,128}")) &&
            envelope.nonce.matches(Regex("[A-Za-z0-9._:-]{16,128}")) &&
            envelope.occurredAtMillis > 0 && envelope.expiresAtMillis > envelope.occurredAtMillis,
            400, "INVALID_NOTIFICATION")
        val verified = play.verify(envelope.packageName, envelope.product, envelope.purchaseToken)
        ensure(verified.product == envelope.product &&
            verified.purchaseToken == envelope.purchaseToken &&
            verified.uid.isNotBlank() &&
            verified.refundedQuantity > 0, 401, "INVALID_PURCHASE")
        return PlayVoidEvent(
            eventId = envelope.eventId,
            uid = verified.uid,
            product = verified.product,
            purchaseToken = verified.purchaseToken,
            reason = envelope.reason,
            signature = envelope.signature,
            refundedQuantity = verified.refundedQuantity,
            packageName = envelope.packageName,
            nonce = envelope.nonce,
            occurredAtMillis = envelope.occurredAtMillis,
            expiresAtMillis = envelope.expiresAtMillis
        )
    }
}

internal fun canonicalPlayVoid(event: PlayVoidEvent): ByteArray =
    listOf(
        event.eventId, event.packageName, event.uid, event.product,
        event.purchaseToken, event.reason, event.refundedQuantity.toString(),
        event.nonce, event.occurredAtMillis.toString(), event.expiresAtMillis.toString()
    ).joinToString("\n").toByteArray(StandardCharsets.UTF_8)

/**
 * Authentication boundary for deployment adapters. The RTDN Pub/Sub envelope
 * and Play API lookup must be verified by the deployment adapter before this
 * reconciler is called; this HMAC form is useful for a private relay and tests.
 */
class HmacPlayVoidVerifier(
    private val secret: ByteArray,
    private val clock: Clock = Clock.systemUTC(),
    private val allowedSkewMillis: Long = 30_000L
) : PlayVoidVerifier {
    override fun verify(event: PlayVoidEvent) {
        ensure(secret.isNotEmpty(), 503, "VERIFICATION_NOT_CONFIGURED")
        ensure(event.packageName == "com.paper.sudoku" &&
            event.eventId.matches(Regex("[A-Za-z0-9._:-]{4,128}")) &&
            event.nonce.matches(Regex("[A-Za-z0-9._:-]{16,128}")) &&
            event.refundedQuantity > 0, 401, "INVALID_NOTIFICATION")
        val now = clock.millis()
        ensure(event.occurredAtMillis > 0 && event.expiresAtMillis > event.occurredAtMillis &&
            event.occurredAtMillis <= now + allowedSkewMillis &&
            event.expiresAtMillis >= now - allowedSkewMillis &&
            event.expiresAtMillis - event.occurredAtMillis <= Duration.ofMinutes(10).toMillis(),
            401, "EXPIRED_NOTIFICATION")
        val expected = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(secret, algorithm))
            Base64.getUrlEncoder().withoutPadding().encodeToString(
                doFinal(canonicalPlayVoid(event))
            )
        }
        ensure(java.security.MessageDigest.isEqual(
            expected.toByteArray(StandardCharsets.US_ASCII),
            event.signature.toByteArray(StandardCharsets.US_ASCII)
        ), 401, "INVALID_SIGNATURE")
    }
}

internal class PlayVoidReconciler(
    private val pencils: Pencils,
    private val verifier: PlayVoidVerifier
) {
    fun accept(event: PlayVoidEvent): Fields {
        verifier.verify(event)
        return pencils.voidPurchase(event.uid, event.product, event.purchaseToken, event.eventId,
            event.reason, event.refundedQuantity, event.nonce, event.occurredAtMillis, event.expiresAtMillis)
    }
}
