package com.paper.sudoku.championship

import com.paper.sudoku.domain.championship.ChampionshipWeek
import com.paper.sudoku.domain.championship.Round
import com.paper.sudoku.domain.engine.PuzzleSource
import com.paper.sudoku.domain.engine.SudokuDifficultyClassifier
import com.paper.sudoku.domain.engine.SudokuGenerator
import com.paper.sudoku.domain.engine.SudokuSolver
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** Private immutable server record. Do not serialize this object to an API response. */
class Paper private constructor(
    val week: ChampionshipWeek,
    val eventId: String,
    private val grids: Map<Round, String>,
    private val answers: Map<Round, String>,
    private val deadlines: Map<String, Instant>
) {
    val version = MessageDigest.getInstance("SHA-256")
        .digest(("v1:$eventId:" + Round.entries.joinToString(":") { grids.getValue(it) }).toByteArray())
        .joinToString("") { "%02x".format(it) }
    val validationAt: Instant = deadlines.values.max()

    // Private archive adapter only. Reverification reconstructs answers from unique grids.
    fun archiveGrids(): Map<Round, String> = grids.toMap()
    fun archiveDeadlines(): Map<String, Instant> = deadlines.toMap()
    fun deadline(zone: String): Instant = requireNotNull(deadlines[zone])

    /** Bind only the server's registration snapshot, never a device-supplied offset. */
    fun enroll(uid: String, publicationId: String, zone: String, registeredAt: Instant,
               acceptedVersion: String, publicName: String): Enrollment {
        require(uid.isNotBlank() && publicationId.isNotBlank() && acceptedVersion == version)
        require(publicName.isNotBlank() && zone in ZoneId.getAvailableZoneIds())
        val closes = deadline(zone)
        require(registeredAt < closes)
        return Enrollment(uid, publicationId, zone, registeredAt, version, closes, publicName)
    }

    internal fun clues(round: Round) = grids.getValue(round)
    internal fun matches(round: Round, grid: String) = answers.getValue(round) == grid

    companion object {
        fun verify(week: ChampionshipWeek, grids: Map<Round, String>, eventId: String = week.id,
                   deadlines: Map<String, Instant> = ZoneId.getAvailableZoneIds().associateWith {
                       week.closes
                   }): Paper {
            require(deadlines.isNotEmpty() && deadlines.values.all { it > week.opens && it < week.resultsAt })
            val copy = grids.toMap()
            require(copy.keys == Round.entries.toSet() && copy.values.distinct().size == 4)
            val classifier = SudokuDifficultyClassifier()
            val answers = copy.mapValues { (round, grid) ->
                require(grid.matches(Regex("[0-9]{81}")))
                val board = com.paper.sudoku.domain.model.SudokuBoard.fromGridString(grid)
                require(SudokuSolver.hasUniqueSolution(board))
                require(classifier.classify(board) == round.difficulty)
                requireNotNull(SudokuSolver.solve(board)).toGridString()
            }
            return Paper(week, eventId, copy, answers, deadlines.toMap())
        }
    }
}

interface PaperArchive {
    fun read(eventId: String): Paper?
    /** Atomic create-only, enforce opening cutoff at commit. Return winner of a concurrent create. */
    fun createBeforeOpening(paper: Paper): Paper
}

class PaperGenerator(
    private val archive: PaperArchive,
    private val clock: Clock,
    private val source: PuzzleSource = SudokuGenerator(),
    private val seed: () -> Long = SecureRandom()::nextLong
) {
    fun prepare(week: ChampionshipWeek, eventId: String = week.id): Paper {
        archive.read(eventId)?.let { return it }
        // Preparation may recover after the Monday registration boundary, but
        // never after the competitive event opens.
        check(clock.instant() < week.opens)
        val grids = mutableMapOf<Round, String>()
        for (round in Round.entries) {
            val grid = (1..8).firstNotNullOfOrNull {
                source.generate(round.difficulty, seed()).initial.toGridString()
                    .takeUnless { it in grids.values }
            } ?: error("Duplicate grids for ${week.id} $round")
            grids[round] = grid
        }
        val paper = Paper.verify(week, grids, eventId)
        check(clock.instant() < week.opens)
        return archive.createBeforeOpening(paper)
    }
}
