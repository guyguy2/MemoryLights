package com.happypuppy.memorylights.data.audio

import com.happypuppy.memorylights.domain.GameConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin

class AudioPcmProcessorTest {

    private val sampleRate = GameConstants.CUSTOM_AUDIO_SAMPLE_RATE

    private fun sineWave(
        durationMs: Long,
        amplitude: Double = 12_000.0,
        frequencyHz: Double = 440.0,
        dcOffset: Double = 0.0
    ): ShortArray {
        val count = ((durationMs * sampleRate) / 1000L).toInt()
        return ShortArray(count) { i ->
            val value = dcOffset + amplitude * sin(2.0 * PI * frequencyHz * i / sampleRate)
            value.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun silence(durationMs: Long, dcOffset: Short = 0): ShortArray {
        val count = ((durationMs * sampleRate) / 1000L).toInt()
        return ShortArray(count) { dcOffset }
    }

    private fun concat(vararg chunks: ShortArray): ShortArray {
        val total = chunks.sumOf { it.size }
        val result = ShortArray(total)
        var offset = 0
        for (chunk in chunks) {
            chunk.copyInto(result, offset)
            offset += chunk.size
        }
        return result
    }

    @Test
    fun `empty samples are rejected as TooQuiet`() {
        val result = AudioPcmProcessor.process(
            rawSamples = ShortArray(0),
            minDurationMs = GameConstants.CUSTOM_PAD_MIN_DURATION_MS,
            maxDurationMs = GameConstants.CUSTOM_PAD_MAX_DURATION_MS
        )
        assertEquals(AudioProcessResult.TooQuiet, result)
    }

    @Test
    fun `clip below -40 dBFS peak is rejected as TooQuiet`() {
        // -40 dBFS = 327.67; amplitude 200 is ~-44.3 dBFS
        val quiet = sineWave(durationMs = 400L, amplitude = 200.0)
        val result = AudioPcmProcessor.process(
            rawSamples = quiet,
            minDurationMs = GameConstants.CUSTOM_PAD_MIN_DURATION_MS,
            maxDurationMs = GameConstants.CUSTOM_PAD_MAX_DURATION_MS
        )
        assertEquals(AudioProcessResult.TooQuiet, result)
    }

    @Test
    fun `clip with heavy DC offset only and no AC signal is rejected as TooQuiet`() {
        val dcOnly = silence(durationMs = 400L, dcOffset = 5_000)
        val result = AudioPcmProcessor.process(
            rawSamples = dcOnly,
            minDurationMs = GameConstants.CUSTOM_PAD_MIN_DURATION_MS,
            maxDurationMs = GameConstants.CUSTOM_PAD_MAX_DURATION_MS
        )
        assertEquals(AudioProcessResult.TooQuiet, result)
    }

    @Test
    fun `pad clip shorter than 150ms after silence trim is rejected as TooShort`() {
        // 500 ms leading silence + 120 ms tone + 500 ms trailing silence -> ~125 ms after trim (< 150 ms)
        val raw = concat(silence(500L), sineWave(120L), silence(500L))
        val result = AudioPcmProcessor.process(
            rawSamples = raw,
            minDurationMs = GameConstants.CUSTOM_PAD_MIN_DURATION_MS,
            maxDurationMs = GameConstants.CUSTOM_PAD_MAX_DURATION_MS
        )
        assertTrue("Expected TooShort, got $result", result is AudioProcessResult.TooShort)
        val tooShort = result as AudioProcessResult.TooShort
        assertEquals(GameConstants.CUSTOM_PAD_MIN_DURATION_MS, tooShort.minDurationMs)
        assertTrue(tooShort.durationMs < GameConstants.CUSTOM_PAD_MIN_DURATION_MS)
    }

    @Test
    fun `pad clip at 150ms minimum boundary succeeds`() {
        val raw = sineWave(durationMs = 150L)
        val result = AudioPcmProcessor.process(
            rawSamples = raw,
            minDurationMs = GameConstants.CUSTOM_PAD_MIN_DURATION_MS,
            maxDurationMs = GameConstants.CUSTOM_PAD_MAX_DURATION_MS
        )
        assertTrue("Expected Success at 150ms boundary, got $result", result is AudioProcessResult.Success)
        val success = result as AudioProcessResult.Success
        assertEquals(150L, success.durationMs)
        assertFalse(success.wasTruncated)
    }

    @Test
    fun `pad clip over 600ms after trim is truncated to 600ms with 20ms fade-out`() {
        val raw = concat(silence(300L), sineWave(1_200L, amplitude = 15_000.0), silence(200L))
        val result = AudioPcmProcessor.process(
            rawSamples = raw,
            minDurationMs = GameConstants.CUSTOM_PAD_MIN_DURATION_MS,
            maxDurationMs = GameConstants.CUSTOM_PAD_MAX_DURATION_MS
        )
        assertTrue("Expected Success, got $result", result is AudioProcessResult.Success)
        val success = result as AudioProcessResult.Success
        assertEquals(GameConstants.CUSTOM_PAD_MAX_DURATION_MS, success.durationMs)
        assertTrue("Clip longer than 600ms must be marked truncated", success.wasTruncated)

        // Endpoints must fade cleanly to near zero so the cut does not click
        assertTrue("First sample should be near 0", abs(success.pcmSamples.first().toInt()) < 50)
        assertTrue("Last sample should be near 0", abs(success.pcmSamples.last().toInt()) < 50)

        // Tail 20ms envelope should taper down compared to mid-clip amplitude
        val fadeOutSamples = ((sampleRate * GameConstants.CUSTOM_TRIM_FADE_OUT_MS) / 1000L).toInt()
        val tailQuarterPeak = success.pcmSamples
            .slice((success.pcmSamples.size - fadeOutSamples / 4) until success.pcmSamples.size)
            .maxOf { abs(it.toInt()) }
        val midPeak = success.pcmSamples
            .slice((success.pcmSamples.size / 3)..(success.pcmSamples.size / 2))
            .maxOf { abs(it.toInt()) }
        assertTrue("20ms fade-out tail ($tailQuarterPeak) must be much quieter than mid ($midPeak)", tailQuarterPeak < midPeak / 4)
    }

    @Test
    fun `error clip duration rules enforce 300ms min and 1500ms max`() {
        val tooShortError = concat(silence(200L), sineWave(250L), silence(200L))
        val shortResult = AudioPcmProcessor.process(
            rawSamples = tooShortError,
            minDurationMs = GameConstants.CUSTOM_ERROR_MIN_DURATION_MS,
            maxDurationMs = GameConstants.CUSTOM_ERROR_MAX_DURATION_MS
        )
        assertTrue("Expected TooShort for 250ms error clip", shortResult is AudioProcessResult.TooShort)

        val validError = concat(silence(100L), sineWave(900L), silence(100L))
        val validResult = AudioPcmProcessor.process(
            rawSamples = validError,
            minDurationMs = GameConstants.CUSTOM_ERROR_MIN_DURATION_MS,
            maxDurationMs = GameConstants.CUSTOM_ERROR_MAX_DURATION_MS
        )
        assertTrue("Expected Success for 900ms error clip", validResult is AudioProcessResult.Success)
        assertFalse((validResult as AudioProcessResult.Success).wasTruncated)

        val longError = sineWave(2_400L)
        val longResult = AudioPcmProcessor.process(
            rawSamples = longError,
            minDurationMs = GameConstants.CUSTOM_ERROR_MIN_DURATION_MS,
            maxDurationMs = GameConstants.CUSTOM_ERROR_MAX_DURATION_MS
        )
        assertTrue("Expected Success for truncated error clip", longResult is AudioProcessResult.Success)
        val truncated = longResult as AudioProcessResult.Success
        assertEquals(GameConstants.CUSTOM_ERROR_MAX_DURATION_MS, truncated.durationMs)
        assertTrue(truncated.wasTruncated)
    }

    @Test
    fun `output removes DC offset, normalizes peak to -1 dBFS, and encodes canonical 44_1kHz mono PCM WAV`() {
        // Low-amplitude signal with +2500 DC offset and leading/trailing silence
        val raw = concat(
            silence(400L, dcOffset = 2500),
            sineWave(durationMs = 350L, amplitude = 2_000.0, dcOffset = 2500.0),
            silence(400L, dcOffset = 2500)
        )
        val result = AudioPcmProcessor.process(
            rawSamples = raw,
            minDurationMs = GameConstants.CUSTOM_PAD_MIN_DURATION_MS,
            maxDurationMs = GameConstants.CUSTOM_PAD_MAX_DURATION_MS
        )
        assertTrue("Expected Success, got $result", result is AudioProcessResult.Success)
        val success = result as AudioProcessResult.Success

        // Trimmed duration should be ~355ms (350ms tone + 5ms pre-roll)
        assertTrue("Expected trimmed duration in 350..360ms, got ${success.durationMs}", success.durationMs in 350L..360L)

        // Peak normalized to -1.0 dBFS (within [-1.1, -0.95] dBFS)
        val peak = success.pcmSamples.maxOf { abs(it.toInt()) }
        assertTrue("Peak must not clip", peak < 32767)
        val dbfs = 20.0 * log10(peak / 32767.0)
        assertTrue("Expected peak near -1.0 dBFS, got $dbfs", dbfs in -1.1..-0.95)

        // DC offset eliminated (< 0.01 full scale)
        val meanNormalized = abs(success.pcmSamples.sumOf { it.toLong() }.toDouble() / success.pcmSamples.size) / 32767.0
        assertTrue("DC offset $meanNormalized should be < 0.01", meanNormalized < 0.01)

        // Verify RIFF/WAVE header matches built-in packs
        val wav = success.wavBytes
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        val buf = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(1, buf.getShort(20).toInt()) // PCM format
        assertEquals(1, buf.getShort(22).toInt()) // Mono
        assertEquals(44_100, buf.getInt(24)) // Sample rate
        assertEquals(16, buf.getShort(34).toInt()) // 16-bit
        assertEquals(success.pcmSamples.size * 2, buf.getInt(40)) // Data chunk size
        assertEquals(44 + success.pcmSamples.size * 2, wav.size)

        // Round-trip duration parsing from WAV bytes
        assertEquals(success.durationMs, AudioPcmProcessor.readWavDurationMs(wav))
    }

    @Test
    fun `readWavDurationMs returns null on malformed bytes`() {
        assertNull(AudioPcmProcessor.readWavDurationMs(ByteArray(10)))
        assertNull(AudioPcmProcessor.readWavDurationMs("NOT_A_WAV_FILE_PADDING_12345678901234567890".toByteArray()))
    }

    @Test
    fun `computeNormalizedLevel scales silence to 0 and loud tone near 1`() {
        assertEquals(0f, AudioPcmProcessor.computeNormalizedLevel(ShortArray(256)), 0.001f)
        val loud = sineWave(durationMs = 50L, amplitude = 28_000.0)
        val level = AudioPcmProcessor.computeNormalizedLevel(loud)
        assertTrue("Expected high meter level for loud signal, got $level", level > 0.8f)
    }
}
