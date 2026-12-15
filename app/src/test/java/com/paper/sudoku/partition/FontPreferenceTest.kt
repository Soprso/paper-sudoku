package com.paper.sudoku.partition

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.data.cloud.SyncableSettings
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.domain.model.AppFont
import com.paper.sudoku.domain.model.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FontPreferenceTest {
    private lateinit var file: File
    private lateinit var scope: CoroutineScope
    private lateinit var store: DataStore<Preferences>
    private lateinit var repository: SettingsRepository
    private val partition = PartitionState.readyGuest()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        file = File(context.cacheDir, "font-${UUID.randomUUID()}.preferences_pb")
        openStore()
    }

    private fun openStore() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        store = PreferenceDataStoreFactory.create(scope = scope) { file }
        repository = SettingsRepository(store, partitionState = partition)
    }

    @After
    fun tearDown() = runBlocking {
        scope.coroutineContext[Job]!!.cancelAndJoin()
        file.delete()
        Unit
    }

    @Test
    fun `default and unknown preferences fall back to Patrick Hand`() = runBlocking {
        assertEquals(AppFont.PATRICK_HAND, AppSettings().fontStyle)
        assertEquals(AppFont.PATRICK_HAND, repository.settings.first().fontStyle)
        store.edit { it[stringPreferencesKey("device_font_style")] = "unknown-future-font" }
        assertEquals(AppFont.PATRICK_HAND, repository.settings.first().fontStyle)
    }

    @Test
    fun `all font choices persist after closing and reopening DataStore`() = runBlocking {
        for (font in AppFont.entries) {
            repository.setFontStyle(font)
            scope.coroutineContext[Job]!!.cancelAndJoin()
            openStore()
            assertEquals(font, repository.settings.first().fontStyle)
        }
    }

    @Test
    fun `font is shared by guest and accounts but gameplay settings remain isolated`() = runBlocking {
        repository.setFontStyle(AppFont.MANROPE)
        repository.setSoundEnabled(false)
        partition.activate("account-a")
        assertEquals(AppFont.MANROPE, repository.settings.first().fontStyle)
        assertTrue(repository.settings.first().soundEnabled)
        repository.setFontStyle(AppFont.NUNITO)
        partition.activate("account-b")
        assertEquals(AppFont.NUNITO, repository.settings.first().fontStyle)
        partition.activate(null)
        assertEquals(AppFont.NUNITO, repository.settings.first().fontStyle)
        assertFalse(repository.settings.first().soundEnabled)
    }

    @Test
    fun `guest copy and cloud settings never copy overwrite or stamp the device font`() = runBlocking {
        repository.setSoundEnabled(false)
        val before = repository.syncableSettings.first()
        repository.setFontStyle(AppFont.NUNITO)
        assertEquals(before, repository.syncableSettings.first())
        repository.copyPartition(PartitionIds.GUEST, "account-a")
        partition.activate("account-a")
        repository.applySyncedSettings(SyncableSettings())
        assertEquals(AppFont.NUNITO, repository.settings.first().fontStyle)
        val fontKeys = store.data.first().asMap().keys.filter { it.name.contains("font_style") }
        assertEquals(listOf("device_font_style"), fontKeys.map { it.name })
    }
}
