package paper.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.nio.file.Files
import java.time.Instant

class LocalIntegrationClockTest {
    @Test fun stateSurvivesRestartAndAdvancesFromTheStoredEpoch() {
        val file = Files.createTempFile("paper-clock-", ".state")
        val wall = TestClock(Instant.ofEpochMilli(1_000L))
        Files.write(file, listOf("2000", "1000", "2000"))

        assertEquals(2_000L, LocalIntegrationClock(file, wall).millis())
        wall.time = Instant.ofEpochMilli(1_500L)
        assertEquals(2_500L, LocalIntegrationClock(file, wall).millis())
    }

    @Test fun movingTheOperatorStateBackwardsFailsClosed() {
        val file = Files.createTempFile("paper-clock-", ".state")
        val wall = TestClock(Instant.ofEpochMilli(1_000L))
        Files.write(file, listOf("2000", "1000", "2000"))
        val clock = LocalIntegrationClock(file, wall)
        assertEquals(2_000L, clock.millis())
        Files.write(file, listOf("1000", "1000", "2000"))
        assertThrows(IllegalArgumentException::class.java) { clock.millis() }
    }
}
