package com.paper.sudoku.presentation.game

import android.content.Context
import android.media.SoundPool
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.R
import com.paper.sudoku.domain.model.SudokuCell
import com.paper.sudoku.util.FeedbackController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GameplayAudioTest {
    @Test fun openingOnlyIncludesExistingInkOncePerEntry() {
        val cells = listOf(SudokuCell(0, 0, 4, given = true), SudokuCell(0, 1, 5),
            SudokuCell(0, 2, notes = setOf(1, 3)), SudokuCell(0, 3))
        val saved = GameUiState(boardLoadId = 1, restoredBoard = true, isLoading = false, cells = cells)
        val opening = requireNotNull(saved.openingFor(-1))
        for (index in 0..2) assertTrue(opening.includes(index, cells[index]))
        assertFalse(opening.includes(3, cells[3]))
        assertFalse(opening.includes(3, cells[3].copy(value = 7)))
        assertFalse(opening.includes(2, cells[2].copy(notes = setOf(1))))
        assertNull(saved.copy(selectedIndex = 2).openingFor(1))
        assertNull(saved.copy(paused = true).openingFor(-1))
        assertNull(saved.copy(isReview = true).openingFor(-1))
        assertTrue(saved.openingFor(-1) !== opening)
        assertTrue(saved.copy(boardLoadId = 2, restoredBoard = false).openingFor(1) != null)
    }

    @Test fun togglingSoundBetweenPopsAndAccentsTakesEffectOnTheNextEvent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val feedback = FeedbackController(context, View(context))
        val pool = shadowOf(ReflectionHelpers.getField<SoundPool>(feedback, "soundPool"))
        try {
            feedback.prepareAccents()
            val samples = listOf(R.raw.correct_number_pop, R.raw.paper_pair, R.raw.paper_trio, R.raw.paper_glint,
                R.raw.paper_loading)
            samples.forEach { pool.notifyResourceLoaded(it, true) }
            var expected = 0
            for (enabled in listOf(false, true, false)) {
                if (enabled) expected++
                feedback.correctEntry(enabled)
                feedback.reveal(enabled)
                samples.drop(1).dropLast(1).forEach { feedback.accent(it, enabled) }
                if (!enabled) feedback.silenceAccent()
                samples.forEach { assertEquals(expected, pool.getResourcePlaybacks(it).size) }
            }
        } finally {
            feedback.release()
        }
    }
}
