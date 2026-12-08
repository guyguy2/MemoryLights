package com.happypuppy.memorylights

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.happypuppy.memorylights.data.audio.AudioClipRecorder
import com.happypuppy.memorylights.data.audio.RecordingResult
import com.happypuppy.memorylights.data.manager.SimonSoundManager
import com.happypuppy.memorylights.data.repository.AppSettings
import com.happypuppy.memorylights.data.repository.CustomSoundRepository
import com.happypuppy.memorylights.data.repository.SettingsRepository
import com.happypuppy.memorylights.domain.GameConstants
import com.happypuppy.memorylights.domain.enums.CustomSoundSlot
import com.happypuppy.memorylights.domain.enums.SoundPack
import com.happypuppy.memorylights.domain.enums.ThemeMode
import com.happypuppy.memorylights.domain.model.CustomSlotMetadata
import com.happypuppy.memorylights.ui.screens.CustomSoundsScreen
import com.happypuppy.memorylights.ui.screens.CustomSoundsScreenTags
import com.happypuppy.memorylights.ui.screens.MicrophoneDeniedSettingsDialog
import com.happypuppy.memorylights.ui.screens.MicrophoneRationaleDialog
import com.happypuppy.memorylights.ui.screens.ResetCustomSoundsDialog
import com.happypuppy.memorylights.ui.screens.SoundAndHapticsScreen
import com.happypuppy.memorylights.ui.theme.MyApplicationTheme
import com.happypuppy.memorylights.ui.viewmodels.CustomSoundsUiState
import com.happypuppy.memorylights.ui.viewmodels.CustomSoundsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class CustomSoundsUiTest {

    @get:Rule
    val rule = createComposeRule()

    @Before
    fun setUp() {
        rule.enableAccessibilityChecks()
    }

    private fun checkAllWindows() {
        rule.waitForIdle()
        rule.onAllNodes(isRoot()).tryPerformAccessibilityChecks()
    }

    private fun sineSamples(durationMs: Long, amplitude: Double = 14_000.0): ShortArray {
        val sr = GameConstants.CUSTOM_AUDIO_SAMPLE_RATE
        val count = ((durationMs * sr) / 1000L).toInt()
        return ShortArray(count) { i ->
            (amplitude * sin(2.0 * PI * 440.0 * i / sr)).roundToInt().toShort()
        }
    }

    @Test
    fun soundAndHapticsScreen_showsCustomSoundsRowWithEditButton() {
        var selectedPack: SoundPack? = null
        var editClicks = 0

        rule.setContent {
            MyApplicationTheme(themeMode = ThemeMode.DARK) {
                SoundAndHapticsScreen(
                    currentSoundPack = SoundPack.STANDARD,
                    onSoundPackSelected = { selectedPack = it },
                    onEditCustomSounds = { editClicks++ },
                    onBackPressed = {}
                )
            }
        }

        rule.onNodeWithText("My Custom Sounds").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Edit").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, editClicks)

        rule.onNodeWithText("My Custom Sounds").performClick()
        assertEquals(SoundPack.CUSTOM, selectedPack)
        checkAllWindows()
    }

    @Test
    fun customSoundsScreen_endToEndRecordTrimValidatePersistAndMelodyWithFakeRecorder() {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val testDir = File(targetContext.cacheDir, "custom_sounds_ui_test_${System.currentTimeMillis()}")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val fakeSettings = InMemorySettingsRepository()
        val repository = CustomSoundRepository(
            customSoundsDir = testDir,
            settingsRepository = fakeSettings,
            scope = scope
        )
        val soundManager = SimonSoundManager(targetContext, repository)
        val fakeRecorder = ControllableFakeRecorder()
        val viewModel = CustomSoundsViewModel(
            customSoundRepository = repository,
            soundManager = soundManager,
            audioClipRecorder = fakeRecorder
        )

        try {
            rule.setContent {
                val state by viewModel.uiState.collectAsState()
                MyApplicationTheme(themeMode = ThemeMode.AMOLED) {
                    CustomSoundsScreen(
                        uiState = state,
                        hasMicrophone = true,
                        onRecordClick = { viewModel.onRecordToggle(it) },
                        onStopRecording = { viewModel.stopRecording() },
                        onPlayClick = { viewModel.playSlot(it) },
                        onClearClick = { viewModel.clearSlot(it) },
                        onTestSequenceClick = { viewModel.toggleTestSequence() },
                        onResetAllConfirm = { viewModel.resetAll() },
                        onFallbackPackSelected = { viewModel.setFallbackPack(it) },
                        onOneSoundMelodyToggled = { viewModel.setOneSoundMelodyEnabled(it) },
                        onFeedbackDismissed = { viewModel.clearFeedback() },
                        onBackPressed = {}
                    )
                }
            }

            // 1. Record a valid 350ms clip for GREEN
            fakeRecorder.nextResult = RecordingResult.Captured(
                samples = sineSamples(350L),
                sampleRate = GameConstants.CUSTOM_AUDIO_SAMPLE_RATE
            )
            rule.onNodeWithTag(CustomSoundsScreenTags.recordButton(CustomSoundSlot.GREEN))
                .performScrollTo()
                .performClick()

            rule.waitUntil(timeoutMillis = 5_000L) {
                viewModel.uiState.value.slots[CustomSoundSlot.GREEN]?.isRecorded == true
            }
            assertTrue(
                "WAV file must be persisted on disk",
                repository.getExistingSlotFile(CustomSoundSlot.GREEN) != null
            )

            // 2. Playback of recorded GREEN slot works without crashing
            rule.onNodeWithTag(CustomSoundsScreenTags.playButton(CustomSoundSlot.GREEN))
                .performScrollTo()
                .performClick()
            rule.waitForIdle()

            // 3. Too-quiet clip on RED is rejected and slot stays unrecorded
            fakeRecorder.nextResult = RecordingResult.Captured(
                samples = sineSamples(350L, amplitude = 80.0),
                sampleRate = GameConstants.CUSTOM_AUDIO_SAMPLE_RATE
            )
            rule.onNodeWithTag(CustomSoundsScreenTags.recordButton(CustomSoundSlot.RED))
                .performScrollTo()
                .performClick()
            rule.waitForIdle()
            assertEquals(false, viewModel.uiState.value.slots[CustomSoundSlot.RED]?.isRecorded)

            // 4. Switch fallback pack to Funny
            rule.onNodeWithText("Funny").performScrollTo().performClick()
            rule.waitForIdle()
            assertEquals(SoundPack.FUNNY, viewModel.uiState.value.fallbackPack)

            // 5. Enable 1-Sound Melody mode and record melody clip
            rule.onNodeWithTag(CustomSoundsScreenTags.MELODY_SWITCH)
                .performScrollTo()
                .performClick()
            rule.waitForIdle()
            assertTrue(viewModel.uiState.value.oneSoundMelodyEnabled)

            fakeRecorder.nextResult = RecordingResult.Captured(
                samples = sineSamples(400L),
                sampleRate = GameConstants.CUSTOM_AUDIO_SAMPLE_RATE
            )
            rule.onNodeWithTag(CustomSoundsScreenTags.recordButton(CustomSoundSlot.MELODY))
                .performScrollTo()
                .performClick()
            rule.waitUntil(timeoutMillis = 5_000L) {
                viewModel.uiState.value.slots[CustomSoundSlot.MELODY]?.isRecorded == true
            }

            // 6. Persistence across simulated app restart (new repository instance against same dir)
            val restartedRepo = CustomSoundRepository(
                customSoundsDir = testDir,
                settingsRepository = fakeSettings,
                scope = scope
            )
            assertTrue(restartedRepo.slotsMetadata.value[CustomSoundSlot.GREEN]!!.isRecorded)
            assertTrue(restartedRepo.slotsMetadata.value[CustomSoundSlot.MELODY]!!.isRecorded)

            // 7. Reset All dialog & confirmation wipes custom recordings
            rule.onNodeWithTag(CustomSoundsScreenTags.RESET_ALL_BUTTON)
                .performScrollTo()
                .performClick()
            rule.onNodeWithText("Reset custom sounds?").assertIsDisplayed()
            checkAllWindows()
            rule.onNodeWithText("Reset").performClick()

            rule.waitUntil(timeoutMillis = 5_000L) {
                !viewModel.uiState.value.hasAnyRecording
            }
            checkAllWindows()
        } finally {
            soundManager.release()
            scope.cancel()
            testDir.deleteRecursively()
        }
    }

    @Test
    fun customSoundsScreen_recordingAndNoMicAnd2xFontScale_passAccessibilityChecks() {
        rule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.0f)
            ) {
                MyApplicationTheme(themeMode = ThemeMode.LIGHT, reducedMotionOverride = true) {
                    Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                        CustomSoundsScreen(
                            uiState = CustomSoundsUiState(
                                slots = CustomSoundSlot.entries.associateWith { slot ->
                                    if (slot == CustomSoundSlot.GREEN) {
                                        CustomSlotMetadata(slot, isRecorded = true, durationMs = 420L)
                                    } else {
                                        CustomSlotMetadata(slot)
                                    }
                                },
                                activeRecordingSlot = CustomSoundSlot.RED,
                                recordingLevel = 0.72f,
                                recordingElapsedMs = 800L
                            ),
                            hasMicrophone = false,
                            onRecordClick = {},
                            onStopRecording = {},
                            onPlayClick = {},
                            onClearClick = {},
                            onTestSequenceClick = {},
                            onResetAllConfirm = {},
                            onFallbackPackSelected = {},
                            onOneSoundMelodyToggled = {},
                            onFeedbackDismissed = {},
                            onBackPressed = {}
                        )
                    }
                }
            }
        }

        val list = rule.onNodeWithTag(CustomSoundsScreenTags.SLOT_LIST)
        rule.onNodeWithTag(CustomSoundsScreenTags.NO_MIC_BANNER).assertIsDisplayed()
        rule.onNodeWithTag(CustomSoundsScreenTags.ACTIVE_RECORDER_CARD).assertIsDisplayed()
        rule.onNodeWithTag(CustomSoundsScreenTags.LEVEL_METER).assertIsDisplayed()
        checkAllWindows()

        list.performScrollToNode(hasText("Standard Pads"))
        rule.onNodeWithText("Standard Pads").assert(isHeading())
        list.performScrollToNode(hasTestTag(CustomSoundsScreenTags.recordButton(CustomSoundSlot.GREEN)))
        rule.onNodeWithTag(CustomSoundsScreenTags.recordButton(CustomSoundSlot.GREEN))
            .assertIsNotEnabled()
        list.performScrollToNode(hasContentDescription("Stop recording Red sound"))
        rule.onNodeWithContentDescription("Stop recording Red sound")
            .assertIsEnabled()
        checkAllWindows()
    }

    @Test
    fun customSoundDialogs_passAccessibilityChecks() {
        rule.setContent {
            MyApplicationTheme(themeMode = ThemeMode.DARK) {
                ResetCustomSoundsDialog(onConfirm = {}, onDismiss = {})
            }
        }
        checkAllWindows()
    }

    @Test
    fun permissionDialogs_passAccessibilityChecks() {
        rule.setContent {
            MyApplicationTheme(themeMode = ThemeMode.LIGHT) {
                MicrophoneRationaleDialog(onAllow = {}, onDismiss = {})
            }
        }
        checkAllWindows()
    }

    @Test
    fun permissionDeniedDialog_passesAccessibilityChecks() {
        rule.setContent {
            MyApplicationTheme(themeMode = ThemeMode.AMOLED) {
                MicrophoneDeniedSettingsDialog(onOpenSettings = {}, onDismiss = {})
            }
        }
        checkAllWindows()
    }

    private class ControllableFakeRecorder : AudioClipRecorder {
        var nextResult: RecordingResult = RecordingResult.Cancelled

        override suspend fun record(
            maxDurationMs: Long,
            sampleRate: Int,
            onProgress: (level: Float, elapsedMs: Long) -> Unit
        ): RecordingResult {
            onProgress(0.65f, 350L)
            return nextResult
        }

        override fun stopRecording() {}
        override fun cancelRecording() {}
    }

    private class InMemorySettingsRepository : SettingsRepository {
        private val flow = MutableStateFlow(AppSettings())
        override val settingsFlow: Flow<AppSettings> = flow

        override fun setSoundPack(pack: SoundPack) { flow.value = flow.value.copy(soundPack = pack) }
        override fun setHighScore4Button(score: Int) { flow.value = flow.value.copy(highScore4Button = score) }
        override fun setHighScore6Button(score: Int) { flow.value = flow.value.copy(highScore6Button = score) }
        override fun setVibrateEnabled(enabled: Boolean) { flow.value = flow.value.copy(vibrateEnabled = enabled) }
        override fun setSoundEnabled(enabled: Boolean) { flow.value = flow.value.copy(soundEnabled = enabled) }
        override fun setDifficultyEnabled(enabled: Boolean) { flow.value = flow.value.copy(difficultyEnabled = enabled) }
        override fun setMemoryLightsPlusEnabled(enabled: Boolean) { flow.value = flow.value.copy(memoryLightsPlusEnabled = enabled) }
        override fun setPlayerTimeoutSeconds(seconds: Int) { flow.value = flow.value.copy(playerTimeoutSeconds = seconds) }
        override fun setPracticeModeEnabled(enabled: Boolean) { flow.value = flow.value.copy(practiceModeEnabled = enabled) }
        override fun setReverseModeEnabled(enabled: Boolean) { flow.value = flow.value.copy(reverseModeEnabled = enabled) }
        override fun setAudioOnlyModeEnabled(enabled: Boolean) { flow.value = flow.value.copy(audioOnlyModeEnabled = enabled) }
        override fun setColorBlindModeEnabled(enabled: Boolean) { flow.value = flow.value.copy(colorBlindModeEnabled = enabled) }
        override fun setGameMode(mode: com.happypuppy.memorylights.domain.enums.GameMode) { flow.value = flow.value.copy(gameMode = mode) }
        override fun setBestBlitzTime4ButtonMs(ms: Long) { flow.value = flow.value.copy(bestBlitzTime4ButtonMs = ms) }
        override fun setBestBlitzTime6ButtonMs(ms: Long) { flow.value = flow.value.copy(bestBlitzTime6ButtonMs = ms) }
        override fun setDailyChallengeEnabled(enabled: Boolean) { flow.value = flow.value.copy(dailyChallengeEnabled = enabled) }
        override fun setDailyCompletion(epochDay: Long, bestLevel: Int) {
            flow.value = flow.value.copy(dailyCompletedEpochDay = epochDay, dailyBestLevel = bestLevel)
        }
        override fun setThemeMode(mode: ThemeMode) { flow.value = flow.value.copy(themeMode = mode) }
        override fun setUnlockedAchievements(ids: Set<String>) { flow.value = flow.value.copy(unlockedAchievements = ids) }
        override fun setCustomFallbackSoundPack(pack: SoundPack) {
            flow.value = flow.value.copy(customFallbackSoundPack = pack)
        }
        override fun setCustomOneSoundMelodyEnabled(enabled: Boolean) {
            flow.value = flow.value.copy(customOneSoundMelodyEnabled = enabled)
        }
        override fun close() {}
    }
}
