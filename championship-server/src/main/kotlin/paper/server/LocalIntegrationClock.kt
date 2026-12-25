package paper.server

import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicLong

/**
 * Local-only operator clock. The state file contains simulated epoch
 * milliseconds, wall-clock epoch milliseconds at the update, and a persisted
 * monotonic floor.
 */
internal class LocalIntegrationClock(
    private val state: Path,
    private val wall: Clock = Clock.systemUTC()
) : Clock() {
    private val last = AtomicLong(Long.MIN_VALUE)

    override fun getZone(): ZoneId = ZoneId.of("UTC")
    override fun withZone(zone: ZoneId): Clock = LocalIntegrationClock(state, wall.withZone(zone))

    override fun instant(): Instant {
        val values = Files.readAllLines(state)
        require(values.size == 3) { "Invalid local integration clock state" }
        val simulated = values[0].trim().toLong()
        val writtenAt = values[1].trim().toLong()
        val floor = values[2].trim().toLong()
        require(simulated >= floor) { "Local integration clock moved backwards" }
        val elapsed = (wall.millis() - writtenAt).coerceAtLeast(0L)
        val current = Math.addExact(simulated, elapsed)
        require(current >= floor) { "Local integration clock moved backwards" }
        val previous = last.get()
        require(current >= previous) { "Local integration clock moved backwards" }
        last.accumulateAndGet(current, ::maxOf)
        return Instant.ofEpochMilli(current)
    }
}
