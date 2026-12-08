package com.happypuppy.memorylights.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.happypuppy.memorylights.data.audio.AudioClipRecorder
import com.happypuppy.memorylights.data.audio.AudioPcmProcessor
import com.happypuppy.memorylights.data.audio.AudioProcessResult
import com.happypuppy.memorylights.data.audio.RecordingErrorReason
import com.happypuppy.memorylights.data.audio.RecordingResult
import com.happypuppy.memorylights.data.manager.SimonSoundManager
import com.happypuppy.memorylights.data.repository.CustomSoundRepository
import com.happypuppy.memorylights.domain.GameConstants
import com.happypuppy.memorylights.domain.enums.CustomSoundSlot
import com.happypuppy.memorylights.domain.enums.SoundPack
import com.happypuppy.memorylights.domain.model.CustomSlotMetadata
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Typed feedback events surfaced by [CustomSoundsViewModel] so the UI renders
 * localized messages from `strings.xml` without embedding copy in the ViewModel.
 */
sealed interface CustomSoundFeedback {
    data class Saved(
        val slot: CustomSoundSlot,
        val durationMs: Long,
        val wasTruncated: Boolean
    ) : CustomSoundFeedback

    data object TooQuiet : CustomSoundFeedback

    data class TooShort(
        val slot: CustomSoundSlot,
        val minDurationMs: Long
    ) : CustomSoundFeedback

    data class RecordingError(val reason: RecordingErrorReason) : CustomSoundFeedback

    data class SlotCleared(val slot: CustomSoundSlot) : CustomSoundFeedback

    data object AllReset : CustomSoundFeedback
}

data class CustomSoundsUiState(
    val slots: Map<CustomSoundSlot, CustomSlotMetadata> = CustomSoundSlot.entries.associateWith {
        CustomSlotMetadata(it)
    },
    val fallbackPack: SoundPack = SoundPack.STANDARD,
    val oneSoundMelodyEnabled: Boolean = false,
    val activeRecordingSlot: CustomSoundSlot? = null,
    val recordingLevel: Float = 0f,
    val recordingElapsedMs: Long = 0L,
    val recordingMaxMs: Long = GameConstants.CUSTOM_RECORDING_WINDOW_MS,
    val isProcessing: Boolean = false,
    val isTestingSequence: Boolean = false,
    val testingSlot: CustomSoundSlot? = null,
    val feedback: CustomSoundFeedback? = null
) {
    val hasAnyRecording: Boolean
        get() = slots.values.any { it.isRecorded }
}

/**
 * ViewModel for the Custom Sound Studio screen. Owns tap-to-record lifecycle,
 * PCM post-processing, repository persistence, SoundPool hot-reload, and sequence auditioning.
 */
class CustomSoundsViewModel(
    private val customSoundRepository: CustomSoundRepository,
    private val soundManager: SimonSoundManager,
    private val audioClipRecorder: AudioClipRecorder,
    private val processingDispatcher: CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        CustomSoundsUiState(
            slots = customSoundRepository.slotsMetadata.value,
            fallbackPack = customSoundRepository.fallbackSoundPack.value,
            oneSoundMelodyEnabled = customSoundRepository.oneSoundMelodyEnabled.value
        )
    )
    val uiState: StateFlow<CustomSoundsUiState> = _uiState.asStateFlow()

    private var recordingJob: Job? = null
    private var testSequenceJob: Job? = null

    init {
        customSoundRepository.slotsMetadata
            .onEach { slots -> _uiState.update { it.copy(slots = slots) } }
            .launchIn(viewModelScope)

        customSoundRepository.fallbackSoundPack
            .onEach { pack -> _uiState.update { it.copy(fallbackPack = pack) } }
            .launchIn(viewModelScope)

        customSoundRepository.oneSoundMelodyEnabled
            .onEach { enabled -> _uiState.update { it.copy(oneSoundMelodyEnabled = enabled) } }
            .launchIn(viewModelScope)
    }

    /**
     * Tap-to-record toggle: starts recording [slot], or stops early if [slot] is already recording.
     */
    fun onRecordToggle(slot: CustomSoundSlot) {
        val current = _uiState.value
        if (current.activeRecordingSlot == slot) {
            stopRecording()
            return
        }
        if (current.activeRecordingSlot != null || current.isProcessing) {
            return
        }

        stopTestSequence()
        soundManager.prepareForRecording()

        recordingJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeRecordingSlot = slot,
                    recordingLevel = 0f,
                    recordingElapsedMs = 0L,
                    recordingMaxMs = GameConstants.CUSTOM_RECORDING_WINDOW_MS,
                    isProcessing = false,
                    feedback = null
                )
            }

            val result = audioClipRecorder.record(
                maxDurationMs = GameConstants.CUSTOM_RECORDING_WINDOW_MS,
                sampleRate = GameConstants.CUSTOM_AUDIO_SAMPLE_RATE
            ) { level, elapsedMs ->
                _uiState.update {
                    if (it.activeRecordingSlot == slot) {
                        it.copy(recordingLevel = level, recordingElapsedMs = elapsedMs)
                    } else {
                        it
                    }
                }
            }

            when (result) {
                is RecordingResult.Cancelled -> {
                    _uiState.update {
                        it.copy(
                            activeRecordingSlot = null,
                            recordingLevel = 0f,
                            recordingElapsedMs = 0L,
                            isProcessing = false
                        )
                    }
                }
                is RecordingResult.Error -> {
                    _uiState.update {
                        it.copy(
                            activeRecordingSlot = null,
                            recordingLevel = 0f,
                            recordingElapsedMs = 0L,
                            isProcessing = false,
                            feedback = CustomSoundFeedback.RecordingError(result.reason)
                        )
                    }
                }
                is RecordingResult.Captured -> {
                    _uiState.update {
                        it.copy(
                            activeRecordingSlot = null,
                            recordingLevel = 0f,
                            isProcessing = true
                        )
                    }

                    val processed = withContext(processingDispatcher) {
                        AudioPcmProcessor.process(
                            rawSamples = result.samples,
                            minDurationMs = slot.minDurationMs,
                            maxDurationMs = slot.maxDurationMs,
                            sampleRate = result.sampleRate
                        )
                    }

                    when (processed) {
                        is AudioProcessResult.TooQuiet -> {
                            _uiState.update {
                                it.copy(
                                    isProcessing = false,
                                    recordingElapsedMs = 0L,
                                    feedback = CustomSoundFeedback.TooQuiet
                                )
                            }
                        }
                        is AudioProcessResult.TooShort -> {
                            _uiState.update {
                                it.copy(
                                    isProcessing = false,
                                    recordingElapsedMs = 0L,
                                    feedback = CustomSoundFeedback.TooShort(slot, processed.minDurationMs)
                                )
                            }
                        }
                        is AudioProcessResult.Success -> {
                            customSoundRepository.saveSlotWav(
                                slot = slot,
                                wavBytes = processed.wavBytes,
                                durationMs = processed.durationMs
                            )
                            soundManager.reloadCustomSlot(slot)
                            soundManager.playCustomSlotPreview(slot)
                            _uiState.update {
                                it.copy(
                                    isProcessing = false,
                                    recordingElapsedMs = 0L,
                                    feedback = CustomSoundFeedback.Saved(
                                        slot = slot,
                                        durationMs = processed.durationMs,
                                        wasTruncated = processed.wasTruncated
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun stopRecording() {
        audioClipRecorder.stopRecording()
    }

    /**
     * Immediately cancel any active microphone capture or sequence test.
     * Called on lifecycle ON_PAUSE and in [onCleared].
     */
    fun cancelActiveOperations() {
        stopTestSequence()
        audioClipRecorder.cancelRecording()
        recordingJob?.cancel()
        recordingJob = null
        _uiState.update {
            it.copy(
                activeRecordingSlot = null,
                recordingLevel = 0f,
                recordingElapsedMs = 0L,
                isProcessing = false
            )
        }
    }

    fun playSlot(slot: CustomSoundSlot) {
        val current = _uiState.value
        if (current.activeRecordingSlot != null || current.isProcessing) return
        stopTestSequence()
        viewModelScope.launch {
            soundManager.playCustomSlotPreview(slot)
        }
    }

    fun clearSlot(slot: CustomSoundSlot) {
        val current = _uiState.value
        if (current.activeRecordingSlot != null || current.isProcessing) return
        stopTestSequence()
        viewModelScope.launch {
            customSoundRepository.clearSlot(slot)
            soundManager.reloadCustomSlot(slot)
            _uiState.update { it.copy(feedback = CustomSoundFeedback.SlotCleared(slot)) }
        }
    }

    fun resetAll() {
        cancelActiveOperations()
        viewModelScope.launch {
            customSoundRepository.clearAllSlots()
            soundManager.reloadCustomPack()
            _uiState.update { it.copy(feedback = CustomSoundFeedback.AllReset) }
        }
    }

    fun setFallbackPack(pack: SoundPack) {
        if (!pack.isBuiltIn) return
        customSoundRepository.setFallbackSoundPack(pack)
        soundManager.setCustomFallbackPack(pack)
        viewModelScope.launch {
            soundManager.reloadCustomPack()
        }
    }

    fun setOneSoundMelodyEnabled(enabled: Boolean) {
        customSoundRepository.setOneSoundMelodyEnabled(enabled)
        soundManager.setOneSoundMelodyEnabled(enabled)
    }

    fun toggleTestSequence() {
        val current = _uiState.value
        if (current.isTestingSequence) {
            stopTestSequence()
            return
        }
        if (current.activeRecordingSlot != null || current.isProcessing) {
            return
        }

        val sequence = listOf(
            CustomSoundSlot.GREEN,
            CustomSoundSlot.RED,
            CustomSoundSlot.YELLOW,
            CustomSoundSlot.BLUE,
            CustomSoundSlot.ERROR
        )

        testSequenceJob = viewModelScope.launch {
            _uiState.update { it.copy(isTestingSequence = true) }
            try {
                for (slot in sequence) {
                    val highlightSlot = if (_uiState.value.oneSoundMelodyEnabled && slot.button != null) {
                        CustomSoundSlot.MELODY
                    } else {
                        slot
                    }
                    _uiState.update { it.copy(testingSlot = highlightSlot) }
                    soundManager.playCustomSlotPreview(slot)
                    delay(if (slot.isError) 700L else 550L)
                }
            } finally {
                _uiState.update { it.copy(isTestingSequence = false, testingSlot = null) }
            }
        }
    }

    private fun stopTestSequence() {
        testSequenceJob?.cancel()
        testSequenceJob = null
        soundManager.stopAllSounds()
        _uiState.update { it.copy(isTestingSequence = false, testingSlot = null) }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedback = null) }
    }

    override fun onCleared() {
        cancelActiveOperations()
    }
}
