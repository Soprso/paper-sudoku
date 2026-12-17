package paper.server

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Path
import java.util.Base64

class StagingChecksTest {
    private val dir = Path.of("/synthetic/staging")
    private val project = "paper-sudoku-staging"
    private val env = mapOf(
        "CHAMPIONSHIP_ENV" to "development",
        "FIREBASE_PROJECT_ID" to project,
        "PRODUCTION_PROJECT_ID" to "sudoku-5469d",
        "GOOGLE_APPLICATION_CREDENTIALS" to dir.resolve("firebase-admin.json").toString(),
        "MEMBERSHIP_BINDING_KEY" to Base64.getEncoder().encodeToString(ByteArray(32))
    )

    @Test fun realChecksRejectProductionAndWrongCredentialPathsBeforeFileAccess() {
        assertEquals(project, stagingSettings(env, dir, writes = false).project)
        val production = env + mapOf("CHAMPIONSHIP_ENV" to "production", "FIREBASE_PROJECT_ID" to "sudoku-5469d")
        for (bad in listOf(production, env + ("GOOGLE_APPLICATION_CREDENTIALS" to "/other/firebase-admin.json"),
                env + ("FIRESTORE_EMULATOR_HOST" to "localhost"), env + ("MEMBERSHIP_BINDING_KEY" to "bad!"))) {
            assertThrows(IllegalArgumentException::class.java) { stagingSettings(bad, dir, writes = false) }
        }
    }

    @Test fun writesRequireIndependentApproval() {
        assertThrows(IllegalArgumentException::class.java) { stagingSettings(env, dir, writes = true) }
        val key = "APPROVED_REHEARSAL_PROJECT"
        assertThrows(IllegalArgumentException::class.java) {
            stagingSettings(env + (key to "sudoku-5469d"), dir, writes = true)
        }
        assertEquals(project, stagingSettings(env + (key to project), dir, writes = true).project)
    }

    @Test fun preflightOnlyReadsRandomUnusedPathsAndPropagatesDenials() {
        val paths = mutableSetOf<String>()
        val db = object : Database {
            override fun read(path: String): Document? {
                assertTrue(path.matches(Regex("championshipRehearsals/preflight-[a-f0-9-]{36}")))
                assertTrue(paths.add(path))
                return null
            }
            override fun list(collection: String, after: String?, pending: Boolean?, limit: Int): List<String> {
                assertEquals("${paths.last()}/championships", collection)
                assertEquals(1, limit)
                if (paths.size == 2) throw SecurityException()
                return emptyList()
            }
            override fun <T> atomic(operation: (Transaction) -> T): T = error("Unexpected transaction")
        }
        probeFirestore(db)
        assertThrows(SecurityException::class.java) { probeFirestore(db) }
    }

    @Test fun rehearsalTransactionsCannotReachSiblingOrOrdinaryRecords() {
        val store = ContractStore()
        val path = "users/test"
        store.atomic { it.create(path, mapOf("value" to 0L)) }
        val first = RunDatabase(store)
        val second = RunDatabase(store)
        first.atomic { it.create(path, mapOf("value" to 1L)) }
        first.atomic { it.update(path, mapOf("value" to 2L)) }
        assertEquals(2L, first.atomic { it.get(path) }!!.data["value"])
        assertEquals(0L, store.read(path)!!.data["value"])
        assertNull(second.read(path))
        assertTrue(second.list("users").isEmpty())
        for (escape in listOf("../users/test", "/users/test", "users//test")) {
            assertThrows(IllegalArgumentException::class.java) {
                first.atomic { it.set(escape, emptyMap()) }
            }
        }
    }
}
