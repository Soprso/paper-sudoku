package paper.server

import com.google.api.client.auth.openidconnect.IdToken
import com.google.api.client.googleapis.auth.oauth2.GooglePublicKeysManager
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.AuthErrorCode
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.cloud.FirestoreClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.time.Instant
import java.util.UUID
import java.util.logging.LogManager
import kotlin.system.exitProcess

// Test distribution only. Reject ambiguous local paths before opening any files.
internal fun stagingSettings(env: Map<String, String>, directory: Path, writes: Boolean): Settings {
    val settings = Settings(env)
    require(settings.isDevelopment)
    require(settings.credentialFile == directory.resolve("firebase-admin.json"))
    if (writes) require(env["APPROVED_REHEARSAL_PROJECT"] == settings.project)
    return settings
}

private fun privateFile(path: Path) {
    require(path.toRealPath() == path && Files.isRegularFile(path, NOFOLLOW_LINKS))
    require((Files.getAttribute(path, "unix:mode") as Int) and 0xfff == 0x180) // 0600
    require(Files.getOwner(path) == Files.getOwner(Path.of("/proc/self")))
    require(Files.getAttribute(path, "unix:nlink") == 1)
}

private fun readPrivate(path: Path, limit: Int): ByteArray {
    privateFile(path)
    val key = Files.getAttribute(path, "unix:ino")
    return Files.newInputStream(path, NOFOLLOW_LINKS).use {
        val bytes = it.readNBytes(limit + 1)
        privateFile(path)
        require(key == Files.getAttribute(path, "unix:ino") && bytes.size in 1..limit)
        bytes
    }
}

// No raw exception messages, stack traces, token strings or provider responses.
internal fun stagingCheck(writes: Boolean, action: (Settings, FirebaseApp, Path) -> Unit) {
    LogManager.getLogManager().reset()
    var phase = "local configuration"
    try {
        val directory = Path.of(System.getProperty("user.home"), ".config/paper-sudoku/staging")
        val settings = stagingSettings(System.getenv(), directory, writes)
        require(directory.toRealPath() == directory)
        require(Files.getOwner(directory) == Files.getOwner(Path.of("/proc/self")))
        require((Files.getAttribute(directory, "unix:mode") as Int) and 0xfff == 0x1c0) // 0700
        privateFile(settings.credentialFile)
        phase = "credential validation and Admin initialization"
        val app = firebase(settings)
        try {
            println("Staging configuration accepted: ${settings.project}")
            phase = "staging operation"
            action(settings, app, directory)
        } finally {
            app.delete()
        }
    } catch (failure: FixtureFailure) {
        System.err.println("Staging authentication failed: ${failure.message}")
        exitProcess(1)
    } catch (failure: Exception) {
        System.err.println("Staging check failed: $phase (${failure.javaClass.simpleName})")
        exitProcess(1)
    }
}

internal fun probeFirestore(db: Database) {
    val probe = "championshipRehearsals/preflight-${UUID.randomUUID()}"
    check(db.read(probe) == null)
    println("Firestore (default) document read passed")
    check(db.list("$probe/championships", pending = true, limit = 1).isEmpty())
    println("Firestore (default) query passed")
}

// Separate entry points: neither can dispatch to the rehearsal, even via --args.
object StagingPreflight {
    @JvmStatic fun main(args: Array<String>) = stagingCheck(writes = false) { _, app, _ ->
        FirestoreClient.getFirestore(app).use { probeFirestore(FirestoreDatabase(it)) }
        println("Read-only staging preflight passed")
    }
}

internal class FixtureFailure(reason: String) : Exception(reason)
internal class TokenRejected(val code: AuthErrorCode?) : Exception()

private fun testerEmails(directory: Path): List<String> = try {
    val json = Json.parseToJsonElement(readPrivate(directory.resolve("testers.json"), 16384).decodeToString()).jsonObject
    require(json.keys == setOf("A", "B", "owner"))
    listOf("A", "B", "owner").map {
        val value = json.getValue(it).jsonPrimitive
        require(value.isString && value.content.matches(Regex("[^@\\s]+@[^@\\s]+")))
        value.content.lowercase()
    }.also { require(it.distinct().size == 3) }
} catch (_: Exception) {
    throw FixtureFailure("Invalid private tester configuration")
}

// Admin 9.12 checks expiration BEFORE signing keys. EXPIRED_ID_TOKEN alone
// is not proof of origin. Verify the original JWS bytes with Firebase's keys.
private fun signedByFirebase(token: IdToken): Boolean {
    val keys = GooglePublicKeysManager.Builder(NetHttpTransport(), GsonFactory.getDefaultInstance())
        .setPublicCertsEncodedUrl("https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com")
        .build()
    return keys.publicKeys.any { token.verifySignature(it) }
}

internal fun fixtureSubject(token: IdToken, email: String, expired: Boolean, now: Long,
                            signature: (IdToken) -> Boolean): String {
    val claims = token.payload
    require(token.header.algorithm == "RS256" && !token.header.keyId.isNullOrEmpty())
    require(claims.issuer == "https://securetoken.google.com/paper-sudoku-staging" &&
        claims.audience == "paper-sudoku-staging")
    require(claims["email_verified"] == true && (claims["email"] as String).lowercase() == email)
    require((claims["firebase"] as? Map<*, *>)?.get("tenant") == null)
    val issued = claims.issuedAtTimeSeconds
    val end = claims.expirationTimeSeconds
    require(claims.authorizationTimeSeconds in 1L..issued && issued <= now && issued < end)
    if (expired) require(end <= now && signature(token))
    else require(now < end && now - claims.authorizationTimeSeconds <= 1800)
    return googleUid(claims.subject, claims).also { user(it) }
}

// Only fixed fixture labels and local diagnostics may reach the terminal.
internal fun checkFixtures(directory: Path, identity: Identity,
                           parse: (String) -> IdToken = { IdToken.parse(GsonFactory.getDefaultInstance(), it) },
                           signature: (IdToken) -> Boolean = ::signedByFirebase,
                           verify: (String, Boolean) -> String): List<String> {
    fun token(name: String): String = try {
        val bytes = readPrivate(directory.resolve("$name.token"), 8193)
        val value = bytes.toString(Charsets.US_ASCII).removeSuffix("\n")
        require(value.length in 1..8192 && value.matches(Regex("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")))
        value
    } catch (_: Exception) {
        throw FixtureFailure("$name: missing, unsafe or malformed fixture")
    }
    val names = listOf("a", "b")
    val tokens = names.map(::token)
    val expired = token("expired")
    val revoked = token("revoked")
    val emails = testerEmails(directory)
    fun bound(name: String, value: String, index: Int, uid: String) {
        try {
            val subject = fixtureSubject(parse(value), emails[index], name == "expired",
                Instant.now().epochSecond, signature)
            require(subject == uid)
        } catch (_: Exception) {
            throw FixtureFailure("$name: check signed identity, provider and timing")
        }
    }
    val users = tokens.mapIndexed { i, value ->
        try {
            identity.verify(value).also { user(it) }
        } catch (failure: Rejected) {
            val reason = if (failure.code == "GOOGLE_REQUIRED") "Google provider required" else "invalid or inactive token"
            throw FixtureFailure("${names[i]}: $reason")
        } catch (_: Exception) {
            throw FixtureFailure("${names[i]}: check Auth connectivity and user-read permission")
        }
    }
    if (users[0] == users[1]) throw FixtureFailure("a/b: duplicate identity")
    tokens.forEachIndexed { i, value -> bound(names[i], value, i, users[i]) }
    println("Two distinct staging Google identities verified")
    val original = try { verify(revoked, false) } catch (_: Exception) {
        throw FixtureFailure("revoked: expected a signed, unexpired staging Google token")
    }
    if (original != users.first()) throw FixtureFailure("revoked: must belong to account A")
    bound("revoked", revoked, 0, original)
    bound("expired", expired, 1, users[1])
    fun reject(name: String, fixture: String, expected: AuthErrorCode) {
        val actual = try {
            verify(fixture, true)
            null
        } catch (failure: TokenRejected) {
            failure.code
        } catch (_: Exception) {
            throw FixtureFailure("$name: verification unavailable")
        }
        if (actual != expected) throw FixtureFailure("$name: expected $expected, check fixture timing and account state")
        println("Confirmed rejection: $expected")
    }
    reject("expired", expired, AuthErrorCode.EXPIRED_ID_TOKEN)
    reject("revoked", revoked, AuthErrorCode.REVOKED_ID_TOKEN)
    return tokens
}

internal fun verifiedTestTokens(auth: FirebaseAuth, directory: Path) =
    checkFixtures(directory, FirebaseIdentity(auth)) { token, checkRevoked ->
        val decoded = try { auth.verifyIdToken(token, checkRevoked) }
        catch (failure: FirebaseAuthException) { throw TokenRejected(failure.authErrorCode) }
        googleUid(decoded.uid, decoded.claims)
    }

object StagingAuth {
    @JvmStatic fun main(args: Array<String>) = stagingCheck(writes = false) { _, app, directory ->
        verifiedTestTokens(FirebaseAuth.getInstance(app), directory)
        println("Staging authentication checks passed")
    }
}
