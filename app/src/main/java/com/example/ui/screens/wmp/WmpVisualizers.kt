package com.example.ui.screens.wmp

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.local.TrackEntity
import com.example.data.local.WmpVisualizerPreset
import com.example.playback.AudioSpectrumFrame
import com.example.playback.AudioVisualizerBridge
import com.example.playback.SystemAudioVisualizerCapture
import com.example.ui.theme.OpenSansFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private class FireEmber(
    var x: Float = 0f,
    var y: Float = 1f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var life: Float = 0f,
    var sizeNorm: Float = 0.01f
)

/**
 * Mutable 60fps physics state smoothing raw ExoPlayer PCM/FFT telemetry into
 * responsive, musical motion with gravity-falling peak caps and fire particles.
 */
private class WmpVisualizerSimulation {
    val bands = FloatArray(AudioSpectrumFrame.BAND_COUNT)
    val peaks = FloatArray(AudioSpectrumFrame.BAND_COUNT)
    val peakHold = FloatArray(AudioSpectrumFrame.BAND_COUNT)
    val peakVelocity = FloatArray(AudioSpectrumFrame.BAND_COUNT)
    val waveform = FloatArray(AudioSpectrumFrame.WAVEFORM_SIZE)

    var bass = 0f
    var mid = 0f
    var treble = 0f
    var energy = 0f
    var beat = 0f
    var simTime = 0f
    var huePhase = 0f

    val embers = Array(36) { FireEmber() }
    private var nextEmberIdx = 0

    // Reusable Path objects eliminate per-frame native Path allocations during Canvas draws
    val scratchPath1 = Path()
    val scratchPath2 = Path()

    fun isAtRest(): Boolean {
        if (energy > 0.004f || bass > 0.004f || mid > 0.004f || treble > 0.004f || beat > 0.004f) {
            return false
        }
        for (i in bands.indices) {
            if (bands[i] > 0.004f || peaks[i] > 0.004f) return false
        }
        for (e in embers) {
            if (e.life > 0.02f) return false
        }
        return true
    }

    fun step(dtSec: Float, isPlaying: Boolean) {
        val dt = dtSec.coerceIn(0.004f, 0.05f)
        val raw = AudioVisualizerBridge.frames.value
        val nowMs = System.currentTimeMillis()
        val liveAudio = isPlaying && raw.timestampMs > 0L && (nowMs - raw.timestampMs) < 480L

        val attack = (dt * 28f).coerceIn(0.18f, 0.65f)
        val release = (dt * 8.5f).coerceIn(0.06f, 0.30f)

        for (i in bands.indices) {
            val target = if (liveAudio) raw.bands[i] else 0f
            val cur = bands[i]
            val next = if (target > cur) {
                cur + (target - cur) * attack
            } else {
                (cur + (target - cur) * release).coerceAtLeast(0f)
            }
            bands[i] = next

            // Classic Windows Media Player gravity-falling peak caps
            if (next >= peaks[i]) {
                peaks[i] = next
                peakHold[i] = 0.24f
                peakVelocity[i] = 0f
            } else if (peakHold[i] > 0f) {
                peakHold[i] = (peakHold[i] - dt).coerceAtLeast(0f)
            } else {
                peakVelocity[i] += dt * 1.85f
                peaks[i] = (peaks[i] - peakVelocity[i] * dt).coerceAtLeast(next)
            }
        }

        val waveBlend = (dt * 34f).coerceIn(0.25f, 0.75f)
        for (i in waveform.indices) {
            val targetW = if (liveAudio) raw.waveform[i] else 0f
            waveform[i] += (targetW - waveform[i]) * waveBlend
        }

        val targetBass = if (liveAudio) raw.bass else 0f
        val targetMid = if (liveAudio) raw.mid else 0f
        val targetTreble = if (liveAudio) raw.treble else 0f
        val targetEnergy = if (liveAudio) raw.energy else 0f
        val targetBeat = if (liveAudio) raw.beatPulse else 0f

        bass += (targetBass - bass) * if (targetBass > bass) attack else release
        mid += (targetMid - mid) * if (targetMid > mid) attack else release
        treble += (targetTreble - treble) * if (targetTreble > treble) attack else release
        energy += (targetEnergy - energy) * if (targetEnergy > energy) attack else release
        beat = maxOf(targetBeat, (beat - dt * 2.8f).coerceAtLeast(0f))

        // Musical time progression reacts to actual song energy & beats
        val speed = if (isPlaying) 0.55f + energy * 1.9f + beat * 1.4f else 0.14f
        simTime += dt * speed
        huePhase = (huePhase + dt * (14f + mid * 28f + beat * 24f)) % 360f

        // Update & spawn Fire Storm embers directly from active frequency peaks
        for (e in embers) {
            if (e.life > 0f) {
                e.x += e.vx * dt
                e.y += e.vy * dt
                e.vy -= dt * 0.28f
                e.life = (e.life - dt * 1.15f).coerceAtLeast(0f)
            }
        }
        if (liveAudio && (energy > 0.12f || beat > 0.2f)) {
            val spawnCount = if (beat > 0.45f) 3 else 1
            for (s in 0 until spawnCount) {
                val bandIdx = ((simTime * 53f + s * 11f).toInt().and(0x7FFFFFFF)) % bands.size
                val mag = bands[bandIdx]
                if (mag > 0.22f) {
                    val ember = embers[nextEmberIdx]
                    nextEmberIdx = (nextEmberIdx + 1) % embers.size
                    ember.x = (bandIdx + 0.5f) / bands.size.toFloat()
                    ember.y = (0.90f - mag * 0.62f).coerceIn(0.18f, 0.90f)
                    ember.vx = sin(simTime * 19f + bandIdx) * 0.08f
                    ember.vy = -(0.22f + mag * 0.48f)
                    ember.life = 0.75f + mag * 0.35f
                    ember.sizeNorm = 0.006f + mag * 0.010f
                }
            }
        }
    }
}

/**
 * Interactive Windows Media Player 12 Real-Audio-Reactive Visualizer Stage with
 * 6 authentic WMP visualizers (Alchemy, Bars, Scope, Fire Storm, Battery, Ambience).
 */
@Composable
internal fun WmpAeroVisualizerPane(
    track: TrackEntity,
    isPlaying: Boolean,
    selectedPreset: WmpVisualizerPreset,
    palette: WmpAeroPalette,
    onSelectPreset: (WmpVisualizerPreset) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val sim = remember { WmpVisualizerSimulation() }
    var frameTick by remember { mutableLongStateOf(0L) }
    val systemCapture = remember(context) { SystemAudioVisualizerCapture(context.applicationContext) }
    var hasAudioCapturePermission by remember {
        mutableStateOf(SystemAudioVisualizerCapture.hasVisualizerPermission(context))
    }
    var hasAutoPromptedSpotifyAudio by rememberSaveable { mutableStateOf(false) }

    val visualizerPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioCapturePermission = granted || SystemAudioVisualizerCapture.hasVisualizerPermission(context)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> isLifecycleStarted = true
                Lifecycle.Event.ON_STOP -> isLifecycleStarted = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val usesExternalAudio = track.isSpotifyTrack || track.isYtMusicTrack

    // Automatically request output-mix Visualizer permission once when playing WebView audio (Spotify or YouTube Music)
    LaunchedEffect(usesExternalAudio, isPlaying, hasAudioCapturePermission, isLifecycleStarted) {
        if (isLifecycleStarted && usesExternalAudio && isPlaying && !hasAudioCapturePermission && !hasAutoPromptedSpotifyAudio) {
            hasAutoPromptedSpotifyAudio = true
            visualizerPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Register ExoPlayer PCM FFT consumer while visible in foreground for non-Spotify tracks
    // (covers local, Plex, Subsonic, and offline-downloaded YouTube Music tracks).
    DisposableEffect(track.isSpotifyTrack, isPlaying, isLifecycleStarted) {
        val needsExoPcm = isLifecycleStarted && isPlaying && !track.isSpotifyTrack
        if (needsExoPcm) {
            AudioVisualizerBridge.registerConsumer()
        }
        onDispose {
            if (needsExoPcm) {
                AudioVisualizerBridge.unregisterConsumer()
            }
        }
    }

    // Attach Android Visualizer(0) ONLY while visible in foreground and playing Spotify or YouTube Music audio
    DisposableEffect(usesExternalAudio, isPlaying, hasAudioCapturePermission, isLifecycleStarted) {
        if (isLifecycleStarted && usesExternalAudio && isPlaying && hasAudioCapturePermission) {
            systemCapture.start()
        } else {
            systemCapture.stop()
        }
        onDispose {
            systemCapture.stop()
        }
    }

    // Battery-friendly ~30fps animation loop that stops completely (0 fps) when backgrounded or paused & settled
    LaunchedEffect(isPlaying, isLifecycleStarted) {
        if (!isLifecycleStarted) return@LaunchedEffect
        var lastSimNanos = 0L
        var lastDrawNanos = 0L
        val targetFrameIntervalNanos = 32_000_000L // ~30 fps
        while (true) {
            var shouldContinue = true
            withFrameNanos { nowNanos ->
                if (lastDrawNanos == 0L || (nowNanos - lastDrawNanos) >= targetFrameIntervalNanos) {
                    val dt = if (lastSimNanos == 0L) 0.033f else (nowNanos - lastSimNanos) / 1_000_000_000f
                    lastSimNanos = nowNanos
                    lastDrawNanos = nowNanos
                    sim.step(dt, isPlaying)
                    frameTick = nowNanos
                    if (!isPlaying && sim.isAtRest()) {
                        shouldContinue = false
                    }
                }
            }
            if (!shouldContinue) break
        }
    }

    Column(
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Obsidian WMP Visualizer Viewport reacting live to ExoPlayer PCM/FFT & Spotify output-mix audio
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF03070E))
                .border(1.dp, Color.White.copy(alpha = 0.34f), RoundedCornerShape(8.dp))
                .testTag("wmp_visualizer_canvas")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Bind frameTick read inside DrawScope for crisp 60fps invalidation
                @Suppress("UNUSED_VARIABLE")
                val tick = frameTick

                when (selectedPreset) {
                    WmpVisualizerPreset.ALCHEMY -> drawWmpAlchemy(sim, palette)
                    WmpVisualizerPreset.BARS -> drawWmpBarsAndPeaks(sim, palette)
                    WmpVisualizerPreset.SCOPE -> drawWmpOscilloscope(sim, palette)
                    WmpVisualizerPreset.FIRE_STORM -> drawWmpFireStorm(sim)
                    WmpVisualizerPreset.BATTERY -> drawWmpBattery(sim, palette)
                    WmpVisualizerPreset.AMBIENCE -> drawWmpAmbienceAurora(sim, palette)
                }
            }

            // Subtle WMP Now Playing overlay header inside viewport
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopStart)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.62f),
                            1f to Color.Transparent
                        )
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        fontFamily = OpenSansFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        fontFamily = OpenSansFamily,
                        fontSize = 11.sp,
                        color = palette.glow,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = selectedPreset.collectionLabel,
                    fontFamily = OpenSansFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }

            // Subtle Aero pill to grant Visualizer output-mix audio access for WebView tracks if declined
            if (usesExternalAudio && !hasAudioCapturePermission) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.verticalGradient(
                                0f to palette.glow.copy(alpha = 0.36f),
                                0.5f to palette.glass.copy(alpha = 0.52f),
                                1f to palette.deep.copy(alpha = 0.76f)
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                        .clickable {
                            visualizerPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("wmp_enable_spotify_visualizer"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (track.isYtMusicTrack) "Enable live YouTube Music audio" else "Enable live Spotify audio",
                        fontFamily = OpenSansFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }

        // Authentic WMP Visualizer Picker Strip: Prev / Glossy Preset Tabs / Next
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("wmp_visualizer_picker"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            WmpAeroGlassIconButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "Previous visualizer",
                active = false,
                palette = palette,
                isCircular = true,
                onClick = { onSelectPreset(selectedPreset.previous()) },
                modifier = Modifier.testTag("wmp_viz_prev")
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WmpVisualizerPreset.entries.forEach { preset ->
                    WmpAeroGlossyButton(
                        label = preset.displayName,
                        selected = preset == selectedPreset,
                        palette = palette,
                        onClick = { onSelectPreset(preset) },
                        minHeight = 48.dp,
                        onGlassChrome = true,
                        modifier = Modifier.testTag("wmp_viz_preset_${preset.name.lowercase()}")
                    )
                }
            }

            WmpAeroGlassIconButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Next visualizer",
                active = false,
                palette = palette,
                isCircular = true,
                onClick = { onSelectPreset(selectedPreset.next()) },
                modifier = Modifier.testTag("wmp_viz_next")
            )
        }
    }
}

private fun hsvColor(hue: Float, sat: Float, value: Float, alpha: Float = 1f): Color {
    val h = ((hue % 360f) + 360f) % 360f
    val c = value * sat
    val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
    val m = value - c
    val (r, g, b) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(r + m, g + m, b + m, alpha)
}

/**
 * 1. Classic WMP "Alchemy: Random":
 * Swirling symmetrical organic kaleidoscopic plasma webs & glowing bloom halos reacting
 * to real live bass beats, mid harmonics, and 32-band FFT spectrum.
 */
private fun DrawScope.drawWmpAlchemy(
    sim: WmpVisualizerSimulation,
    palette: WmpAeroPalette
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.52f
    val maxR = min(size.width, size.height) * 0.44f

    // Deep Alchemy background bloom pulsing to bass & beat
    val primaryHue = (sim.huePhase + 195f) % 360f
    val secondaryHue = (primaryHue + 95f) % 360f
    val tertiaryHue = (primaryHue + 210f) % 360f

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                hsvColor(primaryHue, 0.85f, 0.95f, 0.34f + sim.bass * 0.36f + sim.beat * 0.18f),
                hsvColor(secondaryHue, 0.80f, 0.65f, 0.14f + sim.mid * 0.16f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = maxR * (0.85f + sim.bass * 0.55f + sim.beat * 0.25f)
        ),
        radius = maxR * 1.45f,
        center = Offset(cx, cy)
    )

    // 3 nested kaleidoscopic Alchemy organic ribbons driven directly by the 32 live FFT bands
    val pointCount = 64
    for (layer in 0 until 3) {
        val layerHue = when (layer) {
            0 -> primaryHue
            1 -> secondaryHue
            else -> tertiaryHue
        }
        val baseRadius = maxR * (0.28f + layer * 0.18f + sim.bass * 0.20f + sim.beat * 0.08f)
        val rot = sim.simTime * (0.65f - layer * 0.28f) * if (layer % 2 == 0) 1f else -1f
        val symmetry = 4 + layer * 2

        val path = sim.scratchPath1
        path.rewind()
        for (p in 0..pointCount) {
            val frac = p / pointCount.toFloat()
            val angle = frac * (2.0 * PI).toFloat() + rot
            val mirroredBand = ((p % (pointCount / symmetry)) * sim.bands.size / (pointCount / symmetry))
                .coerceIn(0, sim.bands.lastIndex)
            val bandVal = sim.bands[mirroredBand]
            val waveIdx = (p * sim.waveform.size / pointCount).coerceIn(0, sim.waveform.lastIndex)
            val waveVal = sim.waveform[waveIdx]

            val radialMod = bandVal * maxR * (0.34f - layer * 0.04f) +
                sin(angle * symmetry + sim.simTime * 2.2f) * maxR * (0.06f + sim.mid * 0.12f) +
                waveVal * maxR * 0.10f
            val r = (baseRadius + radialMod).coerceIn(maxR * 0.10f, maxR * 1.05f)
            val x = cx + cos(angle) * r
            val y = cy + sin(angle) * r
            if (p == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()

        // Luminous translucent Alchemy plasma fill
        drawPath(
            path = path,
            brush = Brush.radialGradient(
                colors = listOf(
                    hsvColor(layerHue, 0.90f, 1f, 0.22f + sim.energy * 0.22f),
                    hsvColor((layerHue + 35f) % 360f, 0.85f, 0.85f, 0.06f)
                ),
                center = Offset(cx, cy),
                radius = maxR * 1.1f
            ),
            blendMode = BlendMode.Plus
        )

        // Glowing outer ribbon edge
        drawPath(
            path = path,
            color = hsvColor(layerHue, 0.78f, 1f, 0.65f + sim.treble * 0.30f),
            style = Stroke(
                width = (3.0f - layer * 0.55f + sim.beat * 1.4f).dp.toPx(),
                join = StrokeJoin.Round
            ),
            blendMode = BlendMode.Plus
        )
    }

    // Center Alchemy core spark pulsing on every kick/snare
    val coreR = (10f + sim.bass * 26f + sim.beat * 20f).dp.toPx()
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.75f + sim.beat * 0.25f),
                palette.glow.copy(alpha = 0.55f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = coreR
        ),
        radius = coreR,
        center = Offset(cx, cy),
        blendMode = BlendMode.Plus
    )
}

/**
 * 2. Classic WMP "Bars and Waves: Bars":
 * Real 28-band FFT spectrum analyzer with authentic gravity-falling white peak caps,
 * classic WMP emerald/cyan/aqua luminous bars, and mirrored glass floor reflection.
 */
private fun DrawScope.drawWmpBarsAndPeaks(
    sim: WmpVisualizerSimulation,
    palette: WmpAeroPalette
) {
    val barCount = 28
    val padX = 14.dp.toPx()
    val gap = 3.dp.toPx()
    val barW = ((size.width - padX * 2f - gap * (barCount - 1)) / barCount).coerceAtLeast(3f)
    val floorY = size.height * 0.78f
    val maxBarH = size.height * 0.58f
    val corner = CornerRadius(2.dp.toPx())

    // Subtle reflective horizon line
    drawLine(
        color = palette.glow.copy(alpha = 0.24f),
        start = Offset(padX, floorY + 1.dp.toPx()),
        end = Offset(size.width - padX, floorY + 1.dp.toPx()),
        strokeWidth = 1.dp.toPx()
    )

    val barBrush = Brush.verticalGradient(
        0f to Color(0xFFD8FFF4),
        0.24f to Color(0xFF4BF2C4),
        0.62f to palette.glow,
        1f to palette.deep,
        startY = floorY - maxBarH,
        endY = floorY
    )
    val reflectBrush = Brush.verticalGradient(
        colors = listOf(palette.glow.copy(alpha = 0.34f), Color.Transparent),
        startY = floorY + 2.dp.toPx(),
        endY = (floorY + maxBarH * 0.30f + 2.dp.toPx()).coerceAtMost(size.height)
    )
    val peakCorner = CornerRadius(1.dp.toPx())
    val minBarH = 2.dp.toPx()
    val minPeakH = 4.dp.toPx()
    val peakCapH = 2.5.dp.toPx()
    val reflectTopY = floorY + 2.dp.toPx()
    val maxReflectH = (size.height - floorY - 6.dp.toPx()).coerceAtLeast(0f)

    for (i in 0 until barCount) {
        val bandIdx = (i * sim.bands.size / barCount).coerceIn(0, sim.bands.lastIndex)
        val level = sim.bands[bandIdx].coerceIn(0f, 1f)
        val peak = sim.peaks[bandIdx].coerceIn(level, 1f)

        val barH = (maxBarH * level).coerceAtLeast(minBarH)
        val x = padX + i * (barW + gap)
        val topY = floorY - barH

        drawRoundRect(
            brush = barBrush,
            topLeft = Offset(x, topY),
            size = Size(barW, barH),
            cornerRadius = corner
        )

        val peakY = floorY - (maxBarH * peak).coerceAtLeast(minPeakH) - minPeakH
        drawRoundRect(
            color = Color.White.copy(alpha = (0.55f + peak * 0.45f).coerceIn(0.45f, 1f)),
            topLeft = Offset(x, peakY),
            size = Size(barW, peakCapH),
            cornerRadius = peakCorner
        )

        val reflectH = (barH * 0.30f).coerceAtMost(maxReflectH)
        if (reflectH > 1.5f) {
            drawRect(
                brush = reflectBrush,
                topLeft = Offset(x, reflectTopY),
                size = Size(barW, reflectH)
            )
        }
    }
}

/**
 * 3. Classic WMP "Bars and Waves: Scope":
 * Real-time phosphor green/cyan oscilloscope directly plotting the live 128-point PCM waveform
 * with CRT glow halo and subtle graticule gridlines.
 */
private fun DrawScope.drawWmpOscilloscope(
    sim: WmpVisualizerSimulation,
    palette: WmpAeroPalette
) {
    val midY = size.height * 0.54f
    val ampScale = size.height * 0.36f

    // Subtle classic green/teal oscilloscope graticule grid
    val gridColor = Color(0xFF1A4B42).copy(alpha = 0.42f)
    val gridStroke = 1.dp.toPx()
    for (row in 1..5) {
        val y = size.height * (row / 6f)
        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = gridStroke)
    }
    for (col in 1..7) {
        val x = size.width * (col / 8f)
        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = gridStroke)
    }

    // Center zero-axis reference line
    drawLine(
        color = Color(0xFF287D6A).copy(alpha = 0.55f),
        start = Offset(0f, midY),
        end = Offset(size.width, midY),
        strokeWidth = 1.dp.toPx()
    )

    // Build real PCM waveform path reusing scratch paths
    val samples = sim.waveform
    val mainPath = sim.scratchPath1
    val ghostPath = sim.scratchPath2
    mainPath.rewind()
    ghostPath.rewind()
    val stepX = size.width / (samples.size - 1).coerceAtLeast(1)

    for (i in samples.indices) {
        val x = i * stepX
        val v = samples[i]
        val y = midY - v * ampScale
        val ghostY = midY + v * ampScale * 0.45f
        if (i == 0) {
            mainPath.moveTo(x, y)
            ghostPath.moveTo(x, ghostY)
        } else {
            mainPath.lineTo(x, y)
            ghostPath.lineTo(x, ghostY)
        }
    }

    // Secondary harmonic trace
    drawPath(
        path = ghostPath,
        color = palette.glow.copy(alpha = 0.30f + sim.treble * 0.25f),
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        blendMode = BlendMode.Plus
    )

    // Wide CRT phosphor bloom behind live scope trace
    drawPath(
        path = mainPath,
        color = Color(0xFF28FF9C).copy(alpha = 0.28f + sim.energy * 0.32f),
        style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        blendMode = BlendMode.Plus
    )

    // Medium neon green trace
    drawPath(
        path = mainPath,
        color = Color(0xFF4BFFB2).copy(alpha = 0.85f),
        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )

    // Crisp hot white-green core trace
    drawPath(
        path = mainPath,
        color = Color(0xFFE6FFF4),
        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

/**
 * 4. Classic WMP "Bars and Waves: Fire Storm":
 * Blazing live-FFT fire columns rising from the base with glowing embers launched on peaks.
 */
private fun DrawScope.drawWmpFireStorm(sim: WmpVisualizerSimulation) {
    val barCount = 32
    val padX = 10.dp.toPx()
    val gap = 2.dp.toPx()
    val barW = ((size.width - padX * 2f - gap * (barCount - 1)) / barCount).coerceAtLeast(3f)
    val baseY = size.height * 0.92f
    val maxFlameH = size.height * 0.72f

    // Warm furnace underglow reacting to bass
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color.Transparent,
            0.55f to Color(0xFF6B1200).copy(alpha = 0.20f + sim.bass * 0.32f),
            1f to Color(0xFFD93600).copy(alpha = 0.38f + sim.bass * 0.38f)
        )
    )

    // Fiery spectrum columns using a shared gradient brush per frame
    val flameBrush = Brush.verticalGradient(
        0f to Color(0xFFFFF8C2).copy(alpha = 0.95f),
        0.22f to Color(0xFFFFC424),
        0.55f to Color(0xFFFF5500),
        0.88f to Color(0xFFA80D00),
        1f to Color(0xFF3A0400),
        startY = baseY - maxFlameH,
        endY = baseY
    )
    val minFlameH = 3.dp.toPx()
    val flameCorner = CornerRadius(barW * 0.45f)
    for (i in 0 until barCount) {
        val level = sim.bands[i].coerceIn(0f, 1f)
        val flicker = 0.92f + 0.08f * sin(sim.simTime * 18f + i * 1.7f)
        val flameH = (maxFlameH * level * flicker).coerceAtLeast(minFlameH)
        val x = padX + i * (barW + gap)

        drawRoundRect(
            brush = flameBrush,
            topLeft = Offset(x, baseY - flameH),
            size = Size(barW, flameH),
            cornerRadius = flameCorner
        )
    }

    // Rising incandescent sparks spawned by live frequency hits
    for (ember in sim.embers) {
        if (ember.life > 0.02f) {
            val ex = ember.x * size.width
            val ey = ember.y * size.height
            val r = ember.sizeNorm * min(size.width, size.height)
            val alpha = ember.life.coerceIn(0f, 1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFFCE0).copy(alpha = alpha),
                        Color(0xFFFF7A12).copy(alpha = alpha * 0.65f),
                        Color.Transparent
                    ),
                    center = Offset(ex, ey),
                    radius = r * 2.4f
                ),
                radius = r * 2.4f,
                center = Offset(ex, ey),
                blendMode = BlendMode.Plus
            )
        }
    }
}

/**
 * 5. Classic WMP "Battery: Random":
 * Hypnotic psychedelic spinning geometric star-tunnel & fractal mandala rings
 * pulsing outward to live bass, mid, and treble harmonics.
 */
private fun DrawScope.drawWmpBattery(
    sim: WmpVisualizerSimulation,
    palette: WmpAeroPalette
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.52f
    val maxR = min(size.width, size.height) * 0.48f

    // Background electric vortex glow
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                hsvColor((sim.huePhase + 270f) % 360f, 0.90f, 0.85f, 0.30f + sim.beat * 0.35f),
                palette.deep.copy(alpha = 0.25f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = maxR * 1.35f
        ),
        radius = maxR * 1.35f,
        center = Offset(cx, cy)
    )

    // 7 concentric expanding Battery geometric star-polygons
    val ringCount = 7
    val vertices = 24
    for (ring in 0 until ringCount) {
        val progress = ((sim.simTime * 0.38f + ring / ringCount.toFloat()) % 1f)
        val bandIdx = ((ring * 4) % sim.bands.size)
        val bandEnergy = sim.bands[bandIdx]
        val radius = maxR * (0.12f + progress * 0.92f) * (1f + sim.bass * 0.16f + sim.beat * 0.10f)
        val alpha = (sin(progress * PI.toFloat()).coerceIn(0f, 1f)) * (0.50f + bandEnergy * 0.50f)
        val ringHue = (sim.huePhase + ring * 44f) % 360f
        val twist = sim.simTime * (1.2f - ring * 0.12f) + progress * 2.2f

        val path = sim.scratchPath1
        path.rewind()
        for (v in 0..vertices) {
            val angle = (v / vertices.toFloat()) * (2.0 * PI).toFloat() + twist
            val petalMod = if (v % 2 == 0) {
                1f + 0.18f + bandEnergy * 0.28f
            } else {
                1f - 0.14f - sim.treble * 0.12f
            }
            val r = radius * petalMod
            val x = cx + cos(angle) * r
            val y = cy + sin(angle) * r
            if (v == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()

        drawPath(
            path = path,
            color = hsvColor(ringHue, 0.88f, 1f, alpha),
            style = Stroke(
                width = (1.6f + progress * 2.6f + sim.beat * 1.2f).dp.toPx(),
                join = StrokeJoin.Round
            ),
            blendMode = BlendMode.Plus
        )
    }
}

/**
 * 6. Classic WMP "Ambience: Aurora":
 * Flowing silk Frutiger Aero aurora waves modulated by live audio + floating glowing orbs
 * that bloom with mid and treble energy.
 */
private fun DrawScope.drawWmpAmbienceAurora(
    sim: WmpVisualizerSimulation,
    palette: WmpAeroPalette
) {
    // Soft ambient gradient sky
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color(0xFF04101E),
            0.55f to palette.deep.copy(alpha = 0.45f + sim.bass * 0.22f),
            1f to Color(0xFF02070F)
        )
    )

    // 4 flowing silk aurora ribbons directly shaped by live waveform & FFT bands
    val steps = 48
    for (ribbon in 0 until 4) {
        val ribbonPath = sim.scratchPath1
        ribbonPath.rewind()
        val baseY = size.height * (0.34f + ribbon * 0.13f)
        val ribbonBand = sim.bands[(ribbon * 6 + 2).coerceIn(0, sim.bands.lastIndex)]
        val amp = size.height * (0.04f + ribbonBand * 0.16f + sim.bass * 0.06f)

        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val x = t * size.width
            val wIdx = (t * (sim.waveform.size - 1)).toInt().coerceIn(0, sim.waveform.lastIndex)
            val waveShift = sim.waveform[wIdx] * size.height * 0.08f
            val sineShift = sin(t * 5.2f + sim.simTime * (1.1f + ribbon * 0.25f) + ribbon * 1.5f) * amp
            val y = baseY + sineShift + waveShift
            if (i == 0) ribbonPath.moveTo(x, y) else ribbonPath.lineTo(x, y)
        }

        val ribbonColor = when (ribbon) {
            0 -> palette.glow
            1 -> Color(0xFF4BE8B0)
            2 -> Color(0xFF68B6FF)
            else -> hsvColor((sim.huePhase + 180f) % 360f, 0.72f, 1f)
        }

        // Wide dreamy aurora aura
        drawPath(
            path = ribbonPath,
            color = ribbonColor.copy(alpha = 0.22f + ribbonBand * 0.28f),
            style = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            blendMode = BlendMode.Plus
        )
        // Bright crisp silk core
        drawPath(
            path = ribbonPath,
            color = ribbonColor.copy(alpha = 0.72f + sim.treble * 0.24f),
            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            blendMode = BlendMode.Plus
        )
    }

    // Floating luminous bokeh orbs blooming with treble & mid harmonics
    for (o in 0 until 8) {
        val bandVal = sim.bands[(o * 4).coerceIn(0, sim.bands.lastIndex)]
        val ox = size.width * (0.10f + 0.80f * ((sin(sim.simTime * 0.35f + o * 1.7f) + 1f) * 0.5f))
        val oy = size.height * (0.24f + 0.56f * ((cos(sim.simTime * 0.28f + o * 2.3f) + 1f) * 0.5f))
        val radius = (14f + bandVal * 34f + sim.beat * 12f).dp.toPx()
        val orbColor = if (o % 2 == 0) palette.glow else Color(0xFF7AF6D8)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.35f + bandVal * 0.45f),
                    orbColor.copy(alpha = 0.26f + bandVal * 0.30f),
                    Color.Transparent
                ),
                center = Offset(ox, oy),
                radius = radius
            ),
            radius = radius,
            center = Offset(ox, oy),
            blendMode = BlendMode.Plus
        )
    }
}
