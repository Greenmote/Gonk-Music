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
import java.util.concurrent.atomic.AtomicInteger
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
 * with zero runtime permissions and minimal power draw.
 *
 * Consumers MUST register/unregister so PCM tapping & FFT computation are completely skipped
 * whenever no visualizer is actively visible and playing, and hardware DSP audio offload can
 * engage automatically when visualizer mode is not in use.
 */
object AudioVisualizerBridge {
    private val _frames = MutableStateFlow(AudioSpectrumFrame.SILENT)
    val frames: StateFlow<AudioSpectrumFrame> = _frames.asStateFlow()

    private val consumerCount = AtomicInteger(0)

    @Volatile
    var isVisualizerModeEnabled: Boolean = false
        private set

    @Volatile
    var onOffloadPreferenceChanged: ((preferOffload: Boolean) -> Unit)? = null

    /** True only while a visualizer surface is visibly mounted and playing in the foreground. */
    val hasActiveConsumers: Boolean
        get() = consumerCount.get() > 0

    /** True when hardware audio offload should be preferred (outside WMP visualizer mode). */
    val shouldPreferAudioOffload: Boolean
        get() = !isVisualizerModeEnabled && consumerCount.get() == 0

    fun setVisualizerModeEnabled(enabled: Boolean) {
        if (isVisualizerModeEnabled == enabled) return
        isVisualizerModeEnabled = enabled
        onOffloadPreferenceChanged?.invoke(shouldPreferAudioOffload)
    }

    fun registerConsumer() {
        val next = consumerCount.incrementAndGet()
        if (next == 1) {
            onOffloadPreferenceChanged?.invoke(false)
        }
    }

    fun unregisterConsumer() {
        val next = consumerCount.updateAndGet { cur -> (cur - 1).coerceAtLeast(0) }
        if (next == 0) {
            clear()
            onOffloadPreferenceChanged?.invoke(shouldPreferAudioOffload)
        }
    }

    internal fun publish(frame: AudioSpectrumFrame) {
        _frames.value = frame
    }

    fun clear() {
        _frames.value = AudioSpectrumFrame.SILENT
    }
}

/**
 * Pure-Kotlin Radix-2 Cooley-Tukey FFT & logarithmic 32-band spectrum analyzer with
 * precomputed twiddle factors and cached frequency-bin lookup tables for minimal CPU & GC overhead.
 */
internal object AudioFftAnalyzer {
    const val FFT_SIZE = 512
    private const val HALF_FFT = FFT_SIZE / 2

    private val hannWindow = FloatArray(FFT_SIZE) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (FFT_SIZE - 1)))).toFloat()
    }

    // Precomputed bit-reversal table and stage twiddle steps eliminate trig calls during FFT
    private val bitReverse = IntArray(FFT_SIZE).apply {
        var j = 0
        for (i in 1 until FFT_SIZE) {
            var bit = FFT_SIZE shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            this[i] = j
        }
    }

    private val stageStepRe: FloatArray
    private val stageStepIm: FloatArray

    init {
        val stages = 9 // log2(512) = 9
        stageStepRe = FloatArray(stages)
        stageStepIm = FloatArray(stages)
        var len = 2
        for (s in 0 until stages) {
            val angleStep = -2.0 * PI / len
            stageStepRe[s] = cos(angleStep).toFloat()
            stageStepIm[s] = sin(angleStep).toFloat()
            len = len shl 1
        }
    }

    private val bandTilts = FloatArray(AudioSpectrumFrame.BAND_COUNT) { b ->
        1f + (b.toFloat() / AudioSpectrumFrame.BAND_COUNT) * 1.35f
    }

    @Volatile
    private var cachedSampleRateHz: Int = -1
    private var cachedBinLow = IntArray(AudioSpectrumFrame.BAND_COUNT)
    private var cachedBinHigh = IntArray(AudioSpectrumFrame.BAND_COUNT)

    private fun ensureBandBins(sampleRateHz: Int, bandCount: Int) {
        val safeRate = sampleRateHz.coerceAtLeast(8_000)
        if (cachedSampleRateHz == safeRate && cachedBinLow.size == bandCount) return
        val low = IntArray(bandCount)
        val high = IntArray(bandCount)
        val nyquist = safeRate / 2.0
        val minFreq = 45.0
        val maxFreq = minOf(15_500.0, nyquist * 0.94)
        for (b in 0 until bandCount) {
            val fLow = minFreq * (maxFreq / minFreq).pow(b.toDouble() / bandCount)
            val fHigh = minFreq * (maxFreq / minFreq).pow((b + 1).toDouble() / bandCount)
            val binLow = ((fLow / nyquist) * HALF_FFT).toInt().coerceIn(1, HALF_FFT - 1)
            val binHigh = ((fHigh / nyquist) * HALF_FFT).toInt().coerceIn(binLow, HALF_FFT - 1)
            low[b] = binLow
            high[b] = binHigh
        }
        cachedBinLow = low
        cachedBinHigh = high
        cachedSampleRateHz = safeRate
    }

    /**
     * Computes 32 perceptually spaced logarithmic frequency bands (0f..1f) from a 512-sample mono PCM frame,
     * reusing caller-supplied scratch arrays to avoid per-frame allocations.
     */
    fun computeSpectrumBands(
        samples: FloatArray,
        sampleRateHz: Int,
        outBands: FloatArray,
        realScratch: FloatArray = FloatArray(FFT_SIZE),
        imagScratch: FloatArray = FloatArray(FFT_SIZE)
    ) {
        val count = minOf(samples.size, FFT_SIZE)
        for (i in 0 until count) {
            realScratch[i] = samples[i] * hannWindow[i]
            imagScratch[i] = 0f
        }
        for (i in count until FFT_SIZE) {
            realScratch[i] = 0f
            imagScratch[i] = 0f
        }

        fftInPlace(realScratch, imagScratch)

        val bandCount = outBands.size
        ensureBandBins(sampleRateHz, bandCount)
        val binLows = cachedBinLow
        val binHighs = cachedBinHigh
        val invScale = 1f / (FFT_SIZE * 0.25f)

        for (b in 0 until bandCount) {
            val binLow = binLows[b]
            val binHigh = binHighs[b]

            var peakMag = 0f
            var sumSq = 0f
            val span = (binHigh - binLow + 1).coerceAtLeast(1)
            for (k in binLow..binHigh) {
                val re = realScratch[k]
                val im = imagScratch[k]
                val mag = sqrt(re * re + im * im) * invScale
                if (mag > peakMag) peakMag = mag
                sumSq += mag * mag
            }
            val rmsMag = sqrt(sumSq / span)
            val combined = peakMag * 0.65f + rmsMag * 0.35f

            val tilt = if (b < bandTilts.size) bandTilts[b] else (1f + (b.toFloat() / bandCount) * 1.35f)
            val db = (20.0 * log10((combined * tilt).toDouble().coerceAtLeast(1e-5))).toFloat()
            val normalized = ((db + 48f) / 46f).coerceIn(0f, 1f)
            outBands[b] = normalized.pow(1.18f)
        }
    }

    /**
     * Standard iterative radix-2 Cooley-Tukey FFT in-place using precomputed tables.
     */
    fun fftInPlace(real: FloatArray, imag: FloatArray) {
        val n = real.size
        if (n == FFT_SIZE) {
            for (i in 1 until n) {
                val j = bitReverse[i]
                if (i < j) {
                    val tr = real[i]; real[i] = real[j]; real[j] = tr
                    val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
                }
            }
        } else {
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
        }

        var len = 2
        var stageIdx = 0
        while (len <= n) {
            val halfLen = len shr 1
            val wStepRe: Float
            val wStepIm: Float
            if (n == FFT_SIZE && stageIdx < stageStepRe.size) {
                wStepRe = stageStepRe[stageIdx]
                wStepIm = stageStepIm[stageIdx]
            } else {
                val angleStep = -2.0 * PI / len
                wStepRe = cos(angleStep).toFloat()
                wStepIm = sin(angleStep).toFloat()
            }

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
            stageIdx++
        }
    }
}

/**
 * Battery-aware pass-through Media3 BaseAudioProcessor that taps live decoded PCM samples
 * ONLY when a visualizer consumer is actively mounted and playing.
 *
 * - Outside visualizer mode (Android, Zune, iPod), returns [AudioProcessor.AudioFormat.NOT_SET]
 *   so ExoPlayer bypasses this processor entirely and can engage Hardware Audio DSP Offload.
 * - Inside visualizer mode when no visualizer pane is on-screen/playing, performs a pure
 *   zero-FFT, zero-allocation pass-through copy.
 * - While visualizer is visible & playing, runs a preallocated 30 Hz FFT.
 */
@OptIn(UnstableApi::class)
class AudioSpectrumProcessor : BaseAudioProcessor() {

    private var sampleRateHz = 44_100
    private var channelCount = 2
    private var encoding = C.ENCODING_PCM_16BIT

    private val ringBuffer = FloatArray(AudioFftAnalyzer.FFT_SIZE)
    private val orderedScratch = FloatArray(AudioFftAnalyzer.FFT_SIZE)
    private val realScratch = FloatArray(AudioFftAnalyzer.FFT_SIZE)
    private val imagScratch = FloatArray(AudioFftAnalyzer.FFT_SIZE)
    private var ringWritePos = 0
    private var samplesSinceAnalysis = 0
    private var lastPublishMs = 0L

    private var rollingBassAvg = 0.08f
    private var beatDecay = 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Bypass completely outside WMP visualizer mode so Hardware Audio Offload can run
        if (AudioVisualizerBridge.shouldPreferAudioOffload) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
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
        // Only inspect PCM samples and run FFT while a visualizer UI is visibly active & playing
        if (AudioVisualizerBridge.hasActiveConsumers) {
            extractMonoSamples(inputBuffer, startPos, remaining)
        }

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

        // If buffer is larger than FFT_SIZE, skip directly to the trailing FFT_SIZE frames needed for the latest spectrum
        val startFrame = (frameCount - AudioFftAnalyzer.FFT_SIZE).coerceAtLeast(0)
        var offset = startPos + startFrame * frameSize
        for (f in startFrame until frameCount) {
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
            if (nowMs - lastPublishMs >= MIN_PUBLISH_INTERVAL_MS) {
                samplesSinceAnalysis = 0
                lastPublishMs = nowMs
                analyzeAndPublish(nowMs)
            }
        }
    }

    private fun analyzeAndPublish(nowMs: Long) {
        val firstPart = AudioFftAnalyzer.FFT_SIZE - ringWritePos
        System.arraycopy(ringBuffer, ringWritePos, orderedScratch, 0, firstPart)
        if (ringWritePos > 0) {
            System.arraycopy(ringBuffer, 0, orderedScratch, firstPart, ringWritePos)
        }

        val waveform = FloatArray(AudioSpectrumFrame.WAVEFORM_SIZE)
        val waveStep = AudioFftAnalyzer.FFT_SIZE / AudioSpectrumFrame.WAVEFORM_SIZE
        var energySumSq = 0f
        for (i in waveform.indices) {
            val v = orderedScratch[i * waveStep]
            waveform[i] = v
            energySumSq += v * v
        }
        val rms = sqrt(energySumSq / waveform.size)
        val normalizedEnergy = (ln(1.0 + rms * 14.0) / ln(15.0)).toFloat().coerceIn(0f, 1f)

        val bands = FloatArray(AudioSpectrumFrame.BAND_COUNT)
        AudioFftAnalyzer.computeSpectrumBands(
            samples = orderedScratch,
            sampleRateHz = sampleRateHz,
            outBands = bands,
            realScratch = realScratch,
            imagScratch = imagScratch
        )

        var bassSum = 0f
        for (i in 0 until 6) bassSum += bands[i]
        val bass = (bassSum / 6f).coerceIn(0f, 1f)

        var midSum = 0f
        for (i in 6 until 19) midSum += bands[i]
        val mid = (midSum / 13f).coerceIn(0f, 1f)

        var trebleSum = 0f
        for (i in 19 until AudioSpectrumFrame.BAND_COUNT) trebleSum += bands[i]
        val treble = (trebleSum / (AudioSpectrumFrame.BAND_COUNT - 19)).coerceIn(0f, 1f)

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
        if (AudioVisualizerBridge.hasActiveConsumers) {
            AudioVisualizerBridge.clear()
        }
    }

    override fun onReset() {
        onFlush()
    }

    companion object {
        // ~30 Hz FFT cadence matches visual smoothing while cutting active visualizer CPU by >50%
        private const val MIN_PUBLISH_INTERVAL_MS = 33L
    }
}
