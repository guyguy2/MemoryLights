package com.happypuppy.memorylights.data.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.core.content.ContextCompat
import com.happypuppy.memorylights.domain.GameConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Failure categories surfaced when microphone capture cannot complete.
 */
enum class RecordingErrorReason {
    PERMISSION_DENIED,
    HARDWARE_UNAVAILABLE,
    INIT_FAILED,
    READ_FAILED,
    AUDIO_FOCUS_DENIED
}

/**
 * Result of a single microphone capture attempt.
 */
sealed interface RecordingResult {
    data class Captured(val samples: ShortArray, val sampleRate: Int) : RecordingResult {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Captured) return false
            return samples.contentEquals(other.samples) && sampleRate == other.sampleRate
        }

        override fun hashCode(): Int = 31 * samples.contentHashCode() + sampleRate
    }

    data object Cancelled : RecordingResult

    data class Error(val reason: RecordingErrorReason) : RecordingResult
}

/**
 * Abstraction over microphone PCM capture so ViewModels and UI tests can inject fakes.
 */
interface AudioClipRecorder {
    suspend fun record(
        maxDurationMs: Long = GameConstants.CUSTOM_RECORDING_WINDOW_MS,
        sampleRate: Int = GameConstants.CUSTOM_AUDIO_SAMPLE_RATE,
        onProgress: (level: Float, elapsedMs: Long) -> Unit = { _, _ -> }
    ): RecordingResult

    fun stopRecording()

    fun cancelRecording()
}

/**
 * Android [AudioRecord] implementation capturing 44.1 kHz mono 16-bit PCM.
 *
 * Requests transient audio focus, respects runtime permission and hardware feature checks,
 * stops automatically at [maxDurationMs], and always releases [AudioRecord] immediately
 * when finished, stopped, cancelled, or paused.
 */
class AndroidAudioClipRecorder(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : AudioClipRecorder {

    companion object {
        private const val TAG = "AndroidAudioClipRecorder"
        private const val READ_CHUNK_SAMPLES = 1024
    }

    private val stopRequested = AtomicBoolean(false)
    private val cancelRequested = AtomicBoolean(false)
    private val recordLock = Any()
    private var activeRecord: AudioRecord? = null

    @SuppressLint("MissingPermission")
    override suspend fun record(
        maxDurationMs: Long,
        sampleRate: Int,
        onProgress: (level: Float, elapsedMs: Long) -> Unit
    ): RecordingResult = withContext(ioDispatcher) {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)) {
            return@withContext RecordingResult.Error(RecordingErrorReason.HARDWARE_UNAVAILABLE)
        }
        val permissionGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!permissionGranted) {
            return@withContext RecordingResult.Error(RecordingErrorReason.PERMISSION_DENIED)
        }

        stopRequested.set(false)
        cancelRequested.set(false)

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val focusAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(focusAttributes)
            .setOnAudioFocusChangeListener { focusChange ->
                if (focusChange == AudioManager.AUDIOFOCUS_LOSS ||
                    focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                ) {
                    cancelRecording()
                }
            }
            .build()

        val focusResult = audioManager.requestAudioFocus(focusRequest)
        if (focusResult != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            Log.w(TAG, "Audio focus request denied for recording: $focusResult")
            return@withContext RecordingResult.Error(RecordingErrorReason.AUDIO_FOCUS_DENIED)
        }

        var audioRecord: AudioRecord? = null
        try {
            val minBufferBytes = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBufferBytes <= 0) {
                Log.e(TAG, "Invalid AudioRecord minBufferSize: $minBufferBytes")
                return@withContext RecordingResult.Error(RecordingErrorReason.INIT_FAILED)
            }

            val bufferBytes = maxOf(minBufferBytes * 2, READ_CHUNK_SAMPLES * 4)
            audioRecord = try {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
            } catch (e: SecurityException) {
                Log.e(TAG, "SecurityException creating AudioRecord", e)
                return@withContext RecordingResult.Error(RecordingErrorReason.PERMISSION_DENIED)
            } catch (e: IllegalArgumentException) {
                Log.e(TAG, "IllegalArgumentException creating AudioRecord", e)
                return@withContext RecordingResult.Error(RecordingErrorReason.INIT_FAILED)
            }

            if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord failed to initialize (state=${audioRecord.state})")
                return@withContext RecordingResult.Error(RecordingErrorReason.INIT_FAILED)
            }

            synchronized(recordLock) {
                activeRecord = audioRecord
            }

            try {
                audioRecord.startRecording()
            } catch (e: IllegalStateException) {
                Log.e(TAG, "AudioRecord.startRecording failed", e)
                return@withContext RecordingResult.Error(RecordingErrorReason.INIT_FAILED)
            }

            val maxSamples = ((maxDurationMs * sampleRate.toLong()) / 1000L).toInt().coerceAtLeast(1)
            val captured = ShortArray(maxSamples)
            val chunk = ShortArray(READ_CHUNK_SAMPLES)
            var totalSamples = 0
            val ctx = currentCoroutineContext()

            while (ctx.isActive && !stopRequested.get() && !cancelRequested.get() && totalSamples < maxSamples) {
                val toRead = minOf(chunk.size, maxSamples - totalSamples)
                val readCount = try {
                    audioRecord.read(chunk, 0, toRead)
                } catch (e: IllegalStateException) {
                    Log.w(TAG, "AudioRecord.read interrupted by state change", e)
                    break
                }

                if (readCount < 0) {
                    if (stopRequested.get() || cancelRequested.get()) {
                        break
                    }
                    Log.e(TAG, "AudioRecord.read returned error code: $readCount")
                    return@withContext RecordingResult.Error(RecordingErrorReason.READ_FAILED)
                }
                if (readCount == 0) {
                    continue
                }

                System.arraycopy(chunk, 0, captured, totalSamples, readCount)
                totalSamples += readCount

                val level = AudioPcmProcessor.computeNormalizedLevel(chunk, readCount)
                val elapsedMs = (totalSamples.toLong() * 1000L) / sampleRate.toLong()
                onProgress(level, elapsedMs)
            }

            if (cancelRequested.get() || !ctx.isActive) {
                RecordingResult.Cancelled
            } else {
                RecordingResult.Captured(
                    samples = captured.copyOf(totalSamples),
                    sampleRate = sampleRate
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error during audio capture", e)
            RecordingResult.Error(RecordingErrorReason.READ_FAILED)
        } finally {
            synchronized(recordLock) {
                activeRecord = null
                audioRecord?.let { record ->
                    try {
                        if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                            record.stop()
                        }
                    } catch (e: IllegalStateException) {
                        Log.w(TAG, "AudioRecord.stop threw IllegalStateException during cleanup", e)
                    }
                    try {
                        record.release()
                    } catch (e: Exception) {
                        Log.w(TAG, "AudioRecord.release failed during cleanup", e)
                    }
                }
            }
            audioManager.abandonAudioFocusRequest(focusRequest)
        }
    }

    override fun stopRecording() {
        stopRequested.set(true)
        synchronized(recordLock) {
            try {
                activeRecord?.stop()
            } catch (e: IllegalStateException) {
                Log.w(TAG, "AudioRecord.stop ignored in stopRecording", e)
            }
        }
    }

    override fun cancelRecording() {
        cancelRequested.set(true)
        synchronized(recordLock) {
            try {
                activeRecord?.stop()
            } catch (e: IllegalStateException) {
                Log.w(TAG, "AudioRecord.stop ignored in cancelRecording", e)
            }
        }
    }
}
