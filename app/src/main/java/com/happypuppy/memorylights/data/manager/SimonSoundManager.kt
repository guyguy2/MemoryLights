package com.happypuppy.memorylights.data.manager

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.happypuppy.memorylights.BuildConfig
import com.happypuppy.memorylights.R
import com.happypuppy.memorylights.data.repository.CustomSoundRepository
import com.happypuppy.memorylights.domain.GameConstants
import com.happypuppy.memorylights.domain.enums.CustomSoundSlot
import com.happypuppy.memorylights.domain.enums.SimonButton
import com.happypuppy.memorylights.domain.enums.SoundPack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages sound effects for the Memory Lights game with support for multiple sound packs.
 * Features:
 * - Lazy loading: Only loads current sound pack at startup, others on demand
 * - Memory-aware: Releases unused sound packs when memory is low
 * - Audio focus: Properly handles audio focus for integration with other apps
 * - Graceful degradation: Falls back to haptic feedback when sounds fail
 * - Volume control: Supports master volume adjustment
 */
class SimonSoundManager(
    private val context: Context,
    private val customSoundRepository: CustomSoundRepository? = null
) : ComponentCallbacks2 {

    enum class GameSfx(val resourceName: String) {
        PAD_CLICK("sfx_pad_click"),
        LEVEL_UP("sfx_level_up"),
        SPEED_UP("sfx_speed_up"),
        HIGH_SCORE("sfx_high_score"),
        BLITZ_VICTORY("sfx_blitz_victory")
    }

    companion object {
        private const val TAG = "SimonSoundManager"

        /**
         * Resolve raw resource ID by canonical resource name using direct R.raw references.
         */
        internal fun getResourceId(resourceName: String): Int = when (resourceName) {
            // Standard sound pack - all 6 buttons
            "standard_green_tone" -> R.raw.standard_green_tone
            "standard_red_tone" -> R.raw.standard_red_tone
            "standard_yellow_tone" -> R.raw.standard_yellow_tone
            "standard_blue_tone" -> R.raw.standard_blue_tone
            "standard_purple_tone" -> R.raw.standard_purple_tone
            "standard_orange_tone" -> R.raw.standard_orange_tone
            "standard_error_tone" -> R.raw.standard_error_tone

            // Funny sound pack - all 6 buttons
            "funny_green_tone" -> R.raw.funny_green_tone
            "funny_red_tone" -> R.raw.funny_red_tone
            "funny_yellow_tone" -> R.raw.funny_yellow_tone
            "funny_blue_tone" -> R.raw.funny_blue_tone
            "funny_purple_tone" -> R.raw.funny_purple_tone
            "funny_orange_tone" -> R.raw.funny_orange_tone
            "funny_error_tone" -> R.raw.funny_error_tone

            // Electronic sound pack - all 6 buttons
            "electronic_green_tone" -> R.raw.electronic_green_tone
            "electronic_red_tone" -> R.raw.electronic_red_tone
            "electronic_yellow_tone" -> R.raw.electronic_yellow_tone
            "electronic_blue_tone" -> R.raw.electronic_blue_tone
            "electronic_purple_tone" -> R.raw.electronic_purple_tone
            "electronic_orange_tone" -> R.raw.electronic_orange_tone
            "electronic_error_tone" -> R.raw.electronic_error_tone

            // Retro sound pack - all 6 buttons
            "retro_green_tone" -> R.raw.retro_green_tone
            "retro_red_tone" -> R.raw.retro_red_tone
            "retro_yellow_tone" -> R.raw.retro_yellow_tone
            "retro_blue_tone" -> R.raw.retro_blue_tone
            "retro_purple_tone" -> R.raw.retro_purple_tone
            "retro_orange_tone" -> R.raw.retro_orange_tone
            "retro_error_tone" -> R.raw.retro_error_tone

            // Musical sound pack - all 6 buttons
            "musical_green_tone" -> R.raw.musical_green_tone
            "musical_red_tone" -> R.raw.musical_red_tone
            "musical_yellow_tone" -> R.raw.musical_yellow_tone
            "musical_blue_tone" -> R.raw.musical_blue_tone
            "musical_purple_tone" -> R.raw.musical_purple_tone
            "musical_orange_tone" -> R.raw.musical_orange_tone
            "musical_error_tone" -> R.raw.musical_error_tone

            // Sci-Fi sound pack - all 6 buttons
            "scifi_green_tone" -> R.raw.scifi_green_tone
            "scifi_red_tone" -> R.raw.scifi_red_tone
            "scifi_yellow_tone" -> R.raw.scifi_yellow_tone
            "scifi_blue_tone" -> R.raw.scifi_blue_tone
            "scifi_purple_tone" -> R.raw.scifi_purple_tone
            "scifi_orange_tone" -> R.raw.scifi_orange_tone
            "scifi_error_tone" -> R.raw.scifi_error_tone

            // Nature sound pack - all 6 buttons
            "nature_green_tone" -> R.raw.nature_green_tone
            "nature_red_tone" -> R.raw.nature_red_tone
            "nature_yellow_tone" -> R.raw.nature_yellow_tone
            "nature_blue_tone" -> R.raw.nature_blue_tone
            "nature_purple_tone" -> R.raw.nature_purple_tone
            "nature_orange_tone" -> R.raw.nature_orange_tone
            "nature_error_tone" -> R.raw.nature_error_tone

            // Universal event and tactile SFX
            "sfx_pad_click" -> R.raw.sfx_pad_click
            "sfx_level_up" -> R.raw.sfx_level_up
            "sfx_speed_up" -> R.raw.sfx_speed_up
            "sfx_high_score" -> R.raw.sfx_high_score
            "sfx_blitz_victory" -> R.raw.sfx_blitz_victory

            // For all other resources, return 0 (not found)
            else -> 0
        }
    }

    private val soundPool: SoundPool
    private val audioManager: AudioManager by lazy {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    // Audio focus handling
    private var hasAudioFocus = false
    private val audioFocusRequest: AudioFocusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(audioAttributes)
            .setOnAudioFocusChangeListener(audioFocusChangeListener)
            .build()
    }
    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                Log.d(TAG, "Audio focus lost permanently")
                hasAudioFocus = false
                pauseSounds()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                Log.d(TAG, "Audio focus lost transiently")
                hasAudioFocus = false
                pauseSounds()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                Log.d(TAG, "Audio focus lost - ducking")
                // Lower volume instead of pausing for short interruptions
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                Log.d(TAG, "Audio focus gained")
                hasAudioFocus = true
                resumeSounds()
            }
        }
    }

    // Audio attributes for game sounds
    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    // Flag to track if sounds are paused when app is in background
    private var isPaused = false

    // Flag to track if sounds are muted
    private var isMuted = false

    // Master volume control (0.0 to 1.0)
    private var masterVolume = GameConstants.DEFAULT_MASTER_VOLUME

    // Vibration settings and control
    private var vibrateEnabled = true
    private val vibrator: Vibrator by lazy {
        Log.d(TAG, "Initializing vibrator")
        val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        vibratorManager.defaultVibrator
    }

    // Maps to store sound IDs for different sound packs and persistent event SFX
    private val soundPackMap = mutableMapOf<SoundPack, Map<SimonButton, Int>>()
    private val errorSoundMap = mutableMapOf<SoundPack, Int>()
    private val eventSfxMap = mutableMapOf<GameSfx, Int>()

    // Track which sound packs are currently loaded
    private val loadedSoundPacks = mutableSetOf<SoundPack>()

    // Currently active sound pack
    private var currentSoundPack = SoundPack.STANDARD

    // Track load status and async awaiters for slot hot-reloads
    private val loadStatusMap = ConcurrentHashMap<Int, Boolean>()
    private val pendingLoadDeferreds = ConcurrentHashMap<Int, CompletableDeferred<Boolean>>()

    // Custom sound pack state
    private val customRecordedButtons = ConcurrentHashMap.newKeySet<SimonButton>()
    @Volatile
    private var customMelodySoundId: Int? = null
    @Volatile
    private var customFallbackSoundPack: SoundPack =
        customSoundRepository?.fallbackSoundPack?.value ?: SoundPack.STANDARD
    @Volatile
    private var oneSoundMelodyEnabled: Boolean =
        customSoundRepository?.oneSoundMelodyEnabled?.value ?: false

    // Track currently playing streams for polyphonic overlap and clean shutdown
    private val activeButtonStreams = ConcurrentHashMap<SimonButton, Int>()
    private val activeEventStreams = java.util.Collections.synchronizedSet(mutableSetOf<Int>())

    // Callback for sound loading completion
    private var onSoundsLoadedCallback: ((Boolean, String?) -> Unit)? = null

    // Track total sounds to load and loaded count for current loading operation
    private var totalSoundsToLoad = 0
    private var soundsLoadedCount = 0
    private var loadError: String? = null

    // Track if initial loading is complete
    private var initialLoadComplete = false

    init {
        Log.d(TAG, "Initializing SimonSoundManager")

        // Register for memory callbacks
        context.applicationContext.registerComponentCallbacks(this)

        // List all raw resources to verify what's available
        listAllRawResources()

        // Create a SoundPool optimized for short game sounds
        soundPool = SoundPool.Builder()
            .setMaxStreams(10)
            .setAudioAttributes(audioAttributes)
            .build()

        // Set up load listener to track sound loading status
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            val success = status == 0
            loadStatusMap[sampleId] = success
            pendingLoadDeferreds.remove(sampleId)?.complete(success)
            Log.d(TAG, "Sound loaded: ID=$sampleId, Success=$success")

            soundsLoadedCount++
            if (!success) {
                loadError = "Failed to load sound ID: $sampleId"
            }

            // Check if all sounds are loaded for current operation
            if (soundsLoadedCount >= totalSoundsToLoad && totalSoundsToLoad > 0) {
                Log.d(TAG, "Sound pack loaded: $soundsLoadedCount/$totalSoundsToLoad, error=$loadError")
                if (!initialLoadComplete) {
                    initialLoadComplete = true
                    onSoundsLoadedCallback?.invoke(loadError == null, loadError)
                }
            }
        }

        // Lazy loading: Only load the default/current sound pack at startup
        loadCurrentSoundPackOnly()
    }

    /**
     * Set a callback to be notified when all sounds are loaded
     * @param callback Called with (success, errorMessage) when loading completes
     */
    fun setOnSoundsLoadedListener(callback: (Boolean, String?) -> Unit) {
        onSoundsLoadedCallback = callback
        // If sounds are already loaded, call immediately
        if (soundsLoadedCount >= totalSoundsToLoad && totalSoundsToLoad > 0) {
            callback(loadError == null, loadError)
        }
    }

    /**
     * Check if all sounds are loaded
     */
    fun areSoundsLoaded(): Boolean {
        return soundsLoadedCount >= totalSoundsToLoad && totalSoundsToLoad > 0
    }

    /**
     * Get sound loading error message if any
     */
    fun getLoadError(): String? {
        return loadError
    }

    /**
     * Debug-only: list all raw resources to help diagnose resource loading issues.
     * Reflection on R.raw is only acceptable in debug builds.
     */
    private fun listAllRawResources() {
        if (!BuildConfig.DEBUG) return
        try {
            Log.d(TAG, "=== LISTING ALL RAW RESOURCES ===")
            val fields = R.raw::class.java.fields
            if (fields.isEmpty()) {
                Log.e(TAG, "No raw resources found in R.raw!")
            } else {
                for (field in fields) {
                    val resourceName = field.name
                    val resourceId = field.getInt(null)
                    Log.d(TAG, "Raw resource: $resourceName (ID: $resourceId)")
                }
            }
            Log.d(TAG, "=== END OF RAW RESOURCES LIST ===")
        } catch (e: Exception) {
            Log.e(TAG, "Error listing raw resources", e)
        }
    }

    /**
     * Load only the current sound pack and universal event SFX at startup (lazy loading)
     */
    private fun loadCurrentSoundPackOnly() {
        try {
            Log.d(TAG, "Lazy loading: Loading current sound pack (${currentSoundPack.name}) and event SFX")

            // Calculate total sounds to load for initial pack + universal event SFX
            totalSoundsToLoad = SimonButton.entries.size + 1 + GameSfx.entries.size
            soundsLoadedCount = 0
            loadError = null
            Log.d(TAG, "Total sounds to load: $totalSoundsToLoad")

            // Load event SFX once and the current sound pack
            loadEventSfx()
            loadSoundPack(currentSoundPack)
        } catch (e: Exception) {
            Log.e(TAG, "Error loading sounds", e)
            loadError = e.message
        }
    }

    /**
     * Load universal game-feel SFX once for the SoundPool lifetime
     */
    private fun loadEventSfx() {
        GameSfx.entries.forEach { sfx ->
            val resourceId = getResourceId(sfx.resourceName)
            if (resourceId != 0) {
                val soundId = soundPool.load(context, resourceId, 1)
                eventSfxMap[sfx] = soundId
                Log.d(TAG, "Loaded event SFX ${sfx.resourceName}: ID=$soundId")
            } else {
                Log.e(TAG, "Event SFX resource not found: ${sfx.resourceName}")
                soundsLoadedCount++
            }
        }
    }

    /**
     * Ensure a sound pack is loaded, loading it on-demand if necessary
     * @return true if the sound pack is ready to use
     */
    private fun ensureSoundPackLoaded(soundPack: SoundPack): Boolean {
        if (loadedSoundPacks.contains(soundPack)) {
            return true
        }

        Log.d(TAG, "On-demand loading sound pack: ${soundPack.name}")

        // Check if this built-in pack shares resources with an already loaded built-in pack
        if (soundPack.isBuiltIn) {
            val existingPack = loadedSoundPacks.find { it.isBuiltIn && it.resourcePrefix == soundPack.resourcePrefix }
            if (existingPack != null) {
                Log.d(TAG, "Sound pack ${soundPack.name} uses same resources as ${existingPack.name}, reusing")
                soundPackMap[soundPack] = soundPackMap[existingPack] ?: emptyMap()
                errorSoundMap[soundPack] = errorSoundMap[existingPack] ?: 0
                loadedSoundPacks.add(soundPack)
                return true
            }
        }

        // Load the sound pack
        loadSoundPack(soundPack)

        // Note: Loading is asynchronous, so we return false and the caller should retry
        // For simplicity in this implementation, we load synchronously by returning after adding to set
        return loadedSoundPacks.contains(soundPack)
    }

    /**
     * Load sounds for a specific sound pack
     */
    private fun loadSoundPack(soundPack: SoundPack) {
        if (!soundPack.isBuiltIn) {
            loadCustomSoundPack()
            return
        }
        val prefix = soundPack.resourcePrefix
        Log.d(TAG, "Loading sound pack: ${soundPack.name} with prefix: $prefix")

        try {
            // Map to store button sounds for this pack
            val buttonSoundMap = mutableMapOf<SimonButton, Int>()

            // Load sound for each button using the proper prefix
            SimonButton.entries.forEach { button ->
                val resourceName = "${prefix}_${button.name.lowercase()}_tone"
                Log.d(TAG, "🔄 Loading sound for ${button.name}: $resourceName")

                val resourceId = getResourceId(resourceName)

                if (resourceId != 0) {
                    val soundId = soundPool.load(context, resourceId, 1)
                    buttonSoundMap[button] = soundId
                    Log.d(TAG, "✅ Successfully loaded $resourceName sound: ID=$soundId")
                    
                    // Extra logging for PURPLE and ORANGE buttons
                    if (button == SimonButton.PURPLE || button == SimonButton.ORANGE) {
                        Log.i(TAG, "🟣🟠 SPECIAL LOAD: ${button.name} -> ResourceID=$resourceId, SoundID=$soundId")
                    }
                } else {
                    Log.e(TAG, "❌ Resource not found: $resourceName")

                    // Try to debug why resource wasn't found
                    debugResourceNotFound(resourceName)
                    
                    // For PURPLE and ORANGE buttons, try to load a fallback resource
                    if (button == SimonButton.PURPLE || button == SimonButton.ORANGE) {
                        Log.w(TAG, "🔧 FALLBACK LOAD: Trying to load GREEN sound for ${button.name}")
                        val fallbackResourceName = "${prefix}_green_tone"
                        val fallbackResourceId = getResourceId(fallbackResourceName)
                        if (fallbackResourceId != 0) {
                            val fallbackSoundId = soundPool.load(context, fallbackResourceId, 1)
                            buttonSoundMap[button] = fallbackSoundId
                            Log.w(TAG, "⚠️ Loaded fallback sound for ${button.name}: ID=$fallbackSoundId")
                        }
                    }
                }
            }

            // Load error sound for this pack
            val errorResourceName = "${prefix}_error_tone"
            Log.d(TAG, "Looking for error resource: $errorResourceName")

            val errorResourceId = getResourceId(errorResourceName)

            if (errorResourceId != 0) {
                val errorSoundId = soundPool.load(context, errorResourceId, 1)
                errorSoundMap[soundPack] = errorSoundId
                Log.d(TAG, "✓ Loaded $errorResourceName sound: ID=$errorSoundId")
            } else {
                Log.e(TAG, "✗ Error resource not found: $errorResourceName")

                // Try to debug why resource wasn't found
                debugResourceNotFound(errorResourceName)
            }

            // Add the button sound map to the pack map
            soundPackMap[soundPack] = buttonSoundMap

            // Mark this sound pack as loaded
            loadedSoundPacks.add(soundPack)

            // Log summary of loaded sounds for this pack
            logSoundPackSummary(soundPack, buttonSoundMap)

        } catch (e: Exception) {
            Log.e(TAG, "Error loading $prefix sounds", e)
            e.printStackTrace()
        }
    }

    private fun loadCustomSoundPack(): List<Int> {
        val fallbackPack = customFallbackSoundPack.takeIf { it.isBuiltIn } ?: SoundPack.STANDARD
        val loadedIds = mutableListOf<Int>()
        val buttonSoundMap = mutableMapOf<SimonButton, Int>()
        customRecordedButtons.clear()

        try {
            SimonButton.entries.forEach { button ->
                val slot = CustomSoundSlot.fromButton(button)
                val customFile = customSoundRepository?.getExistingSlotFile(slot)
                val soundId = if (customFile != null) {
                    customRecordedButtons.add(button)
                    soundPool.load(customFile.absolutePath, 1)
                } else {
                    loadFallbackRawSound("${fallbackPack.resourcePrefix}_${button.name.lowercase()}_tone")
                }
                if (soundId != 0) {
                    buttonSoundMap[button] = soundId
                    loadedIds.add(soundId)
                }
            }

            val customErrorFile = customSoundRepository?.getExistingSlotFile(CustomSoundSlot.ERROR)
            val errorSoundId = if (customErrorFile != null) {
                soundPool.load(customErrorFile.absolutePath, 1)
            } else {
                loadFallbackRawSound("${fallbackPack.resourcePrefix}_error_tone")
            }
            if (errorSoundId != 0) {
                errorSoundMap[SoundPack.CUSTOM] = errorSoundId
                loadedIds.add(errorSoundId)
            }

            val melodyFile = customSoundRepository?.getExistingSlotFile(CustomSoundSlot.MELODY)
            customMelodySoundId = if (melodyFile != null) {
                val melodyId = soundPool.load(melodyFile.absolutePath, 1)
                if (melodyId != 0) {
                    loadedIds.add(melodyId)
                    melodyId
                } else null
            } else {
                null
            }

            soundPackMap[SoundPack.CUSTOM] = buttonSoundMap
            loadedSoundPacks.add(SoundPack.CUSTOM)
            logSoundPackSummary(SoundPack.CUSTOM, buttonSoundMap)
        } catch (e: Exception) {
            Log.e(TAG, "Error loading CUSTOM sound pack", e)
        }
        return loadedIds
    }

    private fun loadFallbackRawSound(resourceName: String): Int {
        val resourceId = getResourceId(resourceName)
        return if (resourceId != 0) {
            soundPool.load(context, resourceId, 1)
        } else {
            Log.e(TAG, "Fallback raw resource not found: $resourceName")
            0
        }
    }

    private suspend fun awaitSoundLoaded(soundId: Int, timeoutMs: Long = 2_000L): Boolean {
        if (soundId == 0) return false
        loadStatusMap[soundId]?.let { return it }
        val deferred = pendingLoadDeferreds.computeIfAbsent(soundId) { CompletableDeferred() }
        loadStatusMap[soundId]?.let {
            pendingLoadDeferreds.remove(soundId)
            deferred.complete(it)
            return it
        }
        return withTimeoutOrNull(timeoutMs) { deferred.await() } ?: (loadStatusMap[soundId] == true)
    }

    /**
     * Configure the fallback built-in pack used for unrecorded slots in [SoundPack.CUSTOM].
     */
    fun setCustomFallbackPack(pack: SoundPack) {
        if (!pack.isBuiltIn) return
        customFallbackSoundPack = pack
    }

    /**
     * Toggle 1-Sound Melody mode (single custom clip pitch-shifted across all pads).
     */
    fun setOneSoundMelodyEnabled(enabled: Boolean) {
        oneSoundMelodyEnabled = enabled
    }

    /**
     * Stop all playing SoundPool streams before opening AudioRecord so in-app audio
     * never bleeds into the microphone capture.
     */
    fun prepareForRecording() {
        stopAllSounds()
    }

    /**
     * Unload and reload a single custom slot in SoundPool, awaiting load completion
     * so immediate preview playback never drops due to the async-load race.
     */
    suspend fun reloadCustomSlot(slot: CustomSoundSlot): Boolean {
        if (!loadedSoundPacks.contains(SoundPack.CUSTOM)) {
            return reloadCustomPack()
        }

        val fallbackPack = customFallbackSoundPack.takeIf { it.isBuiltIn } ?: SoundPack.STANDARD
        val customFile = customSoundRepository?.getExistingSlotFile(slot)

        return when {
            slot.isMelody -> {
                customMelodySoundId?.let { oldId ->
                    soundPool.unload(oldId)
                    loadStatusMap.remove(oldId)
                }
                if (customFile != null) {
                    val newId = soundPool.load(customFile.absolutePath, 1)
                    customMelodySoundId = if (newId != 0) newId else null
                    awaitSoundLoaded(newId)
                } else {
                    customMelodySoundId = null
                    true
                }
            }
            slot.isError -> {
                errorSoundMap[SoundPack.CUSTOM]?.let { oldId ->
                    soundPool.unload(oldId)
                    loadStatusMap.remove(oldId)
                }
                val newId = if (customFile != null) {
                    soundPool.load(customFile.absolutePath, 1)
                } else {
                    loadFallbackRawSound("${fallbackPack.resourcePrefix}_error_tone")
                }
                if (newId != 0) {
                    errorSoundMap[SoundPack.CUSTOM] = newId
                    awaitSoundLoaded(newId)
                } else {
                    errorSoundMap.remove(SoundPack.CUSTOM)
                    false
                }
            }
            slot.button != null -> {
                val button = slot.button
                val updatedMap = soundPackMap[SoundPack.CUSTOM]?.toMutableMap() ?: mutableMapOf()
                updatedMap[button]?.let { oldId ->
                    soundPool.unload(oldId)
                    loadStatusMap.remove(oldId)
                }
                val newId = if (customFile != null) {
                    customRecordedButtons.add(button)
                    soundPool.load(customFile.absolutePath, 1)
                } else {
                    customRecordedButtons.remove(button)
                    loadFallbackRawSound("${fallbackPack.resourcePrefix}_${button.name.lowercase()}_tone")
                }
                if (newId != 0) {
                    updatedMap[button] = newId
                    soundPackMap[SoundPack.CUSTOM] = updatedMap
                    awaitSoundLoaded(newId)
                } else {
                    updatedMap.remove(button)
                    soundPackMap[SoundPack.CUSTOM] = updatedMap
                    false
                }
            }
            else -> false
        }
    }

    /**
     * Unload and reload the entire [SoundPack.CUSTOM] pack and await completion.
     */
    suspend fun reloadCustomPack(): Boolean {
        unloadCustomSoundPack()
        val loadedIds = loadCustomSoundPack()
        var allReady = true
        for (id in loadedIds) {
            if (!awaitSoundLoaded(id)) {
                allReady = false
            }
        }
        return allReady
    }

    private fun unloadCustomSoundPack() {
        loadedSoundPacks.remove(SoundPack.CUSTOM)
        soundPackMap.remove(SoundPack.CUSTOM)?.values?.forEach { soundId ->
            soundPool.unload(soundId)
            loadStatusMap.remove(soundId)
        }
        errorSoundMap.remove(SoundPack.CUSTOM)?.let { errorSoundId ->
            soundPool.unload(errorSoundId)
            loadStatusMap.remove(errorSoundId)
        }
        customMelodySoundId?.let { melodyId ->
            soundPool.unload(melodyId)
            loadStatusMap.remove(melodyId)
        }
        customMelodySoundId = null
        customRecordedButtons.clear()
    }

    /**
     * Audition a specific custom slot from the Custom Sound Studio (even if another
     * sound pack is currently active for gameplay).
     */
    suspend fun playCustomSlotPreview(slot: CustomSoundSlot) {
        if (isPaused || isMuted) return
        if (!loadedSoundPacks.contains(SoundPack.CUSTOM)) {
            reloadCustomPack()
        }

        when {
            slot.isMelody -> {
                val melodyId = customMelodySoundId
                val targetId = melodyId ?: soundPackMap[SoundPack.CUSTOM]?.get(SimonButton.GREEN) ?: return
                if (!awaitSoundLoaded(targetId)) return
                stopAllSounds()
                val streamId = playSoundWithVolume(targetId, rate = 1.0f)
                if (streamId != 0) {
                    synchronized(activeEventStreams) { activeEventStreams.add(streamId) }
                }
            }
            slot.isError -> {
                val errorId = errorSoundMap[SoundPack.CUSTOM] ?: return
                if (!awaitSoundLoaded(errorId)) return
                stopAllSounds()
                val streamId = playSoundWithVolume(errorId, GameConstants.MAX_VOLUME, rate = 1.0f)
                if (streamId != 0) {
                    synchronized(activeEventStreams) { activeEventStreams.add(streamId) }
                }
            }
            slot.button != null -> {
                val button = slot.button
                activeButtonStreams.remove(button)?.let { soundPool.stop(it) }
                val melodyId = if (oneSoundMelodyEnabled) customMelodySoundId else null
                val (targetId, rate) = if (melodyId != null) {
                    melodyId to CustomSoundSlot.melodyPitchRateFor(button)
                } else {
                    val padId = soundPackMap[SoundPack.CUSTOM]?.get(button) ?: return
                    padId to 1.0f
                }
                if (!awaitSoundLoaded(targetId)) return
                val streamId = playSoundWithVolume(targetId, rate = rate)
                if (streamId != 0) {
                    activeButtonStreams[button] = streamId
                }
            }
        }
    }

    /**
     * Log summary of loaded sounds for a sound pack
     */
    private fun logSoundPackSummary(soundPack: SoundPack, buttonSoundMap: Map<SimonButton, Int>) {
        Log.d(TAG, "=== ${soundPack.name} SOUND PACK SUMMARY ===")
        Log.d(TAG, "Buttons loaded: ${buttonSoundMap.size}/${SimonButton.entries.size}")
        buttonSoundMap.forEach { (button, soundId) ->
            Log.d(TAG, "  - ${button.name}: SoundID=$soundId")
        }
        val errorSoundId = errorSoundMap[soundPack]
        if (errorSoundId != null) {
            Log.d(TAG, "  - ERROR: SoundID=$errorSoundId")
        } else {
            Log.d(TAG, "  - ERROR: Not loaded")
        }
        Log.d(TAG, "===================================")
    }

    /**
     * Debug-only: log diagnostic info when a resource lookup fails.
     * Reflection on R.raw is only acceptable in debug builds.
     */
    private fun debugResourceNotFound(resourceName: String) {
        if (!BuildConfig.DEBUG) return
        Log.e(TAG, "Debug - Attempting to find similar resources:")

        // Check for resources with similar names
        val fields = R.raw::class.java.fields
        var foundSimilar = false

        for (field in fields) {
            val name = field.name
            if (name.contains(resourceName) || resourceName.contains(name)) {
                foundSimilar = true
                Log.e(TAG, "  - Similar resource found: $name")
            }
        }

        if (!foundSimilar) {
            Log.e(TAG, "  - No similar resources found. Check file names in res/raw folder.")
        }

        // Extract prefix information from the resource name
        val parts = resourceName.split("_")
        if (parts.isNotEmpty()) {
            val extractedPrefix = parts[0]
            Log.e(TAG, "  - Resource prefix from name: $extractedPrefix")
            Log.e(TAG, "  - Check if this matches any SoundPack.resourcePrefix value")

            // Log all available resource prefixes for comparison
            SoundPack.entries.forEach { pack ->
                Log.e(TAG, "  - Available prefix: '${pack.resourcePrefix}' from ${pack.name}")
            }
        }

        Log.e(TAG, "  - Ensure your file is named exactly: $resourceName.wav in res/raw folder")
    }

    /**
     * Get the resource ID using direct references instead of dynamic lookup
     */
    private fun getResourceId(resourceName: String): Int {
        Log.d(TAG, "🔍 Looking up resource ID for: $resourceName")
        val resourceId = SimonSoundManager.getResourceId(resourceName)
        if (resourceId == 0) {
            Log.w(TAG, "Resource not found in direct mapping: $resourceName")
        } else {
            Log.d(TAG, "🔍 Resource ID lookup result: $resourceName -> $resourceId")
        }
        return resourceId
    }

    /**
     * Request audio focus before playing sounds
     * @return true if audio focus was granted
     */
    fun requestAudioFocus(): Boolean {
        val result = audioManager.requestAudioFocus(audioFocusRequest)
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        Log.d(TAG, "Audio focus request result: $result, hasAudioFocus=$hasAudioFocus")
        return hasAudioFocus
    }

    /**
     * Abandon audio focus when done playing
     */
    fun abandonAudioFocus() {
        audioManager.abandonAudioFocusRequest(audioFocusRequest)
        hasAudioFocus = false
        Log.d(TAG, "Audio focus abandoned")
    }

    /**
     * Pause all sounds
     * Called when app goes to background
     */
    fun pauseSounds() {
        Log.d(TAG, "Pausing all sounds")
        isPaused = true

        // Stop any currently playing sounds
        stopAllSounds()

        // Auto-pause SoundPool
        soundPool.autoPause()

        // Abandon audio focus
        abandonAudioFocus()
    }

    /**
     * Resume sounds
     * Called when app returns to foreground
     */
    fun resumeSounds() {
        Log.d(TAG, "Resuming sounds")
        isPaused = false

        // Auto-resume SoundPool
        soundPool.autoResume()

        // Request audio focus
        requestAudioFocus()
    }

    /**
     * Change the active sound pack
     * This method ensures the new pack is loaded on-demand if necessary
     */
    fun setSoundPack(soundPack: SoundPack) {
        Log.d(TAG, "Changing sound pack to: ${soundPack.name}")

        // Ensure the sound pack is loaded before switching
        ensureSoundPackLoaded(soundPack)

        currentSoundPack = soundPack
    }

    /**
     * Set whether vibration is enabled. Pure setter — no side effects so
     * toggling the preference does not surprise the user with a buzz.
     */
    fun setVibrationEnabled(enabled: Boolean) {
        Log.d(TAG, "Setting vibration enabled: $enabled")
        vibrateEnabled = enabled
    }

    /**
     * Get current vibration setting
     */
    fun isVibrationEnabled(): Boolean {
        return vibrateEnabled
    }

    /**
     * Check if the vibrator can actually vibrate
     */
    private fun hasVibrator(): Boolean {
        return vibrator.hasVibrator()
    }

    private fun canVibrate(): Boolean = vibrateEnabled && !isPaused && hasVibrator()

    /**
     * Trigger a crisp tactile click haptic on button press
     */
    private fun vibrateButtonPress() {
        if (!canVibrate()) {
            Log.d(TAG, "Vibration disabled, paused, or unavailable - skipping press haptic")
            return
        }

        try {
            if (vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                val effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f)
                    .compose()
                vibrator.vibrate(effect)
            } else {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(25L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to vibrate on button press", e)
        }
    }

    /**
     * Trigger a subtle release tick haptic when lifting off a pad
     */
    private fun vibrateButtonRelease() {
        if (!canVibrate()) return

        try {
            when {
                vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK) -> {
                    val effect = VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.35f)
                        .compose()
                    vibrator.vibrate(effect)
                }
                vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK) -> {
                    val effect = VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.30f)
                        .compose()
                    vibrator.vibrate(effect)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to vibrate on button release", e)
        }
    }

    /**
     * Trigger a crisp ascending double-tick haptic for level-up / speed-up milestones
     */
    private fun vibrateLevelUp() {
        if (!canVibrate()) return

        try {
            if (vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                val effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.55f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.85f, 55)
                    .compose()
                vibrator.vibrate(effect)
            } else {
                val timings = longArrayOf(0, 22, 45, 32)
                vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to vibrate for level up", e)
        }
    }

    /**
     * Trigger a celebratory rise-and-click haptic for high score or Blitz victory
     */
    private fun vibrateCelebration() {
        if (!canVibrate()) return

        try {
            if (vibrator.areAllPrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                )
            ) {
                val effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.75f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 40)
                    .compose()
                vibrator.vibrate(effect)
            } else {
                val timings = longArrayOf(0, 28, 45, 35, 45, 55)
                vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to vibrate for celebration", e)
        }
    }

    /**
     * Trigger a distinct double-buzz waveform when the player misses or times out
     */
    private fun vibrateError() {
        if (!canVibrate()) return

        try {
            val timings = longArrayOf(0, 70, 60, 110)
            val amplitudes = intArrayOf(0, VibrationEffect.DEFAULT_AMPLITUDE, 0, VibrationEffect.DEFAULT_AMPLITUDE)
            vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to vibrate for error", e)
        }
    }

    /**
     * Set whether sounds are muted
     * 
     * @param muted True to mute sounds, false to unmute
     */
    fun setSoundMuted(muted: Boolean) {
        Log.d(TAG, "Setting sound muted: $muted")
        isMuted = muted
    }
    
    /**
     * Get whether sounds are currently muted
     */
    fun isSoundMuted(): Boolean {
        return isMuted
    }
    
    /**
     * Play the sound associated with a specific Simon button using the current sound pack.
     * Supports polyphonic overlap across distinct pads (only stopping a prior stream on
     * the same button) and layers a soft tactile switch click on player taps.
     *
     * @param button The button to play sound for
     * @param isPlayerPressed Whether this sound is from a player pressing a button (for haptics + click)
     */
    fun playSound(button: SimonButton, isPlayerPressed: Boolean = false) {
        Log.d(TAG, "Request to play sound for button: $button with sound pack: ${currentSoundPack.name}, player pressed: $isPlayerPressed")

        // Handle vibration first, independently from sound state (graceful degradation).
        if (isPlayerPressed) {
            vibrateButtonPress()
        }

        // Don't play sound if paused or muted, but vibration was already handled above
        if (isPaused || isMuted) {
            Log.d(TAG, "Sounds are ${if (isPaused) "paused" else "muted"}, not playing sound")
            return
        }

        // Ensure current sound pack is loaded
        if (!loadedSoundPacks.contains(currentSoundPack)) {
            Log.w(TAG, "Sound pack ${currentSoundPack.name} not loaded, attempting to load")
            ensureSoundPackLoaded(currentSoundPack)
        }

        // Stop only an active stream for this same button so other pads' tails overlap smoothly
        activeButtonStreams.remove(button)?.let { soundPool.stop(it) }

        // 1-Sound Melody mode: pitch-shift the single recorded melody clip across all pads
        if (currentSoundPack == SoundPack.CUSTOM && oneSoundMelodyEnabled) {
            val melodyId = customMelodySoundId
            if (melodyId != null && loadStatusMap[melodyId] == true) {
                val rate = CustomSoundSlot.melodyPitchRateFor(button)
                val playId = playSoundWithVolume(melodyId, rate = rate)
                if (playId != 0) {
                    activeButtonStreams[button] = playId
                }
                return
            }
        }

        val soundMap = soundPackMap[currentSoundPack]
        if (soundMap == null) {
            Log.e(TAG, "Sound map not found for sound pack: ${currentSoundPack.name}")
            Log.e(TAG, "Available sound packs: ${soundPackMap.keys.joinToString { it.name }}")
            return
        }

        val soundId = soundMap[button]
        if (soundId == null) {
            Log.w(TAG, "Sound not available for $button in ${currentSoundPack.name}, using haptic feedback only")

            val fallbackSoundId = soundMap[SimonButton.GREEN]
            if (fallbackSoundId != null) {
                Log.i(TAG, "Using GREEN button sound as fallback for ${button.name}")
                val playId = playSoundWithVolume(fallbackSoundId)
                if (playId != 0) activeButtonStreams[button] = playId
                if (isPlayerPressed) playEventSfx(GameSfx.PAD_CLICK, volumeMultiplier = 0.28f)
                return
            }
            return
        }

        val loadStatus = loadStatusMap[soundId] ?: false
        Log.d(TAG, "Playing ${currentSoundPack.name} sound for button $button (ID=$soundId, Loaded=$loadStatus)")

        if (!loadStatus) {
            Log.w(TAG, "Sound hasn't finished loading: $soundId, using haptic feedback only")
            return
        }

        val playId = playSoundWithVolume(soundId)
        if (playId != 0) {
            activeButtonStreams[button] = playId
        }
        val isCustomPadClip = currentSoundPack == SoundPack.CUSTOM && button in customRecordedButtons
        if (isPlayerPressed && !isCustomPadClip) {
            playEventSfx(GameSfx.PAD_CLICK, volumeMultiplier = 0.28f)
        }
    }

    /**
     * Play a subtle haptic tick when the player releases an active pad
     */
    fun playButtonReleaseHaptic() {
        vibrateButtonRelease()
    }

    /**
     * Play the level-up chime and milestone haptic
     */
    fun playLevelUpSound() {
        vibrateLevelUp()
        if (isPaused || isMuted) return
        playEventSfx(GameSfx.LEVEL_UP, volumeMultiplier = 0.85f)
    }

    /**
     * Play the speed-up pulse SFX and milestone haptic
     */
    fun playSpeedUpSound() {
        vibrateLevelUp()
        if (isPaused || isMuted) return
        playEventSfx(GameSfx.SPEED_UP, volumeMultiplier = 0.90f)
    }

    /**
     * Play the high-score celebration fanfare and haptic
     */
    fun playHighScoreSound() {
        vibrateCelebration()
        if (isPaused || isMuted) return
        playEventSfx(GameSfx.HIGH_SCORE, volumeMultiplier = 0.95f)
    }

    /**
     * Play the Speed Blitz victory fanfare and haptic
     */
    fun playBlitzVictorySound() {
        vibrateCelebration()
        if (isPaused || isMuted) return
        playEventSfx(GameSfx.BLITZ_VICTORY, volumeMultiplier = 0.95f)
    }

    private fun playEventSfx(sfx: GameSfx, volumeMultiplier: Float = 1.0f) {
        val soundId = eventSfxMap[sfx] ?: return
        if (loadStatusMap[soundId] != true) return
        val playId = playSoundWithVolume(soundId, volumeMultiplier)
        if (playId != 0) {
            synchronized(activeEventStreams) {
                if (activeEventStreams.size >= 16) {
                    activeEventStreams.clear()
                }
                activeEventStreams.add(playId)
            }
        }
    }

    /**
     * Play a sound with the current master volume setting and playback rate, returning its SoundPool stream ID
     */
    private fun playSoundWithVolume(
        soundId: Int,
        volumeMultiplier: Float = 1.0f,
        rate: Float = 1.0f
    ): Int {
        val volume = masterVolume * volumeMultiplier
        val clampedVolume = volume.coerceIn(GameConstants.MIN_VOLUME, GameConstants.MAX_VOLUME)
        val clampedRate = rate.coerceIn(0.5f, 2.0f)

        val playId = soundPool.play(soundId, clampedVolume, clampedVolume, 1, 0, clampedRate)
        if (playId == 0) {
            Log.e(TAG, "Failed to play sound (playId=0)")
        } else {
            Log.d(TAG, "Playing sound (playId=$playId, volume=$clampedVolume, rate=$clampedRate)")
        }
        return playId
    }

    /**
     * Stop all currently playing sounds
     */
    fun stopAllSounds() {
        activeButtonStreams.values.forEach { streamId ->
            soundPool.stop(streamId)
        }
        activeButtonStreams.clear()
        synchronized(activeEventStreams) {
            activeEventStreams.forEach { streamId ->
                soundPool.stop(streamId)
            }
            activeEventStreams.clear()
        }
    }

    /**
     * Play the error sound for when player makes a mistake using the current sound pack.
     * Implements graceful degradation - if sound fails, haptic feedback is still provided.
     */
    fun playErrorSound() {
        Log.d(TAG, "Request to play error sound with sound pack: ${currentSoundPack.name}")

        // Handle error vibration first, independently from sound state (graceful degradation)
        vibrateError()

        // Don't play sound if paused or muted, but vibration was already handled above
        if (isPaused || isMuted) {
            Log.d(TAG, "Sounds are ${if (isPaused) "paused" else "muted"}, not playing error sound")
            return
        }

        // Ensure current sound pack is loaded
        if (!loadedSoundPacks.contains(currentSoundPack)) {
            Log.w(TAG, "Sound pack ${currentSoundPack.name} not loaded, attempting to load")
            ensureSoundPackLoaded(currentSoundPack)
        }

        // Stop any currently playing sound
        stopAllSounds()

        val errorSoundId = errorSoundMap[currentSoundPack]
        if (errorSoundId == null) {
            Log.w(TAG, "Error sound not available for ${currentSoundPack.name}, using haptic feedback only")
            return
        }

        val loadStatus = loadStatusMap[errorSoundId] ?: false
        Log.d(TAG, "Playing ${currentSoundPack.name} error sound (ID=$errorSoundId, Loaded=$loadStatus)")

        if (!loadStatus) {
            Log.w(TAG, "Error sound hasn't finished loading, using haptic feedback only")
            return
        }

        val playId = playSoundWithVolume(errorSoundId, GameConstants.MAX_VOLUME)
        if (playId != 0) {
            synchronized(activeEventStreams) {
                activeEventStreams.add(playId)
            }
        }
    }

    /**
     * Release resources when no longer needed
     */
    fun release() {
        Log.d(TAG, "Releasing SoundPool resources")
        pendingLoadDeferreds.values.forEach { it.complete(false) }
        pendingLoadDeferreds.clear()
        stopAllSounds()
        abandonAudioFocus()
        context.applicationContext.unregisterComponentCallbacks(this)
        soundPool.release()
    }

    // --- Volume Control Methods ---

    /**
     * Set the master volume for all sounds
     * @param volume Volume level from 0.0 (silent) to 1.0 (full volume)
     */
    fun setMasterVolume(volume: Float) {
        masterVolume = volume.coerceIn(GameConstants.MIN_VOLUME, GameConstants.MAX_VOLUME)
        Log.d(TAG, "Master volume set to: $masterVolume")
    }

    /**
     * Get the current master volume
     * @return Volume level from 0.0 to 1.0
     */
    fun getMasterVolume(): Float {
        return masterVolume
    }

    // --- ComponentCallbacks2 Implementation (Memory-aware loading) ---

    /**
     * Called when the system needs to reclaim memory.
     * Releases unused sound packs to free memory.
     */
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        Log.d(TAG, "onTrimMemory called with level: $level")

        when (level) {
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                Log.d(TAG, "Memory running moderate - no action needed")
            }
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                Log.d(TAG, "Memory running low - releasing unused sound packs")
                releaseUnusedSoundPacks()
            }
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND,
            ComponentCallbacks2.TRIM_MEMORY_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                Log.d(TAG, "Critical memory situation - releasing all unused sound packs")
                releaseUnusedSoundPacks()
            }
            else -> {
                Log.d(TAG, "Unknown trim memory level: $level")
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        // No action needed for configuration changes
        Log.d(TAG, "Configuration changed")
    }

    @Deprecated("Deprecated in ComponentCallbacks2", ReplaceWith("onTrimMemory(level)"))
    override fun onLowMemory() {
        Log.d(TAG, "onLowMemory called - releasing unused sound packs")
        releaseUnusedSoundPacks()
    }

    /**
     * Release sound packs that are not currently in use to free memory.
     * Always keeps the current sound pack loaded.
     */
    private fun releaseUnusedSoundPacks() {
        val packsToRelease = loadedSoundPacks.filter { it != currentSoundPack }

        if (packsToRelease.isEmpty()) {
            Log.d(TAG, "No unused sound packs to release")
            return
        }

        Log.d(TAG, "Releasing ${packsToRelease.size} unused sound packs: ${packsToRelease.joinToString { it.name }}")

        for (soundPack in packsToRelease) {
            if (soundPack == SoundPack.CUSTOM) {
                unloadCustomSoundPack()
                Log.d(TAG, "Released sound pack: ${soundPack.name}")
                continue
            }
            // Remove from tracking
            loadedSoundPacks.remove(soundPack)

            // Unload the sounds
            soundPackMap[soundPack]?.values?.forEach { soundId ->
                soundPool.unload(soundId)
                loadStatusMap.remove(soundId)
            }
            soundPackMap.remove(soundPack)

            errorSoundMap[soundPack]?.let { errorSoundId ->
                soundPool.unload(errorSoundId)
                loadStatusMap.remove(errorSoundId)
            }
            errorSoundMap.remove(soundPack)

            Log.d(TAG, "Released sound pack: ${soundPack.name}")
        }
    }

    /**
     * Get the number of currently loaded sound packs
     * Useful for debugging and testing memory management
     */
    fun getLoadedSoundPackCount(): Int {
        return loadedSoundPacks.size
    }

    /**
     * Get list of currently loaded sound packs
     * Useful for debugging and testing memory management
     */
    fun getLoadedSoundPacks(): Set<SoundPack> {
        return loadedSoundPacks.toSet()
    }
}