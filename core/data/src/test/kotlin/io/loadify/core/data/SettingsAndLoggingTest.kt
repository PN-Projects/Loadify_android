package io.loadify.core.data

import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import io.kotest.matchers.longs.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.loadify.core.data.logging.RingFileLogger
import io.loadify.core.data.settings.DataStoreSettingsRepository
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.download.DestinationType
import io.loadify.core.model.getOrNull
import io.loadify.core.model.media.QualityPreset
import io.loadify.core.model.settings.Settings
import io.loadify.core.testing.FakeClock
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsAndLoggingTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val silent = object : AppLogger {
        override fun debug(tag: String, message: String) = Unit
        override fun info(tag: String, message: String) = Unit
        override fun warn(tag: String, message: String, error: Throwable?) = Unit
        override fun error(tag: String, message: String, error: Throwable?) = Unit
    }

    private fun TestScope.store(file: File = File(temp.root, "settings.preferences_pb")) =
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = backgroundScope,
            produceFile = { file },
        )

    @Test
    fun `defaults, update round-trip and validation`() = runTest {
        val repo = DataStoreSettingsRepository(store(), silent)
        repo.settings.first() shouldBe Settings()
        val updated = repo.update {
            it.copy(maxParallel = 99, defaultQuality = QualityPreset.P720, saveLocationType = DestinationType.SAF_TREE)
        }
        val saved = requireNotNull(updated.getOrNull())
        saved.maxParallel shouldBe Settings.MAX_PARALLEL
        // SAF without a URI is repaired to the default location.
        saved.saveLocationType shouldBe DestinationType.MEDIASTORE
        repo.settings.first() shouldBe saved
    }

    @Test
    fun `wrong types and unknown enum names read as defaults`() = runTest {
        val dataStore = store()
        dataStore.edit {
            it[stringPreferencesKey("max_parallel")] = "lots"
            it[stringPreferencesKey("default_quality")] = "P9000"
        }
        val settings = DataStoreSettingsRepository(dataStore, silent).settings.first()
        settings.maxParallel shouldBe Settings.DEFAULT_PARALLEL
        settings.defaultQuality shouldBe QualityPreset.P1080
    }

    @Test
    fun `a corrupt settings file is replaced by defaults`() = runTest {
        val file = File(temp.root, "corrupt.preferences_pb").apply {
            writeBytes(byteArrayOf(0x7, 0x7, 0x7, 0x7, 0x0, 0x1))
        }
        DataStoreSettingsRepository(store(file), silent).settings.first() shouldBe Settings()
    }

    @Test
    fun `ring logger rotates and stays bounded`() = runTest(UnconfinedTestDispatcher()) {
        val dir = temp.newFolder("logs")
        val logger =
            RingFileLogger(
                dir,
                FakeClock(),
                backgroundScope,
                UnconfinedTestDispatcher(testScheduler),
                mirrorToLogcat = false,
                maxBytes = 4_096,
            )
        repeat(500) { logger.info("Test", "line $it with some padding to fill the file quickly") }
        logger.files.sumOf { it.length() } shouldBeLessThanOrEqual 4_096L + 200
        logger.files.first().readText().lines().filter { it.isNotBlank() }.last().contains("line 499") shouldBe true
    }

    @Test
    fun `ring logger never throws when the disk refuses writes`() = runTest(UnconfinedTestDispatcher()) {
        val notADir = temp.newFile("blocked")
        val logger =
            RingFileLogger(
                notADir,
                FakeClock(),
                backgroundScope,
                UnconfinedTestDispatcher(testScheduler),
                mirrorToLogcat = false,
            )
        logger.error("Test", "x", IllegalStateException("boom"))
        logger.droppedLines shouldBe 1
    }
}
