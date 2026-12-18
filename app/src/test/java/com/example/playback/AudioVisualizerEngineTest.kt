package com.example.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class AudioVisualizerEngineTest {

    @Test
    fun fftDetectsBassVsTrebleAccurately() {
        val sampleRate = 44_100
        val n = AudioFftAnalyzer.FFT_SIZE

        // 1. Silence produces zeroed bands
        val silentBands = FloatArray(AudioSpectrumFrame.BAND_COUNT)
        AudioFftAnalyzer.computeSpectrumBands(FloatArray(n), sampleRate, silentBands)
        assertTrue("Silence should keep all bands near zero", silentBands.all { it < 0.01f })

        // 2. 100 Hz bass sine wave excites low bands far more than treble bands
        val bassSamples = FloatArray(n) { i ->
            sin(2.0 * PI * 100.0 * i / sampleRate).toFloat()
        }
        val bassBands = FloatArray(AudioSpectrumFrame.BAND_COUNT)
        AudioFftAnalyzer.computeSpectrumBands(bassSamples, sampleRate, bassBands)
        val bassPeak = bassBands.slice(0..5).max()
        val lowEnergy = bassBands.slice(0..5).average()
        val highEnergy = bassBands.slice(20..31).average()
        assertTrue("100 Hz sine should strongly excite bass bands (peak=$bassPeak, low=$lowEnergy, high=$highEnergy)", bassPeak > 0.70f && lowEnergy > highEnergy * 4.0)

        // 3. 6000 Hz treble sine wave excites high bands far more than bass bands
        val trebleSamples = FloatArray(n) { i ->
            sin(2.0 * PI * 6000.0 * i / sampleRate).toFloat()
        }
        val trebleBands = FloatArray(AudioSpectrumFrame.BAND_COUNT)
        AudioFftAnalyzer.computeSpectrumBands(trebleSamples, sampleRate, trebleBands)
        val treblePeak = trebleBands.slice(20..31).max()
        val trebleLow = trebleBands.slice(0..5).average()
        val trebleHigh = trebleBands.slice(20..31).average()
        assertTrue("6000 Hz sine should strongly excite treble bands (peak=$treblePeak, high=$trebleHigh, low=$trebleLow)", treblePeak > 0.70f && trebleHigh > trebleLow * 4.0)
    }

    @OptIn(UnstableApi::class)
    @Test
    fun spectrumProcessorPassesAudioThroughAndPublishesLiveFrame() {
        AudioVisualizerBridge.clear()
        val processor = AudioSpectrumProcessor()
        val format = AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT)
        val outFormat = processor.configure(format)
        assertEquals(format, outFormat)
        processor.flush()

        // Generate 512 stereo 16-bit PCM frames of a 220 Hz tone
        val frameCount = 512
        val inputBytes = ByteBuffer.allocateDirect(frameCount * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frameCount) {
            val sample = (sin(2.0 * PI * 220.0 * i / 44_100.0) * 24000.0).toInt().toShort()
            inputBytes.putShort(sample)
            inputBytes.putShort(sample)
        }
        inputBytes.flip()
        val expectedCopy = ByteArray(inputBytes.remaining())
        inputBytes.duplicate().get(expectedCopy)

        processor.queueInput(inputBytes)
        val output = processor.output
        assertEquals(expectedCopy.size, output.remaining())
        val actualBytes = ByteArray(output.remaining())
        output.get(actualBytes)
        assertTrue("PCM output must be bit-identical to input", expectedCopy.contentEquals(actualBytes))

        val frame = AudioVisualizerBridge.frames.value
        assertTrue("Processor should publish non-zero energy for 220 Hz tone", frame.energy > 0.1f)
        assertTrue("Processor should publish non-zero bass/mid spectrum", frame.bands.any { it > 0.3f })
    }
}
