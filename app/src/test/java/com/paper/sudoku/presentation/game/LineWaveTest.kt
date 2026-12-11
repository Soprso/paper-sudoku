package com.paper.sudoku.presentation.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.test.runTest

class LineWaveTest {
    @Test
    fun `row wave travels left to right`() {
        val event = LineCompletionEvent(puzzleKey = "key", row = 2)
        assertEquals((18..26).toList(), event.rowCells())
    }

    @Test
    fun `column wave travels top to bottom`() {
        val event = LineCompletionEvent(puzzleKey = "key", column = 4)
        assertEquals(listOf(4, 13, 22, 31, 40, 49, 58, 67, 76), event.columnCells())
    }

    @Test
    fun `single entry can queue row column and box`() {
        val event = LineCompletionEvent(puzzleKey = "key", row = 3, column = 6, subgrid = 4)
        assertEquals((27..35).toList(), event.rowCells())
        assertEquals(listOf(6, 15, 24, 33, 42, 51, 60, 69, 78), event.columnCells())
        // Box 4 cells: rows 3-5, cols 3-5.
        assertEquals(listOf(40, 39, 30, 31, 32, 41, 50, 49, 48), event.subgridCells())
    }

    @Test
    fun `a completed unit animates only once per puzzle`() {
        val seen = mutableSetOf<String>()
        val event = LineCompletionEvent(puzzleKey = "key", row = 0, column = 8)
        val first = event.takeUnseen(seen)
        assertNotNull(first)
        assertEquals(0, first!!.row)
        assertEquals(8, first.column)
        assertNull(first.subgrid)
        assertNull(event.takeUnseen(seen))
    }

    @Test
    fun `only the new half of an event is replayed`() {
        val seen = mutableSetOf<String>()
        val event = LineCompletionEvent(puzzleKey = "key", row = 0, column = 8)
        seen.add("key:row:0") // row already played
        val remaining = event.takeUnseen(seen)
        assertNotNull(remaining)
        assertNull(remaining!!.row)
        assertEquals(8, remaining.column)
        assertNull(remaining.subgrid)
    }

    @Test
    fun `different puzzles animate their own lines`() {
        val seen = mutableSetOf<String>()
        val event1 = LineCompletionEvent(puzzleKey = "daily", row = 4)
        val event2 = LineCompletionEvent(puzzleKey = "level", row = 4)
        assertNotNull(event1.takeUnseen(seen))
        assertNotNull(event2.takeUnseen(seen))
    }

    @Test
    fun `out of range lines produce no cells`() {
        val event = LineCompletionEvent(puzzleKey = "key", row = 9, column = -1)
        assertTrue(event.rowCells().isEmpty())
        assertTrue(event.columnCells().isEmpty())
        assertNull(event.takeUnseen(mutableSetOf()))
    }

    @Test
    fun `number scales up then settles back`() {
        assertEquals(1f, waveFrameAt(0f).scale, 0.001f)
        val rising = waveFrameAt(50f).scale
        assertTrue(rising > 1f)
        assertTrue(rising < WAVE_PEAK_SCALE)
        assertEquals(WAVE_PEAK_SCALE, waveFrameAt(SCALE_UP_MS).scale, 0.001f)
        val settling = waveFrameAt(SCALE_UP_MS + SCALE_DOWN_MS / 2f).scale
        assertTrue(settling > 1f && settling < WAVE_PEAK_SCALE)
        assertEquals(1f, waveFrameAt(GLOW_FADE_OUT_START_MS).scale, 0.001f)
    }

    @Test
    fun `highlight rises and fades around the number pulse`() {
        assertEquals(0f, waveFrameAt(0f).highlight, 0.001f)
        val rising = waveFrameAt(50f).highlight
        assertTrue(rising > 0f && rising < 1f)
        assertEquals(1f, waveFrameAt(GLOW_IN_MS).highlight, 0.001f)
        assertEquals(1f, waveFrameAt(GLOW_FADE_OUT_START_MS).highlight, 0.001f)
        val fading = waveFrameAt(GLOW_FADE_OUT_START_MS + GLOW_FADE_OUT_MS / 2f).highlight
        assertTrue(fading > 0f && fading < 1f)
        assertEquals(0f, waveFrameAt(CELL_TOTAL_MS).highlight, 0.001f)
    }

    @Test
    fun peakScaleIsAlways132Percent() {
        assertEquals(WAVE_PEAK_SCALE, waveFrameAt(SCALE_UP_MS).scale, 0.001f)
        assertEquals(1.32f, WAVE_PEAK_SCALE, 0.001f)
        assertTrue(WAVE_PEAK_SCALE <= 1.35f)
    }

    @Test
    fun `subgrid spiral follows exact nine-step sequence`() {
        // Box 0: rows 0-2, cols 0-2 → cells 0,1,2,9,10,11,18,19,20
        // Exact spiral order: centre=10, mid-left=9, top-left=0, top-mid=1, top-right=2,
        // mid-right=11, bottom-right=20, bottom-mid=19, bottom-left=18
        val spiral = subgridSpiralCells(0)
        assertEquals(9, spiral.size)
        assertEquals(10, spiral[0]) // centre
        assertEquals(9, spiral[1]) // mid-left
        assertEquals(0, spiral[2]) // top-left
        assertEquals(1, spiral[3]) // top-middle
        assertEquals(2, spiral[4]) // top-right
        assertEquals(11, spiral[5]) // mid-right
        assertEquals(20, spiral[6]) // bottom-right
        assertEquals(19, spiral[7]) // bottom-middle
        assertEquals(18, spiral[8]) // bottom-left
    }

    @Test
    fun `subgrid event animates only once per puzzle`() {
        val seen = mutableSetOf<String>()
        val event = LineCompletionEvent(puzzleKey = "key", subgrid = 4)
        assertEquals(4, event.takeUnseen(seen)!!.subgrid)
        assertNull(event.takeUnseen(seen))
    }

    @Test
    fun `a subgrid can still animate when its row already did`() {
        val seen = mutableSetOf<String>()
        seen.add("key:row:0") // row 0 already played
        val event = LineCompletionEvent(puzzleKey = "key", row = 0, column = 0, subgrid = 0)
        val remaining = event.takeUnseen(seen)
        assertNotNull(remaining)
        assertNull(remaining!!.row)
        assertEquals(0, remaining.column)
        assertEquals(0, remaining.subgrid)
    }

    @Test
    fun `priority order is row then column then box`() {
        val event = LineCompletionEvent(puzzleKey = "key", row = 0, column = 0, subgrid = 0)
        val phases = buildCompletionPhases(event)
        assertEquals(3, phases.size)
        val (rowPhase, colPhase, boxPhase) = phases
        // Row 0: cells 0-8
        assertEquals(9, rowPhase.size)
        // Column 0 minus row 0: cells 9,18,27,36,45,54,63,72
        assertEquals(8, colPhase.size)
        // Box 0 minus row 0 and column 0: cells 10,11,19,20
        assertEquals(4, boxPhase.size)
        // Box phase order: centre(10), mid-right(11), bottom-right(20), bottom-mid(19)
        assertEquals(10, boxPhase[0])
        assertEquals(11, boxPhase[1])
        assertEquals(20, boxPhase[2])
        assertEquals(19, boxPhase[3])
    }

    @Test
    fun `no cell appears in two phases`() {
        val event = LineCompletionEvent(puzzleKey = "key", row = 0, column = 0, subgrid = 0)
        val phases = buildCompletionPhases(event)
        val allCells = phases.flatten().toSet()
        assertEquals(phases.sumOf { it.size }, allCells.size)
    }

    @Test
    fun `each cell animates exactly once per event`() {
        val event = LineCompletionEvent(puzzleKey = "key", row = 0, column = 0, subgrid = 0)
        val phases = buildCompletionPhases(event)
        val cellCount = phases.sumOf { it.size }
        assertEquals(9 + 8 + 4, cellCount)
    }

    @Test
    fun `whole wave finishes within reasonable time`() {
        val maxPhaseDuration = WAVE_START_DELAY_MS + (8 * CELL_DELAY_MS) + CELL_TOTAL_MS
        assertTrue(maxPhaseDuration in 1000f..2000f)
    }

    @Test
    fun exactRelativeSpiralCoordinateOrder() {
        val expected = listOf(
            1 to 1, 1 to 0, 0 to 0, 0 to 1, 0 to 2,
            1 to 2, 2 to 2, 2 to 1, 2 to 0
        )
        assertEquals(expected, SUBGRID_SPIRAL_RELATIVE_CELLS)
    }

    @Test
    fun absoluteSpiralMappingIsCorrectForEveryBox() {
        for (box in 0..8) {
            val startRow = (box / 3) * 3
            val startCol = (box % 3) * 3
            val expected = SUBGRID_SPIRAL_RELATIVE_CELLS.map { (r, c) ->
                (startRow + r) * 9 + startCol + c
            }
            assertEquals("box=$box", expected, subgridSpiralCells(box))
        }
    }

    @Test
    fun topLeftCentreAndBottomRightBoxesHaveExpectedAbsoluteOrder() {
        assertEquals(listOf(10, 9, 0, 1, 2, 11, 20, 19, 18), subgridSpiralCells(0))
        assertEquals(listOf(40, 39, 30, 31, 32, 41, 50, 49, 48), subgridSpiralCells(4))
        assertEquals(listOf(70, 69, 60, 61, 62, 71, 80, 79, 78), subgridSpiralCells(8))
    }

    @Test
    fun schedulerRecordsActualSpiralStartOrderAtEightyMillisecondStagger() = runTest {
        val expectedIndices = subgridSpiralCells(4)
        val recordedIndices = mutableListOf<Int>()
        val recordedStartTimes = mutableListOf<Long>()
        val scheduler = testScheduler
        scheduleCellStarts(expectedIndices) { cell, _ ->
            recordedIndices += cell
            recordedStartTimes += scheduler.currentTime
        }
        assertEquals(expectedIndices, recordedIndices)
        assertEquals(List(9) { it * CELL_DELAY_MS.toLong() }, recordedStartTimes)
    }

    @Test
    fun phaseConstructionDoesNotSortAndPreservesEligibleSpiralOrder() {
        val event = LineCompletionEvent(puzzleKey = "key", subgrid = 8)
        assertEquals(listOf(subgridSpiralCells(8)), buildCompletionPhases(event))
    }

    @Test
    fun rowColumnBoxPriorityAndSharedCellsKeepSpiralOrder() {
        val phases = buildCompletionPhases(
            LineCompletionEvent(puzzleKey = "key", row = 0, column = 0, subgrid = 0)
        )
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 7, 8), phases[0])
        assertEquals(listOf(9, 18, 27, 36, 45, 54, 63, 72), phases[1])
        assertEquals(listOf(10, 11, 20, 19), phases[2])
    }

    @Test
    fun duplicateCompletionEventIsRejected() {
        val seen = mutableSetOf<String>()
        val event = LineCompletionEvent(puzzleKey = "puzzle", subgrid = 4)
        assertNotNull(event.takeUnseen(seen))
        assertNull(event.takeUnseen(seen))
    }
}
