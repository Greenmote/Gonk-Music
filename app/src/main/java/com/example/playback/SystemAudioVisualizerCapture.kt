package com.example.playback

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import androidx.core.content.ContextCompat
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Live audio-output FFT & waveform capture using Android's [Visualizer] on the main output mix
 * (audio session 0) so the Windows Media Player visualizers react directly to in-app Spotify
 * Web Playback SDK audio (which renders via Chromium/Widevine WebView outside ExoPlayer).
 *
 * Requires runtime [Manifest.permission.RECORD_AUDIO] (required by Android's Visualizer API to
 * read the output mix buffer; does NOT open the microphone).
 */
class SystemAudioVisualizerCapture(private val context: Context) {

    @Volatile
    private var visualizer: Visualizer? = null

    @Volatile
    private var latestWaveform = FloatArray(AudioSpectrumFrame.WAVEFORM_SIZE)

    @Volatile
    private var latestEnergy = 0f

    private var rollingBassAvg = 0.08f
    private var beatDecay = 0f

    val isActive: Boolean
        get() = visualizer != null

    fun hasPermission(): Boolean = hasVisualizerPermission(context)

    @Synchronized
    fun start(): Boolean {
        if (visualizer != null) return true
        if (!hasPermission()) return false

        return runCatching {
            val v = Visualizer(0)
            val range = Visualizer.getCaptureSizeRange()
            val desiredSize = 1024.coerceIn(range[0], range[1])
            v.captureSize = desiredSize
            runCatching { v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED }

            val captureRate = Visualizer.getMaxCaptureRate().coerceIn(8_000, 15_000)
            v.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer?,
                        waveform: ByteArray?,
                        samplingRate: Int
                    ) {
                        if (waveform == null || waveform.isEmpty()) return
                        val out = FloatArray(AudioSpectrumFrame.WAVEFORM_SIZE)
                        val energy = decodeAndroidVisualizerWaveform(waveform, out)
                        latestWaveform = out
                        latestEnergy = energy
                    }

                    override fun onFftDataCapture(
                        visualizer: Visualizer?,
                        fft: ByteArray?,
                        samplingRate: Int
                    ) {
                        if (fft == null || fft.size < 4) return
                        // Visualizer.getSamplingRate() & listener samplingRate are in milliHertz!
                        val sampleRateHz = (samplingRate / 1000).coerceIn(8_000, 96_000)
                        val bands = FloatArray(AudioSpectrumFrame.BAND_COUNT)
                        decodeAndroidVisualizerFft(fft, sampleRateHz, bands)

                        var bassSum = 0f
                        for (i in 0 until 6) bassSum += bands[i]
                        val bass = (bassSum / 6f).coerceIn(0f, 1f)

                        var midSum = 0f
                        for (i in 6 until 19) midSum += bands[i]
                        val mid = (midSum / 13f).coerceIn(0f, 1f)

                        var trebleSum = 0f
                        for (i in 19 until AudioSpectrumFrame.BAND_COUNT) trebleSum += bands[i]
                        val treble = (trebleSum / (AudioSpectrumFrame.BAND_COUNT - 19)).coerceIn(0f, 1f)

                        val onset = bass - rollingBassAvg * 1.22f
                        rollingBassAvg = rollingBassAvg * 0.90f + bass * 0.10f
                        beatDecay = if (onset > 0.07f && bass > 0.22f) {
                            maxOf(beatDecay, (onset * 3.8f).coerceIn(0.35f, 1f))
                        } else {
                            (beatDecay * 0.82f).coerceAtLeast(0f)
                        }

                        val derivedEnergy = maxOf(
                            latestEnergy,
                            (bass * 0.45f + mid * 0.35f + treble * 0.20f).coerceIn(0f, 1f)
                        )

                        AudioVisualizerBridge.publish(
                            AudioSpectrumFrame(
                                bands = bands,
                                waveform = latestWaveform.copyOf(),
                                bass = bass,
                                mid = mid,
                                treble = treble,
                                energy = derivedEnergy,
                                beatPulse = beatDecay,
                                timestampMs = System.currentTimeMillis()
                            )
                        )
                    }
                },
                captureRate,
                true,
                true
            )
            v.enabled = true
            visualizer = v
            true
        }.getOrElse {
            stop()
            false
        }
    }

    @Synchronized
    fun stop() {
        val current = visualizer
        visualizer = null
        if (current != null) {
            runCatching { current.enabled = false }
            runCatching { current.release() }
        }
        rollingBassAvg = 0.08f
        beatDecay = 0f
        latestEnergy = 0f
        latestWaveform = FloatArray(AudioSpectrumFrame.WAVEFORM_SIZE)
    }

    companion object {
        fun hasVisualizerPermission(context: Context): Boolean {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        }

        /**
         * Decodes Android Visualizer unsigned 8-bit PCM waveform bytes (centered at 128)
         * into [-1f, 1f] samples and returns normalized perceptual RMS energy in [0f, 1f].
         */
        fun decodeAndroidVisualizerWaveform(raw: ByteArray, outWaveform: FloatArray): Float {
            if (raw.isEmpty() || outWaveform.isEmpty()) return 0f
            var sumSq = 0f
            val step = raw.size.toFloat() / outWaveform.size.toFloat()
            for (i in outWaveform.indices) {
                val srcIdx = (i * step).toInt().coerceIn(0, raw.lastIndex)
                val centered = (((raw[srcIdx].toInt() and 0xFF) - 128) / 128f).coerceIn(-1f, 1f)
                outWaveform[i] = centered
                sumSq += centered * centered
            }
            val rms = sqrt(sumSq / outWaveform.size)
            return (ln(1.0 + rms * 14.0) / ln(15.0)).toFloat().coerceIn(0f, 1f)
        }

        /**
         * Decodes Android Visualizer packed FFT bytes (`[DC_re, Nyquist_re, re1, im1, re2, im2, ...]`)
         * into 32 perceptually spaced logarithmic frequency bands (45 Hz .. 15.5 kHz) matching
         * [AudioFftAnalyzer.computeSpectrumBands].
         */
        fun decodeAndroidVisualizerFft(
            fft: ByteArray,
            sampleRateHz: Int,
            outBands: FloatArray
        ) {
            val binCount = fft.size / 2
            if (binCount < 2 || outBands.isEmpty()) return

            val nyquist = (sampleRateHz.coerceAtLeast(8_000) / 2.0)
            val minFreq = 45.0
            val maxFreq = minOf(15_500.0, nyquist * 0.94)
            val bandCount = outBands.size

            for (b in 0 until bandCount) {
                val fLow = minFreq * (maxFreq / minFreq).pow(b.toDouble() / bandCount)
                val fHigh = minFreq * (maxFreq / minFreq).pow((b + 1).toDouble() / bandCount)
                val binLow = ((fLow / nyquist) * binCount).toInt().coerceIn(1, binCount - 1)
                val binHigh = ((fHigh / nyquist) * binCount).toInt().coerceIn(binLow, binCount - 1)

                var peakMag = 0f
                var sumSq = 0f
                val span = (binHigh - binLow + 1).coerceAtLeast(1)
                for (k in binLow..binHigh) {
                    val re = fft[2 * k].toFloat() / 128f
                    val im = fft[2 * k + 1].toFloat() / 128f
                    val mag = sqrt(re * re + im * im)
                    if (mag > peakMag) peakMag = mag
                    sumSq += mag * mag
                }
                val rmsMag = sqrt(sumSq / span)
                val combined = peakMag * 0.65f + rmsMag * 0.35f

                // Match spectral tilt & perceptual dynamic range used for local ExoPlayer audio
                val tilt = 1f + (b.toFloat() / bandCount) * 1.35f
                val db = (20.0 * log10((combined * tilt).toDouble().coerceAtLeast(1e-5))).toFloat()
                val normalized = ((db + 42f) / 40f).coerceIn(0f, 1f)
                outBands[b] = normalized.pow(1.15f)
            }
        }
    }
}
