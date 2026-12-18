package com.example.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Snapshot of live decoded audio telemetry produced directly from ExoPlayer's PCM stream.
 * All values are normalized into [0f, 1f] (waveform samples in [-1f, 1f]).
 */
data class AudioSpectrumFrame(
    val bands: FloatArray = FloatArray(BAND_COUNT),
    val waveform: FloatArray = FloatArray(WAVEFORM_SIZE),
    val bass: Float = 0f,
    val mid: Float = 0f,
    val treble: Float = 0f,
    val energy: Float = 0f,
    val beatPulse: Float = 0f,
    val timestampMs: Long = 0L
) {
    companion object {
        const val BAND_COUNT = 32
        const val WAVEFORM_SIZE = 128
        val SILENT = AudioSpectrumFrame()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudioSpectrumFrame) return false
        return timestampMs == other.timestampMs &&
            energy == other.energy &&
            bass == other.bass &&
            beatPulse == other.beatPulse &&
            bands.contentEquals(other.bands)
    }

    override fun hashCode(): Int {
        var result = bands.contentHashCode()
        result = 31 * result + timestampMs.hashCode()
        result = 31 * result + energy.hashCode()
        return result
    }
}

/**
 * In-process bridge sharing live PCM-derived FFT & waveform frames between
 * CadencePlaybackService's ExoPlayer AudioSink and the Compose visualizer UI
 * with zero runtime permissions and minimal latency.
 */
object AudioVisualizerBridge {
    private val _frames = MutableStateFlow(AudioSpectrumFrame.SILENT)
    val frames: StateFlow<AudioSpectrumFrame> = _frames.asStateFlow()

    internal fun publish(frame: AudioSpectrumFrame) {
        _frames.value = frame
    }

    fun clear() {
        _frames.value = AudioSpectrumFrame.SILENT
    }
}

/**
 * Pure-Kotlin Radix-2 Cooley-Tukey FFT & logarithmic 32-band spectrum analyzer.
 */
internal object AudioFftAnalyzer {
    const val FFT_SIZE = 512

    private val hannWindow = FloatArray(FFT_SIZE) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (FFT_SIZE - 1)))).toFloat()
    }

    /**
     * Computes 32 perceptually spaced logarithmic frequency bands (0f..1f) from a 512-sample mono PCM frame.
     */
    fun computeSpectrumBands(
        samples: FloatArray,
        sampleRateHz: Int,
        outBands: FloatArray
    ) {
        val real = FloatArray(FFT_SIZE)
        val imag = FloatArray(FFT_SIZE)
        val count = minOf(samples.size, FFT_SIZE)
        for (i in 0 until count) {
            real[i] = samples[i] * hannWindow[i]
        }

        fftInPlace(real, imag)

        val half = FFT_SIZE / 2
        val nyquist = (sampleRateHz.coerceAtLeast(8_000) / 2.0)
        val minFreq = 45.0
        val maxFreq = minOf(15_500.0, nyquist * 0.94)
        val bandCount = outBands.size

        for (b in 0 until bandCount) {
            val fLow = minFreq * (maxFreq / minFreq).pow(b.toDouble() / bandCount)
            val fHigh = minFreq * (maxFreq / minFreq).pow((b + 1).toDouble() / bandCount)
            val binLow = ((fLow / nyquist) * half).toInt().coerceIn(1, half - 1)
            val binHigh = ((fHigh / nyquist) * half).toInt().coerceIn(binLow, half - 1)

            var peakMag = 0f
            var sumSq = 0f
            val span = (binHigh - binLow + 1).coerceAtLeast(1)
            for (k in binLow..binHigh) {
                val re = real[k]
                val im = imag[k]
                val mag = sqrt(re * re + im * im) / (FFT_SIZE * 0.25f)
                if (mag > peakMag) peakMag = mag
                sumSq += mag * mag
            }
            val rmsMag = sqrt(sumSq / span)
            val combined = peakMag * 0.65f + rmsMag * 0.35f

            // Gentle spectral tilt so treble/hi-hats stay expressive alongside bass kicks
            val tilt = 1f + (b.toFloat() / bandCount) * 1.35f
            val db = (20.0 * log10((combined * tilt).toDouble().coerceAtLeast(1e-5))).toFloat()
            // Map [-48 dB .. -2 dB] -> [0f .. 1f]
            val normalized = ((db + 48f) / 46f).coerceIn(0f, 1f)
            outBands[b] = normalized.pow(1.18f)
        }
    }

    /**
     * Standard iterative radix-2 Cooley-Tukey FFT in-place.
     */
    fun fftInPlace(real: FloatArray, imag: FloatArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }

        var len = 2
        while (len <= n) {
            val halfLen = len shr 1
            val angleStep = -2.0 * PI / len
            val wStepRe = cos(angleStep).toFloat()
            val wStepIm = sin(angleStep).toFloat()

            var start = 0
            while (start < n) {
                var wRe = 1f
                var wIm = 0f
                for (k in 0 until halfLen) {
                    val even = start + k
                    val odd = even + halfLen
                    val oddRe = real[odd] * wRe - imag[odd] * wIm
                    val oddIm = real[odd] * wIm + imag[odd] * wRe

                    real[odd] = real[even] - oddRe
                    imag[odd] = imag[even] - oddIm
                    real[even] += oddRe
                    imag[even] += oddIm

                    val nextWRe = wRe * wStepRe - wIm * wStepIm
                    wIm = wRe * wStepIm + wIm * wStepRe
                    wRe = nextWRe
                }
                start += len
            }
            len = len shl 1
        }
    }
}

/**
 * Pass-through Media3 BaseAudioProcessor that taps live decoded PCM samples from ExoPlayer's
 * AudioSink without modifying audio output and publishes FFT + waveform frames to [AudioVisualizerBridge].
 */
@OptIn(UnstableApi::class)
class AudioSpectrumProcessor : BaseAudioProcessor() {

    private var sampleRateHz = 44_100
    private var channelCount = 2
    private var encoding = C.ENCODING_PCM_16BIT

    private val ringBuffer = FloatArray(AudioFftAnalyzer.FFT_SIZE)
    private var ringWritePos = 0
    private var samplesSinceAnalysis = 0
    private var lastPublishMs = 0L

    private var rollingBassAvg = 0.08f
    private var beatDecay = 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_24BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_32BIT
        if (!supported) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRateHz = inputAudioFormat.sampleRate.coerceAtLeast(8_000)
        channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
        encoding = inputAudioFormat.encoding
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val startPos = inputBuffer.position()
        extractMonoSamples(inputBuffer, startPos, remaining)

        // Pass audio through bit-identically
        val output = replaceOutputBuffer(remaining)
        inputBuffer.position(startPos)
        output.put(inputBuffer)
        output.flip()
    }

    private fun extractMonoSamples(buffer: ByteBuffer, startPos: Int, byteCount: Int) {
        val bytesPerSample = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
            else -> return
        }
        val frameSize = bytesPerSample * channelCount
        if (frameSize <= 0) return
        val frameCount = byteCount / frameSize
        val invChannels = 1f / channelCount.toFloat()

        var offset = startPos
        for (f in 0 until frameCount) {
            var sum = 0f
            for (ch in 0 until channelCount) {
                val sample = when (encoding) {
                    C.ENCODING_PCM_16BIT -> {
                        val lo = buffer.get(offset).toInt() and 0xFF
                        val hi = buffer.get(offset + 1).toInt()
                        ((hi shl 8) or lo) / 32768f
                    }
                    C.ENCODING_PCM_FLOAT -> {
                        buffer.getFloat(offset).coerceIn(-1f, 1f)
                    }
                    C.ENCODING_PCM_24BIT -> {
                        val b0 = buffer.get(offset).toInt() and 0xFF
                        val b1 = buffer.get(offset + 1).toInt() and 0xFF
                        val b2 = buffer.get(offset + 2).toInt()
                        val raw = (b2 shl 16) or (b1 shl 8) or b0
                        raw / 8388608f
                    }
                    C.ENCODING_PCM_32BIT -> {
                        val b0 = buffer.get(offset).toInt() and 0xFF
                        val b1 = buffer.get(offset + 1).toInt() and 0xFF
                        val b2 = buffer.get(offset + 2).toInt() and 0xFF
                        val b3 = buffer.get(offset + 3).toInt()
                        val raw = (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
                        raw / 2147483648f
                    }
                    else -> 0f
                }
                sum += sample
                offset += bytesPerSample
            }
            ringBuffer[ringWritePos] = (sum * invChannels).coerceIn(-1f, 1f)
            ringWritePos = (ringWritePos + 1) % AudioFftAnalyzer.FFT_SIZE
            samplesSinceAnalysis++
        }

        if (samplesSinceAnalysis >= 256) {
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastPublishMs >= 16L) {
                samplesSinceAnalysis = 0
                lastPublishMs = nowMs
                analyzeAndPublish(nowMs)
            }
        }
    }

    private fun analyzeAndPublish(nowMs: Long) {
        val ordered = FloatArray(AudioFftAnalyzer.FFT_SIZE)
        val firstPart = AudioFftAnalyzer.FFT_SIZE - ringWritePos
        System.arraycopy(ringBuffer, ringWritePos, ordered, 0, firstPart)
        if (ringWritePos > 0) {
            System.arraycopy(ringBuffer, 0, ordered, firstPart, ringWritePos)
        }

        // Capture live 128-point waveform from the most recent samples
        val waveform = FloatArray(AudioSpectrumFrame.WAVEFORM_SIZE)
        val waveStep = AudioFftAnalyzer.FFT_SIZE / AudioSpectrumFrame.WAVEFORM_SIZE
        var energySumSq = 0f
        for (i in waveform.indices) {
            val v = ordered[i * waveStep]
            waveform[i] = v
            energySumSq += v * v
        }
        val rms = sqrt(energySumSq / waveform.size)
        val normalizedEnergy = (ln(1.0 + rms * 14.0) / ln(15.0)).toFloat().coerceIn(0f, 1f)

        val bands = FloatArray(AudioSpectrumFrame.BAND_COUNT)
        AudioFftAnalyzer.computeSpectrumBands(ordered, sampleRateHz, bands)

        var bassSum = 0f
        for (i in 0 until 6) bassSum += bands[i]
        val bass = (bassSum / 6f).coerceIn(0f, 1f)

        var midSum = 0f
        for (i in 6 until 19) midSum += bands[i]
        val mid = (midSum / 13f).coerceIn(0f, 1f)

        var trebleSum = 0f
        for (i in 19 until AudioSpectrumFrame.BAND_COUNT) trebleSum += bands[i]
        val treble = (trebleSum / (AudioSpectrumFrame.BAND_COUNT - 19)).coerceIn(0f, 1f)

        // Adaptive beat/onset detector: triggers cleanly on bass transients
        val onset = (bass - rollingBassAvg * 1.22f)
        rollingBassAvg = rollingBassAvg * 0.90f + bass * 0.10f
        beatDecay = if (onset > 0.08f && bass > 0.25f) {
            maxOf(beatDecay, (onset * 3.8f).coerceIn(0.35f, 1f))
        } else {
            (beatDecay * 0.82f).coerceAtLeast(0f)
        }

        AudioVisualizerBridge.publish(
            AudioSpectrumFrame(
                bands = bands,
                waveform = waveform,
                bass = bass,
                mid = mid,
                treble = treble,
                energy = normalizedEnergy,
                beatPulse = beatDecay,
                timestampMs = nowMs
            )
        )
    }

    override fun onFlush() {
        ringBuffer.fill(0f)
        ringWritePos = 0
        samplesSinceAnalysis = 0
        beatDecay = 0f
        AudioVisualizerBridge.clear()
    }

    override fun onReset() {
        onFlush()
    }
}
