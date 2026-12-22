package paper.server

import kotlinx.serialization.json.*
import java.net.URI
import java.net.URLDecoder
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.net.ssl.HttpsURLConnection

internal fun interface SsvKeySource { fun get(id: String): PublicKey? }
internal sealed interface VerifiedSsv {
    data class Probe(val time: Long) : VerifiedSsv
    data class Reward(val nonce: String, val transaction: String, val time: Long) : VerifiedSsv
}

// https://developers.google.com/admob/android/ssv — sign the unmodified encoded
// query, excluding the final &signature=...&key_id=... (not the URL or path).
internal fun verifyAdMob(query: String, unit: String, keys: SsvKeySource): VerifiedSsv {
    // Log only fixed stage labels, never the callback, field names or values.
    fun invalid(stage: String, code: String = "INVALID_SSV"): Nothing {
        log("ssv_rejected", "verify", stage)
        throw Rejected(400, code)
    }
    if (query.length !in 1..4096) invalid("query_length")
    if (query.any { it.code !in 33..126 }) invalid("query_encoding")
    val signed = query.substringBefore("&signature=")
    val end = Regex("&signature=([a-zA-Z0-9_-]{80,110}={0,2})&key_id=([0-9]{1,12})")
        .matchEntire(query.drop(signed.length)) ?: invalid("signature_key_id_format")
    val key = keys.get(end.groupValues[2]) ?: throw Rejected(401, "UNKNOWN_KEY")
    val valid = runCatching {
        Signature.getInstance("SHA256withECDSA").run {
            initVerify(key)
            update(signed.toByteArray(Charsets.UTF_8))
            verify(Base64.getUrlDecoder().decode(end.groupValues[1]))
        }
    }.getOrDefault(false)
    ensure(valid, 401, "INVALID_SIGNATURE")
    val fields = mutableMapOf<String, String>()
    for (pair in signed.split('&')) {
        val name = pair.substringBefore('=')
        if ('=' !in pair) invalid("parameter_format")
        if (!name.matches(Regex("[a-z_]+"))) invalid("parameter_name")
        if (name in fields) invalid("duplicate_parameter")
        if (name == "signature" || name == "key_id") invalid("reserved_parameter")
        fields[name] = try { URLDecoder.decode(pair.substringAfter('='), Charsets.UTF_8) }
            catch (_: IllegalArgumentException) { invalid("parameter_encoding") }
    }
    // A signed Console probe verifies delivery, not an impression on the configured unit.
    val probe = fields["custom_data"] == "paper_sudoku_ssv_verification_v1"
    if (!probe && fields["ad_unit"] != unit) invalid("ad_unit", "UNEXPECTED_REWARD")
    if (fields["reward_amount"] != "1") invalid("reward_amount", "UNEXPECTED_REWARD")
    if (fields["reward_item"] != "cosmetic") invalid("reward_item", "UNEXPECTED_REWARD")
    val customData = fields["custom_data"] ?: invalid("custom_data_missing")
    val transaction = fields["transaction_id"] ?: invalid("transaction_id_missing")
    if (!transaction.matches(Regex("[a-fA-F0-9]{16,128}"))) invalid("transaction_id_format")
    // Google documents epoch milliseconds but also supplies microsecond examples.
    val time = fields["timestamp"]?.toLongOrNull()?.takeIf { it > 0 } ?: invalid("timestamp")
    val millis = if (time >= 1_000_000_000_000_000L) time / 1000 else time
    if (probe) return VerifiedSsv.Probe(millis)
    if (!customData.matches(Regex("[A-Za-z0-9_-]{43}"))) invalid("custom_data_format")
    return VerifiedSsv.Reward(customData, transaction.lowercase(), millis)
}

internal class GoogleSsvKeySource : SsvKeySource {
    private var keys = emptyMap<String, PublicKey>()
    private var refreshed = 0L
    private var attempted = 0L

    @Synchronized override fun get(id: String): PublicKey? {
        val now = System.currentTimeMillis()
        val age = now - refreshed
        if (age < 6 * 3600_000L && id in keys) return keys[id]
        if (now - attempted >= 60_000L) {
            attempted = now
            val connection = URI("https://www.gstatic.com/admob/reward/verifier-keys.json")
                .toURL().openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 4000
                connection.readTimeout = 4000
                val body = connection.inputStream.use { it.readNBytes(65536).decodeToString() }
                keys = parse(body).also { check(it.isNotEmpty()) }
                refreshed = now
            } catch (error: Exception) {
                if (age >= 24 * 3600_000L || id !in keys) throw Rejected(503, "KEYS_UNAVAILABLE")
            } finally {
                connection.disconnect()
            }
        }
        ensure(now - refreshed < 24 * 3600_000L, 503, "KEYS_UNAVAILABLE")
        return keys[id]
    }

    internal fun parse(body: String) = Json.parseToJsonElement(body).jsonObject.getValue("keys").jsonArray
        .associate { element ->
            val row = element.jsonObject
            val encoded = Base64.getDecoder().decode(row.getValue("base64").jsonPrimitive.content)
            row.getValue("keyId").jsonPrimitive.content to
                KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(encoded))
        }
}
