package com.happypuppy.memorylights.data.repository

import android.content.Context
import android.util.Log
import com.happypuppy.memorylights.data.audio.AudioPcmProcessor
import com.happypuppy.memorylights.domain.enums.CustomSoundSlot
import com.happypuppy.memorylights.domain.enums.SoundPack
import com.happypuppy.memorylights.domain.model.CustomSlotMetadata
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Manages persisted user-recorded custom sound WAV files in app-private storage
 * (`filesDir/custom_sounds/<slot>.wav`), per-slot metadata state, and custom pack preferences.
 */
class CustomSoundRepository internal constructor(
    private val customSoundsDir: File,
    private val settingsRepository: SettingsRepository,
    private val scope: CoroutineScope,
    private val ownsScope: Boolean,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    constructor(
        customSoundsDir: File,
        settingsRepository: SettingsRepository,
        scope: CoroutineScope,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ) : this(
        customSoundsDir = customSoundsDir,
        settingsRepository = settingsRepository,
        scope = scope,
        ownsScope = false,
        ioDispatcher = ioDispatcher
    )

    companion object {
        private const val TAG = "CustomSoundRepository"
        const val CUSTOM_SOUNDS_DIR_NAME = "custom_sounds"

        fun fromContext(
            context: Context,
            settingsRepository: SettingsRepository
        ): CustomSoundRepository = CustomSoundRepository(
            customSoundsDir = File(context.filesDir, CUSTOM_SOUNDS_DIR_NAME),
            settingsRepository = settingsRepository,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            ownsScope = true,
            ioDispatcher = Dispatchers.IO
        )
    }

    private val _slotsMetadata = MutableStateFlow(scanMetadata())
    val slotsMetadata: StateFlow<Map<CustomSoundSlot, CustomSlotMetadata>> = _slotsMetadata.asStateFlow()

    private val _fallbackSoundPack = MutableStateFlow(SoundPack.STANDARD)
    val fallbackSoundPack: StateFlow<SoundPack> = _fallbackSoundPack.asStateFlow()

    private val _oneSoundMelodyEnabled = MutableStateFlow(false)
    val oneSoundMelodyEnabled: StateFlow<Boolean> = _oneSoundMelodyEnabled.asStateFlow()

    init {
        settingsRepository.settingsFlow
            .onEach { settings ->
                _fallbackSoundPack.value = settings.customFallbackSoundPack
                _oneSoundMelodyEnabled.value = settings.customOneSoundMelodyEnabled
            }
            .launchIn(scope)
    }

    fun getSlotFile(slot: CustomSoundSlot): File = File(customSoundsDir, slot.fileName)

    fun getExistingSlotFile(slot: CustomSoundSlot): File? {
        val file = getSlotFile(slot)
        return file.takeIf { it.isFile && it.length() > 44L }
    }

    suspend fun saveSlotWav(
        slot: CustomSoundSlot,
        wavBytes: ByteArray,
        durationMs: Long
    ): File = withContext(ioDispatcher) {
        if (!customSoundsDir.exists()) {
            customSoundsDir.mkdirs()
        }
        val targetFile = getSlotFile(slot)
        val tempFile = File(customSoundsDir, "${slot.fileName}.tmp")
        tempFile.writeBytes(wavBytes)
        if (!tempFile.renameTo(targetFile)) {
            targetFile.writeBytes(wavBytes)
            tempFile.delete()
        }

        _slotsMetadata.update { current ->
            current + (slot to CustomSlotMetadata(slot = slot, isRecorded = true, durationMs = durationMs))
        }
        targetFile
    }

    suspend fun clearSlot(slot: CustomSoundSlot) = withContext(ioDispatcher) {
        val file = getSlotFile(slot)
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "Failed to delete custom sound file: ${file.name}")
        }
        _slotsMetadata.update { current ->
            current + (slot to CustomSlotMetadata(slot = slot, isRecorded = false, durationMs = 0L))
        }
    }

    suspend fun clearAllSlots() = withContext(ioDispatcher) {
        CustomSoundSlot.entries.forEach { slot ->
            val file = getSlotFile(slot)
            if (file.exists() && !file.delete()) {
                Log.w(TAG, "Failed to delete custom sound file during reset: ${file.name}")
            }
        }
        _slotsMetadata.value = CustomSoundSlot.entries.associateWith { slot ->
            CustomSlotMetadata(slot = slot, isRecorded = false, durationMs = 0L)
        }
    }

    fun setFallbackSoundPack(pack: SoundPack) {
        if (!pack.isBuiltIn) {
            Log.w(TAG, "Ignoring non-built-in fallback sound pack: ${pack.name}")
            return
        }
        _fallbackSoundPack.value = pack
        settingsRepository.setCustomFallbackSoundPack(pack)
    }

    fun setOneSoundMelodyEnabled(enabled: Boolean) {
        _oneSoundMelodyEnabled.value = enabled
        settingsRepository.setCustomOneSoundMelodyEnabled(enabled)
    }

    fun refreshMetadata() {
        _slotsMetadata.value = scanMetadata()
    }

    private fun scanMetadata(): Map<CustomSoundSlot, CustomSlotMetadata> =
        CustomSoundSlot.entries.associateWith { slot ->
            val file = getExistingSlotFile(slot)
            if (file != null) {
                val durationMs = try {
                    AudioPcmProcessor.readWavDurationMs(file.readBytes()) ?: 0L
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to parse WAV duration for ${file.name}", e)
                    0L
                }
                CustomSlotMetadata(slot = slot, isRecorded = true, durationMs = durationMs)
            } else {
                CustomSlotMetadata(slot = slot, isRecorded = false, durationMs = 0L)
            }
        }

    fun close() {
        if (ownsScope) {
            scope.cancel()
        }
    }
}
