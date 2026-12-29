package paper.server

import com.google.auth.oauth2.ServiceAccountCredentials
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.cloud.FirestoreClient
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal fun log(event: String, operation: String, detail: String) {
    println(buildJsonObject {
        put("timestamp", Instant.now().toString())
        put("event", event)
        put("operation", operation)
        put("detail", detail)
    })
}

private const val STAGING_PROJECT = "paper-sudoku-staging"
private const val STAGING_ACCOUNT = "championship-staging@$STAGING_PROJECT.iam.gserviceaccount.com"

internal class Settings(env: Map<String, String>) {
    companion object {
        const val DEFAULT_CHAMPIONSHIP_PARTICIPANT_LIMIT = 50
        const val MIN_CHAMPIONSHIP_PARTICIPANT_LIMIT = 1
        const val MAX_CHAMPIONSHIP_PARTICIPANT_LIMIT = 1000
    }

    private val environment = env["CHAMPIONSHIP_ENV"]
    val isDevelopment = environment == "development"
    val project = env.getValue("FIREBASE_PROJECT_ID")
    val port = (env["PORT"] ?: "8080").toInt()
    val bindHost = env["CHAMPIONSHIP_BIND_HOST"] ?: "0.0.0.0"
    val localLauncher = env["CHAMPIONSHIP_LOCAL_LAUNCHER"]
    val localClockFile = env["CHAMPIONSHIP_CLOCK_FILE"]?.let(Path::of)
    val credentialFile = Path.of(env.getValue("GOOGLE_APPLICATION_CREDENTIALS"))
    val bindingKey = Base64.getDecoder().decode(env.getValue("MEMBERSHIP_BINDING_KEY"))
    val saturdayChampionshipEnabled: Boolean =
        env["SATURDAY_CHAMPIONSHIP_ENABLED"]?.let {
            require(it == "true" || it == "false") {
                "SATURDAY_CHAMPIONSHIP_ENABLED must be true or false"
            }
            it == "true"
         } ?: false
    val championshipParticipantLimit: Int =
        (env["CHAMPIONSHIP_PARTICIPANT_LIMIT"] ?: DEFAULT_CHAMPIONSHIP_PARTICIPANT_LIMIT.toString())
            .toIntOrNull()
            ?.also {
                require(it in MIN_CHAMPIONSHIP_PARTICIPANT_LIMIT..MAX_CHAMPIONSHIP_PARTICIPANT_LIMIT) {
                    "CHAMPIONSHIP_PARTICIPANT_LIMIT must be between " +
                        "$MIN_CHAMPIONSHIP_PARTICIPANT_LIMIT and $MAX_CHAMPIONSHIP_PARTICIPANT_LIMIT"
                }
            }
            ?: error("CHAMPIONSHIP_PARTICIPANT_LIMIT must be an integer")
    val cosmeticEntitlementsEnabled =
        env["COSMETIC_ENTITLEMENTS_ENABLED"]?.equals("true", ignoreCase = true) == true
    val cosmeticSsvVerificationEnabled = env["COSMETIC_SSV_VERIFICATION_ENABLED"] == "true"
    val cosmeticSsvEnabled = cosmeticEntitlementsEnabled || cosmeticSsvVerificationEnabled
    val cosmeticRewardAdUnitId = env["COSMETIC_REWARDED_AD_UNIT_ID"].orEmpty()
        .also { if (cosmeticSsvEnabled) require(it.matches(Regex("ca-app-pub-[0-9]{16}/[0-9]+")) &&
            !it.startsWith("ca-app-pub-3940256099942544/") && !it.endsWith("/5284066826")) }
    init {
        val production = env.getValue("PRODUCTION_PROJECT_ID")
        require(listOf(project, production).all { it.matches(Regex("[a-z][a-z0-9-]{4,28}[a-z0-9]")) })
        require(port in 1..65535 && bindingKey.size >= 32)
        when (environment) {
            "production" -> require(project == production && !project.startsWith("demo-") &&
                bindHost == "0.0.0.0" && localLauncher == null && localClockFile == null)
            "development" -> {
                require(project == STAGING_PROJECT && production == "sudoku-5469d") {
                    "Invalid development project configuration"
                }
                require(credentialFile.isAbsolute) { "An absolute staging credential path is required" }
                require(bindHost == "127.0.0.1" || bindHost == "0.0.0.0") {
                    "Development bind host must be loopback or explicit public host"
                }
                if (localClockFile != null || localLauncher != null) {
                    require(localLauncher == "paper-sudoku-local-integration" &&
                        localClockFile != null && localClockFile.isAbsolute &&
                        bindHost == "127.0.0.1") {
                        "Local clock requires the loopback integration launcher"
                    }
                }
            }
            else -> error("Explicit environment required")
        }
        require(env.keys.none { it.endsWith("_EMULATOR_HOST") })
    }

    fun validateCredential(projectId: String?, clientEmail: String?) {
        require(projectId == project) { "Credential project mismatch" }
        if (isDevelopment) {
            require(clientEmail == STAGING_ACCOUNT) { "Unexpected staging service account" }
        }
    }
}

internal fun googleUid(uid: String, claims: Map<String, *>): String {
    ensure((claims["firebase"] as? Map<*, *>)?.get("sign_in_provider") == "google.com",
        403, "GOOGLE_REQUIRED")
    return uid
}

internal class FirebaseIdentity(private val auth: FirebaseAuth) : Identity {
    override fun verify(token: String) = principal(token).uid
    override fun principal(token: String): Principal {
        val decoded = try { auth.verifyIdToken(token, true) }
        catch (failure: FirebaseAuthException) {
            if (failure.authErrorCode?.name !in setOf("INVALID_ID_TOKEN", "EXPIRED_ID_TOKEN", "REVOKED_ID_TOKEN",
                    "USER_DISABLED", "USER_NOT_FOUND", "TENANT_ID_MISMATCH")) throw failure
            throw Rejected(401, "UNAUTHENTICATED")
        } catch (_: IllegalArgumentException) { throw Rejected(401, "UNAUTHENTICATED") }
        val uid = googleUid(decoded.uid, decoded.claims)
        val firebase = decoded.claims["firebase"] as? Map<*, *>
        val providers = firebase?.get("identities") as? Map<*, *>
        val subject = (providers?.get("google.com") as? List<*>)?.singleOrNull() as? String
        return Principal(uid, subject, (decoded.claims["auth_time"] as? Number)?.toLong() ?: 0)
    }
}

/** At most one job on this instance. Firestore, not the executor, coordinates hosts. */
internal class Jobs(private val events: Events) {
    private val executor = Executors.newSingleThreadScheduledExecutor()
    private val running = AtomicBoolean()
    @Volatile private var due = Instant.MIN
    fun wake() {
        if (events.clock.instant() < due || !running.compareAndSet(false, true)) return
        executor.execute {
            try {
                due = try { events.reconcile() } catch (e: Exception) {
                    log("job_failed", "reconcile", e.javaClass.simpleName)
                    events.clock.instant().plusSeconds(60)
                }
                log("reconciled", "next", due.toString())
            } finally { running.set(false) }
            if (!executor.isShutdown) executor.schedule(::wake, maxOf(1L, due.toEpochMilli() - events.clock.millis()),
                TimeUnit.MILLISECONDS)
        }
    }
    fun stop() {
        executor.shutdownNow()
        executor.awaitTermination(5, TimeUnit.SECONDS)
    }
}

internal fun jobsFor(settings: Settings, events: Events): Jobs? =
    if (settings.saturdayChampionshipEnabled) Jobs(events) else null

internal fun firebase(settings: Settings): FirebaseApp {
    val credentials = Files.newInputStream(settings.credentialFile).use { ServiceAccountCredentials.fromStream(it) }
    settings.validateCredential(credentials.projectId, credentials.clientEmail)
    if (settings.isDevelopment) {
        require(credentials.tokenServerUri.toString() == "https://oauth2.googleapis.com/token")
        require(credentials.serviceAccountUser == null)
    }
    return FirebaseApp.initializeApp(FirebaseOptions.builder().setCredentials(credentials)
        .setProjectId(settings.project).setConnectTimeout(5000).setReadTimeout(8000).build())
}

fun main(args: Array<String>) {
    val settings = Settings(System.getenv())
    val app = firebase(settings)
    val firestore = FirestoreClient.getFirestore(app)
    val events = Events(
        FirestoreDatabase(firestore),
        Membership(settings.bindingKey),
        localClock(settings),
        participantLimit = settings.championshipParticipantLimit
    )
    if (args.isNotEmpty()) {
        try {
            require(args.size == 3 && args[0] == "void-unpublished")
            events.voidUnpublished(args[1], args[2])
            log("event_void", args[1], args[2])
        } finally {
            firestore.close()
            app.delete()
        }
        return
    }
    val auth = FirebaseIdentity(FirebaseAuth.getInstance(app))
    val identities = System.getenv("PURCHASE_IDENTITY_KEY")?.let {
        PurchaseIdentity(Base64.getDecoder().decode(it).also { key -> require(!key.contentEquals(settings.bindingKey)) })
    }
    require(settings.isDevelopment || identities != null) { "Production purchase identity key required" }
    val cosmetics = if (settings.cosmeticSsvEnabled) CosmeticEntitlements(
        events.db, events.clock, settings.cosmeticRewardAdUnitId,
        grantsEnabled = settings.cosmeticEntitlementsEnabled,
        verificationEnabled = settings.cosmeticSsvVerificationEnabled
    ) else null
    // Account deletion uses the accountClosures fence and event-aware cleanup;
    // it remains safe to expose alongside the Championship routes.
    val deletion = if (System.getenv("ACCOUNT_DELETION_ENABLED") == "true") {
        require(identities != null)
        AccountDeletion(events.db, events.clock, deleteAuth = { uid ->
            try { FirebaseAuth.getInstance(app).deleteUser(uid) }
            catch (e: FirebaseAuthException) {
                if (e.authErrorCode?.name != "USER_NOT_FOUND") throw e
            }
        }, authClock = Clock.systemUTC()).also { it.start() }
    } else null
    val jobs = jobsFor(settings, events)
    val play = if (settings.isDevelopment) null else System.getenv("PLAY_PUBLISHER_CREDENTIALS")
        ?.let { Publisher(Path.of(it)) }
    log("configuration", "startup", "project=${settings.project} purchaseKey=${identities != null} " +
        "publisher=${play != null} deletion=${deletion != null} saturday=${settings.saturdayChampionshipEnabled}")
    // A deployment relay verifies the RTDN Pub/Sub/OIDC envelope and Play
    // purchase identity, then signs the normalized event. No secret is
    // generated or provisioned by this code.
    val playVoid = System.getenv("PLAY_RTDN_HMAC_SECRET")?.takeIf { it.isNotBlank() }
        ?.let { PlayVoidReconciler(Pencils(events.db, events.clock, play, authClock = Clock.systemUTC()),
            HmacPlayVoidVerifier(it.toByteArray())) }
    val server = embeddedServer(CIO, port = settings.port, host = settings.bindHost) {
        api(
            events,
            auth,
            wake = jobs?.let { it::wake } ?: {},
            play = play,
            playVoid = playVoid,
            saturdayChampionshipEnabled = settings.saturdayChampionshipEnabled,
            battleEnabled = System.getenv("BATTLE_ENABLED") == "true",
            deletion = deletion, identities = identities, cosmetics = cosmetics
        )
    }
    Runtime.getRuntime().addShutdownHook(Thread {
        server.stop(1500, 8000)
        jobs?.stop()
        deletion?.stop()
        firestore.close()
        app.delete()
    })
    jobs?.wake()
    server.start(wait = true)
}

private fun localClock(settings: Settings): Clock =
    settings.localClockFile?.let(::LocalIntegrationClock) ?: Clock.tickMillis(ZoneOffset.UTC)
