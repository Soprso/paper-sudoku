package paper.server

import com.google.api.client.auth.openidconnect.IdToken
import com.google.api.client.json.webtoken.JsonWebSignature
import com.google.firebase.auth.AuthErrorCode
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.time.Instant

class AuthFixturesTest {
    @get:Rule val temp = TemporaryFolder()
    private val dir get() = temp.root.toPath()
    private fun file(name: String) = dir.resolve("$name.token")
    private val google = mapOf("firebase" to mapOf("sign_in_provider" to "google.com"))

    @Before fun syntheticFixtures() {
        val allowlist = Files.createFile(dir.resolve("testers.json"),
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        Files.writeString(allowlist, """{"A":"a@example.invalid","B":"b@example.invalid","owner":"o@example.invalid"}""")
        for (name in listOf("a", "b", "expired", "revoked")) {
            Files.createFile(file(name), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
            Files.writeString(file(name), "fake.$name.fixture")
        }
    }

    // In-memory payload objects only; no sign-in, keys, signed tokens or HTTP.
    private fun synthetic(value: String): IdToken {
        val isA = value in setOf("fake.a.fixture", "fake.revoked.fixture")
        val end = Instant.now().epochSecond + if (value == "fake.expired.fixture") -600L else 3500L
        val claims = IdToken.Payload().setSubject(if (isA) "alice" else "bob")
            .setAudience("paper-sudoku-staging").setIssuer("https://securetoken.google.com/paper-sudoku-staging")
            .setExpirationTimeSeconds(end).setIssuedAtTimeSeconds(end - 3600).setAuthorizationTimeSeconds(end - 3600)
            .set("email", if (isA) "a@example.invalid" else "b@example.invalid")
            .set("email_verified", true).set("firebase", google["firebase"])
        return IdToken(JsonWebSignature.Header().setAlgorithm("RS256").setKeyId("test"),
            claims, byteArrayOf(1), byteArrayOf(2))
    }

    private fun verify(
        second: String = "bob",
        original: String = "alice",
        expired: AuthErrorCode? = AuthErrorCode.EXPIRED_ID_TOKEN,
        revoked: AuthErrorCode? = AuthErrorCode.REVOKED_ID_TOKEN,
        signed: Boolean = true,
        parse: (String) -> IdToken = ::synthetic,
        signature: (IdToken) -> Boolean = { true },
        identity: Identity = Identity { googleUid(if (it == "fake.a.fixture") "alice" else second, google) }
    ) = checkFixtures(dir, identity, parse, signature) { value, checkRevoked ->
        when (value) {
            "fake.revoked.fixture" -> {
                if (!signed) throw TokenRejected(AuthErrorCode.INVALID_ID_TOKEN)
                if (checkRevoked && revoked != null) throw TokenRejected(revoked)
                original
            }
            "fake.expired.fixture" -> {
                assertTrue(checkRevoked)
                if (expired != null) throw TokenRejected(expired)
                second
            }
            else -> error("Unexpected fixture")
        }
    }

    @Test fun validPairAndIndependentNegativeCases() {
        assertEquals(listOf("fake.a.fixture", "fake.b.fixture"), verify())
    }

    @Test fun expirationAloneCannotProveSignatureOrOwnership() {
        assertThrows(FixtureFailure::class.java) { verify(signature = { false }) }
        for ((key, bad) in listOf("sub" to "alice", "email" to "a@example.invalid", "iss" to "other",
            "aud" to "other", "email_verified" to false, "firebase" to mapOf("sign_in_provider" to "password"))) {
            val error = assertThrows(FixtureFailure::class.java) {
                verify(parse = { value -> synthetic(value).also {
                    if (value == "fake.expired.fixture") it.payload.set(key, bad)
                } })
            }
            assertEquals("expired: check signed identity, provider and timing", error.message)
        }
    }

    @Test fun coordinatedSwapStillFailsAgainstTesterAllowlist() {
        Files.writeString(file("a"), "fake.b.fixture")
        Files.writeString(file("b"), "fake.a.fixture")
        val error = assertThrows(FixtureFailure::class.java) {
            verify(original = "bob", second = "bob")
        }
        assertEquals("a: check signed identity, provider and timing", error.message)
    }

    @Test fun staleActiveLoginAndExpiredRevocationControlFailEvenInsideSdkSkew() {
        val now = Instant.now().epochSecond
        for (fixture in listOf("a", "revoked")) {
            assertThrows(FixtureFailure::class.java) {
                verify(parse = { value -> synthetic(value).also {
                    if (value == "fake.$fixture.fixture") {
                        if (fixture == "a") it.payload.authorizationTimeSeconds = now - 1900L
                        else it.payload.expirationTimeSeconds = now - 1L
                    }
                } })
            }
        }
    }

    @Test fun requireDistinctUsersAndOriginallyValidAccountA() {
        assertThrows(FixtureFailure::class.java) { verify(second = "alice") }
        assertThrows(FixtureFailure::class.java) { verify(original = "bob") }
        assertThrows(FixtureFailure::class.java) { verify(signed = false) }
    }

    @Test fun wrongErrorOrAcceptedFixtureFails() {
        for (other in listOf(null, AuthErrorCode.INVALID_ID_TOKEN, AuthErrorCode.USER_DISABLED)) {
            assertThrows(FixtureFailure::class.java) { verify(expired = other) }
            assertThrows(FixtureFailure::class.java) { verify(revoked = other) }
        }
        assertThrows(FixtureFailure::class.java) { verify(expired = AuthErrorCode.REVOKED_ID_TOKEN) }
        assertThrows(FixtureFailure::class.java) { verify(revoked = AuthErrorCode.EXPIRED_ID_TOKEN) }
    }

    @Test fun nonGoogleAndMissingProviderAreRejectedWithoutPrivateDiagnostics() {
        for (provider in listOf("password", "anonymous", null)) {
            val failure = assertThrows(FixtureFailure::class.java) {
                verify(identity = Identity { googleUid("alice", mapOf("firebase" to mapOf("sign_in_provider" to provider))) })
            }
            assertEquals("a: Google provider required", failure.message)
        }
        val failure = assertThrows(FixtureFailure::class.java) {
            verify(identity = Identity { error("private data: $it") })
        }
        assertEquals("a: check Auth connectivity and user-read permission", failure.message)
    }

    @Test fun rejectLinksPermissionsMissingAndMalformedBeforeVerification() {
        val target = file("b")
        fun reject() {
            val failure = assertThrows(FixtureFailure::class.java) {
                verify(identity = Identity { throw AssertionError("Must not reach authentication") })
            }
            assertEquals("b: missing, unsafe or malformed fixture", failure.message)
        }
        for (text in listOf("", "Bearer fake.b.fixture", "x.y.z\nx.y.z", "a.b." + "z".repeat(8192))) {
            Files.writeString(target, text)
            reject()
        }
        Files.writeString(target, "fake.b.fixture")
        Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rw-r--r--"))
        reject()
        Files.delete(target)
        reject()
        Files.createSymbolicLink(target, file("expired"))
        reject()
        Files.delete(target)
        Files.createLink(target, file("expired"))
        reject()
    }
}
