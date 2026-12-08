package com.happypuppy.memorylights.ui.viewmodels

import com.happypuppy.memorylights.data.audio.AudioClipRecorder
import com.happypuppy.memorylights.data.audio.RecordingErrorReason
import com.happypuppy.memorylights.data.audio.RecordingResult
import com.happypuppy.memorylights.data.manager.SimonSoundManager
import com.happypuppy.memorylights.data.repository.AppSettings
import com.happypuppy.memorylights.data.repository.CustomSoundRepository
import com.happypuppy.memorylights.data.repository.SettingsRepository
import com.happypuppy.memorylights.domain.GameConstants
import com.happypuppy.memorylights.domain.enums.CustomSoundSlot
import com.happypuppy.memorylights.domain.enums.SoundPack
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalCoroutinesApi::class)
class CustomSoundsViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var repoScope: TestScope
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var customSoundRepository: CustomSoundRepository
    private lateinit var soundManager: SimonSoundManager
    private lateinit var fakeRecorder: FakeAudioClipRecorder

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repoScope = TestScope(testDispatcher)
        settingsRepository = mockk(relaxed = true)
        every { settingsRepository.settingsFlow } returns MutableStateFlow(AppSettings())
        customSoundRepository = CustomSoundRepository(
            customSoundsDir = File(tempFolder.root, CustomSoundRepository.CUSTOM_SOUNDS_DIR_NAME),
            settingsRepository = settingsRepository,
            scope = repoScope,
            ioDispatcher = testDispatcher
        )
        soundManager = mockk(relaxed = true)
        coEvery { soundManager.reloadCustomSlot(any()) } returns true
        coEvery { soundManager.reloadCustomPack() } returns true
        fakeRecorder = FakeAudioClipRecorder()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(): CustomSoundsViewModel = CustomSoundsViewModel(
        customSoundRepository = customSoundRepository,
        soundManager = soundManager,
        audioClipRecorder = fakeRecorder,
        processingDispatcher = testDispatcher
    )

    private fun sineSamples(durationMs: Long, amplitude: Double = 14_000.0): ShortArray {
        val sr = GameConstants.CUSTOM_AUDIO_SAMPLE_RATE
        val count = ((durationMs * sr) / 1000L).toInt()
        return ShortArray(count) { i ->
            (amplitude * sin(2.0 * PI * 440.0 * i / sr)).roundToInt().toShort()
        }
    }

    @Test
    fun `recording valid pad clip trims, persists, reloads SoundPool, and previews`() = runTest(testDispatcher) {
        fakeRecorder.nextResult = RecordingResult.Captured(
            samples = sineSamples(350L),
            sampleRate = GameConstants.CUSTOM_AUDIO_SAMPLE_RATE
        )
        val vm = createViewModel()

        vm.onRecordToggle(CustomSoundSlot.GREEN)
        runCurrent()

        verify { soundManager.prepareForRecording() }
        coVerify { soundManager.reloadCustomSlot(CustomSoundSlot.GREEN) }
        coVerify { soundManager.playCustomSlotPreview(CustomSoundSlot.GREEN) }

        val state = vm.uiState.value
        assertNull(state.activeRecordingSlot)
        assertFalse(state.isProcessing)
        assertTrue(state.slots[CustomSoundSlot.GREEN]!!.isRecorded)
        assertTrue(state.feedback is CustomSoundFeedback.Saved)
        val saved = state.feedback as CustomSoundFeedback.Saved
        assertEquals(CustomSoundSlot.GREEN, saved.slot)
        assertFalse(saved.wasTruncated)
    }

    @Test
    fun `too quiet recording emits TooQuiet feedback and does not save`() = runTest(testDispatcher) {
        fakeRecorder.nextResult = RecordingResult.Captured(
            samples = sineSamples(350L, amplitude = 100.0),
            sampleRate = GameConstants.CUSTOM_AUDIO_SAMPLE_RATE
        )
        val vm = createViewModel()

        vm.onRecordToggle(CustomSoundSlot.RED)
        runCurrent()

        assertEquals(CustomSoundFeedback.TooQuiet, vm.uiState.value.feedback)
        assertFalse(vm.uiState.value.slots[CustomSoundSlot.RED]!!.isRecorded)
    }

    @Test
    fun `too short recording emits TooShort feedback and does not save`() = runTest(testDispatcher) {
        fakeRecorder.nextResult = RecordingResult.Captured(
            samples = sineSamples(100L),
            sampleRate = GameConstants.CUSTOM_AUDIO_SAMPLE_RATE
        )
        val vm = createViewModel()

        vm.onRecordToggle(CustomSoundSlot.BLUE)
        runCurrent()

        assertTrue(vm.uiState.value.feedback is CustomSoundFeedback.TooShort)
        assertFalse(vm.uiState.value.slots[CustomSoundSlot.BLUE]!!.isRecorded)
    }

    @Test
    fun `over-max recording truncates to 600ms and reports wasTruncated`() = runTest(testDispatcher) {
        fakeRecorder.nextResult = RecordingResult.Captured(
            samples = sineSamples(1_200L),
            sampleRate = GameConstants.CUSTOM_AUDIO_SAMPLE_RATE
        )
        val vm = createViewModel()

        vm.onRecordToggle(CustomSoundSlot.YELLOW)
        runCurrent()

        val feedback = vm.uiState.value.feedback as CustomSoundFeedback.Saved
        assertEquals(GameConstants.CUSTOM_PAD_MAX_DURATION_MS, feedback.durationMs)
        assertTrue(feedback.wasTruncated)
    }

    @Test
    fun `tapping record again stops active capture early`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<RecordingResult>()
        fakeRecorder.deferredResult = gate
        val vm = createViewModel()

        vm.onRecordToggle(CustomSoundSlot.GREEN)
        assertEquals(CustomSoundSlot.GREEN, vm.uiState.value.activeRecordingSlot)

        vm.onRecordToggle(CustomSoundSlot.GREEN)
        assertTrue("Second tap must call stopRecording()", fakeRecorder.stopCalled)

        gate.complete(RecordingResult.Captured(sineSamples(300L), GameConstants.CUSTOM_AUDIO_SAMPLE_RATE))
        runCurrent()
        assertTrue(vm.uiState.value.slots[CustomSoundSlot.GREEN]!!.isRecorded)
    }

    @Test
    fun `cancelActiveOperations cancels microphone immediately for ON_PAUSE safety`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<RecordingResult>()
        fakeRecorder.deferredResult = gate
        val vm = createViewModel()

        vm.onRecordToggle(CustomSoundSlot.ERROR)
        assertEquals(CustomSoundSlot.ERROR, vm.uiState.value.activeRecordingSlot)

        vm.cancelActiveOperations()
        assertTrue(fakeRecorder.cancelCalled)
        assertNull(vm.uiState.value.activeRecordingSlot)
    }

    @Test
    fun `recorder hardware error surfaces typed RecordingError feedback`() = runTest(testDispatcher) {
        fakeRecorder.nextResult = RecordingResult.Error(RecordingErrorReason.INIT_FAILED)
        val vm = createViewModel()

        vm.onRecordToggle(CustomSoundSlot.PURPLE)
        runCurrent()

        assertEquals(
            CustomSoundFeedback.RecordingError(RecordingErrorReason.INIT_FAILED),
            vm.uiState.value.feedback
        )
    }

    @Test
    fun `clearSlot and resetAll update repository and reload SoundManager`() = runTest(testDispatcher) {
        fakeRecorder.nextResult = RecordingResult.Captured(sineSamples(350L), GameConstants.CUSTOM_AUDIO_SAMPLE_RATE)
        val vm = createViewModel()

        vm.onRecordToggle(CustomSoundSlot.GREEN)
        vm.onRecordToggle(CustomSoundSlot.RED)
        runCurrent()
        assertTrue(vm.uiState.value.hasAnyRecording)

        vm.clearSlot(CustomSoundSlot.GREEN)
        runCurrent()
        assertFalse(vm.uiState.value.slots[CustomSoundSlot.GREEN]!!.isRecorded)
        assertTrue(vm.uiState.value.slots[CustomSoundSlot.RED]!!.isRecorded)

        vm.resetAll()
        runCurrent()
        assertFalse(vm.uiState.value.hasAnyRecording)
        assertEquals(CustomSoundFeedback.AllReset, vm.uiState.value.feedback)
        coVerify { soundManager.reloadCustomPack() }
    }

    @Test
    fun `fallback pack and 1-Sound Melody toggle sync to repository and SoundManager`() = runTest(testDispatcher) {
        val vm = createViewModel()

        vm.setFallbackPack(SoundPack.FUNNY)
        runCurrent()
        assertEquals(SoundPack.FUNNY, vm.uiState.value.fallbackPack)
        verify { soundManager.setCustomFallbackPack(SoundPack.FUNNY) }
        coVerify { soundManager.reloadCustomPack() }

        vm.setOneSoundMelodyEnabled(true)
        assertTrue(vm.uiState.value.oneSoundMelodyEnabled)
        verify { soundManager.setOneSoundMelodyEnabled(true) }
    }

    @Test
    fun `testSequence plays 4 pads plus error sound and completes`() = runTest(testDispatcher) {
        val vm = createViewModel()

        vm.toggleTestSequence()
        assertTrue(vm.uiState.value.isTestingSequence)

        advanceTimeBy(3_500L)
        runCurrent()

        assertFalse(vm.uiState.value.isTestingSequence)
        coVerify { soundManager.playCustomSlotPreview(CustomSoundSlot.GREEN) }
        coVerify { soundManager.playCustomSlotPreview(CustomSoundSlot.RED) }
        coVerify { soundManager.playCustomSlotPreview(CustomSoundSlot.YELLOW) }
        coVerify { soundManager.playCustomSlotPreview(CustomSoundSlot.BLUE) }
        coVerify { soundManager.playCustomSlotPreview(CustomSoundSlot.ERROR) }
    }

    private class FakeAudioClipRecorder : AudioClipRecorder {
        var nextResult: RecordingResult = RecordingResult.Cancelled
        var deferredResult: CompletableDeferred<RecordingResult>? = null
        var stopCalled = false
        var cancelCalled = false

        override suspend fun record(
            maxDurationMs: Long,
            sampleRate: Int,
            onProgress: (level: Float, elapsedMs: Long) -> Unit
        ): RecordingResult {
            onProgress(0.6f, 200L)
            return deferredResult?.await() ?: nextResult
        }

        override fun stopRecording() {
            stopCalled = true
        }

        override fun cancelRecording() {
            cancelCalled = true
        }
    }
}
