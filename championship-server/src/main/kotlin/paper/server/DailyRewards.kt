package paper.server

import java.time.Instant
import java.time.ZoneOffset

/** Admin-only rewardConfig/daily: two seven-element integer arrays, pencils and sights.
 * The saved schedule is the receipt for the most recent visit, even after a config edit. */
internal class DailyRewards(private val db: Database) {
    private val defaults = mapOf(
        "pencils" to listOf(1L, 0L, 1L, 2L, 0L, 2L, 3L),
        "sights" to listOf(0L, 1L, 1L, 0L, 2L, 1L, 2L)
    )

    private fun schedule(config: Fields?): Map<String, List<Long>> {
        if (config == null) return defaults
        val values = defaults.mapValues { (key, _) ->
            val counts = config[key] as? List<*> ?: error("Missing $key")
            check(counts.size == 7)
            counts.map { check(it is Long && it in 0..100); it }
        }
        check((0..6).all { i -> values.values.any { it[i] > 0 } })
        return values
    }

    fun visit(uid: String, arrival: Instant) = process(uid, arrival, null)
    fun collect(uid: String, arrival: Instant, expectedDay: Long) = process(uid, arrival, expectedDay)

    // Older records were atomically credited on every visit. Treat every one
    // of those days as collected without reissuing or rewriting old balances.
    private fun Fields.mask(): Long = if ("claimedMask" in this) number("claimedMask")
        else (1L shl (((number("streak") - 1) % 7).toInt() + 1)) - 1

    private fun process(uid: String, arrival: Instant, expectedDay: Long?): Fields {
        user(uid)
        val date = arrival.atZone(ZoneOffset.UTC).toLocalDate()
        val day = date.toEpochDay()
        ensure(expectedDay == null || expectedDay == day, 409, "REWARD_EXPIRED")
        val reset = date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val pencilPath = "pencilWallets/$uid"
        val sightPath = "sightWallets/$uid"
        val path = "$sightPath/login/current" // included in account deletion
        return db.atomic { tx ->
            tx.requireOpen(uid)
            val previous = tx.get(path)?.data?.versioned()
            val last = previous?.number("day")
            ensure(last == null || last <= day, 409, "STALE_VISIT")
            val response = mapOf("uid" to uid, "reset" to reset, "granted" to false)
            if (last != day) {
                ensure(expectedDay == null, 409, "VISIT_REQUIRED")
                val rewards = schedule(tx.get("rewardConfig/daily")?.data)
                val streak = if (previous != null && last == day - 1) previous.number("streak") + 1 else 1L
                val index = ((streak - 1) % 7).toInt()
                val receipt = record("day" to day, "streak" to streak,
                    "claimedMask" to if (index == 0) 0L else checkNotNull(previous).mask(),
                    "longest" to maxOf(streak, previous?.number("longest") ?: 0L),
                    "cycles" to (previous?.number("cycles") ?: 0L) + if (index == 6) 1L else 0L,
                    "days" to (previous?.number("days") ?: 0L) + 1L) + rewards
                tx.set(path, receipt)
                return@atomic receipt + response
            }
            val index = ((previous.number("streak") - 1) % 7).toInt()
            val bit = 1L shl index
            val mask = previous.mask()
            if (expectedDay == null || mask and bit != 0L)
                return@atomic previous + response + ("claimedMask" to mask)

            // UID + UTC day identifies one claim. Use only the frozen offer,
            // never current config or client-supplied amounts.
            val rewards = schedule(previous)
            val rows = tx.read(listOf(pencilPath, sightPath))
            val pencils = rewards.getValue("pencils")[index]
            val sights = rewards.getValue("sights")[index]
            if (pencils > 0) {
                val w = rows[pencilPath]?.data?.versioned() ?: initialPencilWallet()
                val earned = if ("earned" in w) w.number("earned") else 0L
                tx.set(pencilPath, w + mapOf("earned" to Math.addExact(earned, pencils),
                    "revision" to Math.incrementExact(w.number("revision"))))
            }
            if (sights > 0) {
                val w = rows[sightPath]?.data?.versioned() ?: record("balance" to 0L, "revision" to 0L)
                tx.set(sightPath, w + mapOf("balance" to Math.addExact(w.number("balance"), sights),
                    "revision" to Math.incrementExact(w.number("revision"))))
            }
            val claimed = previous + ("claimedMask" to (mask or bit))
            tx.set(path, claimed)
            claimed + response + ("granted" to true)
        }
    }
}
