package com.happypuppy.memorylights.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import com.happypuppy.memorylights.domain.enums.GameMode
import com.happypuppy.memorylights.domain.enums.SoundPack
import com.happypuppy.memorylights.domain.enums.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class DataStoreSettingsRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var testScope: TestScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repo: DataStoreSettingsRepository

    @Before
    fun setUp() {
        testScope = TestScope(UnconfinedTestDispatcher())
        val file = File(tempFolder.root, "settings.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { file }
        )
        repo = DataStoreSettingsRepository(dataStore, scope = testScope)
    }

    @After
    fun tearDown() {
        testScope.cancel()
    }

    @Test
    fun `empty store emits default settings`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            val first = awaitItem()
            assertEquals(AppSettings(), first)
            assertEquals(ThemeMode.SYSTEM, first.themeMode)
            assertTrue(first.difficultyEnabled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `setThemeMode persists all modes and invalid stored value falls back to SYSTEM`() =
        runTest(testScope.testScheduler) {
            repo.settingsFlow.test {
                assertEquals(ThemeMode.SYSTEM, awaitItem().themeMode)
                repo.setThemeMode(ThemeMode.AMOLED)
                assertEquals(ThemeMode.AMOLED, awaitItem().themeMode)
                repo.setThemeMode(ThemeMode.SYSTEM)
                assertEquals(ThemeMode.SYSTEM, awaitItem().themeMode)
                repo.setThemeMode(ThemeMode.LIGHT)
                assertEquals(ThemeMode.LIGHT, awaitItem().themeMode)
                dataStore.edit { it[stringPreferencesKey("theme_mode")] = "UNKNOWN_MODE" }
                assertEquals(ThemeMode.SYSTEM, awaitItem().themeMode)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `setSoundPack persists and re-emits`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            assertEquals(SoundPack.STANDARD, awaitItem().soundPack)
            repo.setSoundPack(SoundPack.RETRO)
            assertEquals(SoundPack.RETRO, awaitItem().soundPack)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `unavailable sound pack falls back to STANDARD on read`() = runTest(testScope.testScheduler) {
        repo.isSoundPackAvailable = { it != SoundPack.FUNNY }
        repo.settingsFlow.test {
            assertEquals(SoundPack.STANDARD, awaitItem().soundPack)
            repo.setSoundPack(SoundPack.FUNNY)
            assertEquals(SoundPack.STANDARD, awaitItem().soundPack)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `setHighScore4Button persists`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            assertEquals(0, awaitItem().highScore4Button)
            repo.setHighScore4Button(42)
            assertEquals(42, awaitItem().highScore4Button)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `setHighScore6Button does not affect 4-button score`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            awaitItem()
            repo.setHighScore4Button(10)
            assertEquals(10, awaitItem().highScore4Button)
            repo.setHighScore6Button(20)
            val state = awaitItem()
            assertEquals(10, state.highScore4Button)
            assertEquals(20, state.highScore6Button)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `multiple toggles persist independently`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            awaitItem()
            repo.setVibrateEnabled(false)
            assertEquals(false, awaitItem().vibrateEnabled)
            repo.setSoundEnabled(false)
            val a = awaitItem()
            assertEquals(false, a.vibrateEnabled)
            assertEquals(false, a.soundEnabled)
            repo.setDifficultyEnabled(false)
            val b = awaitItem()
            assertEquals(false, b.difficultyEnabled)
            assertEquals(false, b.vibrateEnabled) // unchanged
            repo.setDifficultyEnabled(true)
            assertEquals(true, awaitItem().difficultyEnabled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `setMemoryLightsPlusEnabled toggles 6-button mode`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            assertEquals(false, awaitItem().memoryLightsPlusEnabled)
            repo.setMemoryLightsPlusEnabled(true)
            assertEquals(true, awaitItem().memoryLightsPlusEnabled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `setPlayerTimeoutSeconds persists`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            assertEquals(10, awaitItem().playerTimeoutSeconds)
            repo.setPlayerTimeoutSeconds(30)
            assertEquals(30, awaitItem().playerTimeoutSeconds)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `setPracticeModeEnabled persists`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            assertEquals(false, awaitItem().practiceModeEnabled)
            repo.setPracticeModeEnabled(true)
            assertEquals(true, awaitItem().practiceModeEnabled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `setAudioOnlyModeEnabled persists`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            assertEquals(false, awaitItem().audioOnlyModeEnabled)
            repo.setAudioOnlyModeEnabled(true)
            assertEquals(true, awaitItem().audioOnlyModeEnabled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `setColorBlindModeEnabled persists`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            assertEquals(false, awaitItem().colorBlindModeEnabled)
            repo.setColorBlindModeEnabled(true)
            assertEquals(true, awaitItem().colorBlindModeEnabled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `setGameMode persists Speed Blitz selection`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            assertEquals(GameMode.CLASSIC, awaitItem().gameMode)
            repo.setGameMode(GameMode.SPEED_BLITZ)
            assertEquals(GameMode.SPEED_BLITZ, awaitItem().gameMode)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `best blitz times persist independently per button-count`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            val initial = awaitItem()
            assertEquals(0L, initial.bestBlitzTime4ButtonMs)
            assertEquals(0L, initial.bestBlitzTime6ButtonMs)
            repo.setBestBlitzTime4ButtonMs(180_000L)
            assertEquals(180_000L, awaitItem().bestBlitzTime4ButtonMs)
            repo.setBestBlitzTime6ButtonMs(240_000L)
            val state = awaitItem()
            assertEquals(180_000L, state.bestBlitzTime4ButtonMs)
            assertEquals(240_000L, state.bestBlitzTime6ButtonMs)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `setDailyChallengeEnabled persists`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            assertEquals(false, awaitItem().dailyChallengeEnabled)
            repo.setDailyChallengeEnabled(true)
            assertEquals(true, awaitItem().dailyChallengeEnabled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `setUnlockedAchievements persists set and reads back`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            assertEquals(emptySet<String>(), awaitItem().unlockedAchievements)
            repo.setUnlockedAchievements(setOf("FirstWin", "Streak3"))
            assertEquals(setOf("FirstWin", "Streak3"), awaitItem().unlockedAchievements)
            // Overwrite — must replace, not append
            repo.setUnlockedAchievements(setOf("FirstWin", "Streak3", "Level10"))
            assertEquals(setOf("FirstWin", "Streak3", "Level10"), awaitItem().unlockedAchievements)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `setDailyCompletion records both day and best level atomically`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            val initial = awaitItem()
            assertEquals(0L, initial.dailyCompletedEpochDay)
            assertEquals(0, initial.dailyBestLevel)
            repo.setDailyCompletion(epochDay = 19_852L, bestLevel = 7)
            val updated = awaitItem()
            assertEquals(19_852L, updated.dailyCompletedEpochDay)
            assertEquals(7, updated.dailyBestLevel)
            cancelAndIgnoreRemainingEvents()
        }
    }

    /**
     * Audit item #24: production path (`fromContext`) owns the IO scope and must
     * cancel it when [DataStoreSettingsRepository.close] is called. We construct
     * an owned scope by hand here because tests can't easily get a real Context;
     * see [StatisticsRepositoryTest.close cancels internally-owned scope] for the
     * parallel coverage.
     */
    @Test
    fun `close cancels internally-owned scope`() {
        val ownedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val owningRepo = DataStoreSettingsRepository(
            dataStore = dataStore,
            scope = ownedScope,
            ownsScope = true
        )
        val job = ownedScope.coroutineContext[Job]!!
        assertTrue("scope is active before close", job.isActive)
        owningRepo.close()
        assertFalse("scope is cancelled after close", job.isActive)
    }

    @Test
    fun `custom fallback pack persists built-in packs and ignores non-built-in CUSTOM`() =
        runTest(testScope.testScheduler) {
            repo.settingsFlow.test {
                assertEquals(SoundPack.STANDARD, awaitItem().customFallbackSoundPack)
                repo.setCustomFallbackSoundPack(SoundPack.FUNNY)
                assertEquals(SoundPack.FUNNY, awaitItem().customFallbackSoundPack)
                repo.setCustomFallbackSoundPack(SoundPack.CUSTOM)
                // Persisted invalid value on disk also falls back safely to STANDARD
                dataStore.edit { it[stringPreferencesKey("custom_fallback_sound_pack")] = "CUSTOM" }
                assertEquals(SoundPack.STANDARD, awaitItem().customFallbackSoundPack)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `setCustomOneSoundMelodyEnabled persists`() = runTest(testScope.testScheduler) {
        repo.settingsFlow.test {
            assertFalse(awaitItem().customOneSoundMelodyEnabled)
            repo.setCustomOneSoundMelodyEnabled(true)
            assertTrue(awaitItem().customOneSoundMelodyEnabled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `close is a no-op when scope is injected`() {
        val injectedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val job = injectedScope.coroutineContext[Job]!!
        val injectedRepo = DataStoreSettingsRepository(
            dataStore = dataStore,
            scope = injectedScope
        )
        injectedRepo.close()
        assertTrue("injected scope is left alone by close", job.isActive)
        injectedScope.cancel()
    }
}
