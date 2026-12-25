package paper.server

import org.junit.Assert.assertThrows
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64

class SettingsTest {
    private val staging = "paper-sudoku-staging"
    private val production = "sudoku-5469d"
    private val account = "championship-staging@paper-sudoku-staging.iam.gserviceaccount.com"
    private val env = mapOf(
        "CHAMPIONSHIP_ENV" to "development",
        "FIREBASE_PROJECT_ID" to staging,
        "PRODUCTION_PROJECT_ID" to production,
        "GOOGLE_APPLICATION_CREDENTIALS" to "/synthetic/unused.json",
        "MEMBERSHIP_BINDING_KEY" to Base64.getEncoder().encodeToString(ByteArray(32))
    )

    @Test fun developmentAcceptsThePinnedProjectAndAccount() {
        Settings(env).validateCredential(staging, account)
        assertFalse(Settings(env).saturdayChampionshipEnabled)
        assertEquals(50, Settings(env).championshipParticipantLimit)
        org.junit.Assert.assertTrue(
            Settings(env + ("SATURDAY_CHAMPIONSHIP_ENABLED" to "true")).saturdayChampionshipEnabled
        )
    }

    @Test fun participantLimitAcceptsConfiguredBoundsAndRejectsUnsafeValues() {
        assertEquals(75, Settings(env + ("CHAMPIONSHIP_PARTICIPANT_LIMIT" to "75"))
            .championshipParticipantLimit)
        assertThrows(IllegalArgumentException::class.java) {
            Settings(env + ("CHAMPIONSHIP_PARTICIPANT_LIMIT" to "0"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            Settings(env + ("CHAMPIONSHIP_PARTICIPANT_LIMIT" to "1001"))
        }
        assertThrows(IllegalStateException::class.java) {
            Settings(env + ("CHAMPIONSHIP_PARTICIPANT_LIMIT" to "not-a-number"))
        }
    }

    @Test fun cosmeticVerificationRequiresDedicatedUnitAndDoesNotEnableGrants() {
        assertFalse(Settings(env).cosmeticSsvEnabled)
        val probe = env + ("COSMETIC_SSV_VERIFICATION_ENABLED" to "true")
        assertThrows(IllegalArgumentException::class.java) { Settings(probe) }
        val settings = Settings(probe + ("COSMETIC_REWARDED_AD_UNIT_ID" to "ca-app-pub-1234567890123456/1234567890"))
        org.junit.Assert.assertTrue(settings.cosmeticSsvEnabled)
        assertFalse(settings.cosmeticEntitlementsEnabled)
    }

    @Test fun championshipFlagRejectsInvalidValues() {
        assertThrows(
            IllegalArgumentException::class.java
        ) { Settings(env + ("SATURDAY_CHAMPIONSHIP_ENABLED" to "yes")) }
    }

    @Test fun disabledChampionshipDoesNotCreateBackgroundJobs() {
        val fixture = Fixture()
        assertFalse(jobsFor(Settings(env), fixture.events) != null)
        jobsFor(Settings(env + ("SATURDAY_CHAMPIONSHIP_ENABLED" to "true")), fixture.events)?.stop()
    }

    @Test fun developmentRejectsOtherTargetsEvenWithMatchingRehearsalApproval() {
        for (target in listOf(production, "paper-sudoku-staging-2", "demo-paper-sudoku", "")) {
            assertThrows(IllegalArgumentException::class.java) {
                Settings(env + mapOf("FIREBASE_PROJECT_ID" to target, "APPROVED_REHEARSAL_PROJECT" to target))
            }
        }
        for (pin in listOf(staging, "wrong-production")) {
            assertThrows(IllegalArgumentException::class.java) { Settings(env + ("PRODUCTION_PROJECT_ID" to pin)) }
        }
    }

    @Test fun developmentRejectsWrongOrMissingCredentialMetadata() {
        val settings = Settings(env)
        for (project in listOf(production, "unrelated-project", null)) {
            assertThrows(IllegalArgumentException::class.java) { settings.validateCredential(project, account) }
        }
        for (email in listOf(null, "", "admin@$staging.iam.gserviceaccount.com",
                "championship-staging@$production.iam.gserviceaccount.com", "$account.invalid")) {
            assertThrows(IllegalArgumentException::class.java) { settings.validateCredential(staging, email) }
        }
    }

    @Test fun developmentRequiresExplicitConfiguration() {
        for (key in env.keys) {
            val expected = if (key == "CHAMPIONSHIP_ENV") IllegalStateException::class.java
                else NoSuchElementException::class.java
            assertThrows(expected) { Settings(env - key) }
        }
        for (path in listOf("", "relative.json")) {
            assertThrows(IllegalArgumentException::class.java) {
                Settings(env + ("GOOGLE_APPLICATION_CREDENTIALS" to path))
            }
        }
        assertThrows(IllegalArgumentException::class.java) { Settings(env + ("MEMBERSHIP_BINDING_KEY" to "")) }
        assertThrows(IllegalArgumentException::class.java) { Settings(env + ("FIREBASE_AUTH_EMULATOR_HOST" to "")) }
    }

    @Test fun productionRetainsProjectMatchingWithoutTheStagingEmailRequirement() {
        val settings = Settings(env + mapOf("CHAMPIONSHIP_ENV" to "production", "FIREBASE_PROJECT_ID" to production))
        settings.validateCredential(production, "runtime@$production.iam.gserviceaccount.com")
        assertThrows(IllegalArgumentException::class.java) { settings.validateCredential(staging, account) }
    }

    @Test fun localIntegrationRequiresLoopbackBindHost() {
        assertEquals("127.0.0.1", Settings(env + ("CHAMPIONSHIP_BIND_HOST" to "127.0.0.1")).bindHost)
        assertThrows(IllegalArgumentException::class.java) {
            Settings(env + ("CHAMPIONSHIP_BIND_HOST" to "192.168.1.5"))
        }
    }

    @Test fun productionCannotBindLocalIntegrationHost() {
        assertThrows(IllegalArgumentException::class.java) {
            Settings(env + mapOf(
                "CHAMPIONSHIP_ENV" to "production",
                "FIREBASE_PROJECT_ID" to production,
                "CHAMPIONSHIP_BIND_HOST" to "127.0.0.1"
            ))
        }
    }

    @Test fun localClockRequiresExplicitLoopbackLauncher() {
        val local = env + mapOf(
            "CHAMPIONSHIP_BIND_HOST" to "127.0.0.1",
            "CHAMPIONSHIP_LOCAL_LAUNCHER" to "paper-sudoku-local-integration",
            "CHAMPIONSHIP_CLOCK_FILE" to "/tmp/paper-clock.state"
        )
        assertEquals("/tmp/paper-clock.state", Settings(local).localClockFile.toString())
        assertThrows(IllegalArgumentException::class.java) {
            Settings(local - "CHAMPIONSHIP_LOCAL_LAUNCHER")
        }
    }
}
