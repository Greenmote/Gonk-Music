package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.IpodChassisColor
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

internal data class IpodChassisPalette(
    val bodyTop: Color,
    val bodyMid: Color,
    val bodyBottom: Color,
    val swatch: Color,
    val isDarkWheel: Boolean,
    val centerTop: Color,
    val centerBottom: Color
)

internal fun IpodChassisColor.toPalette(): IpodChassisPalette = when (this) {
    IpodChassisColor.SILVER -> IpodChassisPalette(
        bodyTop = Color(0xFFECEEF1),
        bodyMid = Color(0xFFD6DAE0),
        bodyBottom = Color(0xFFC2C7CF),
        swatch = Color(0xFFD4D8DF),
        isDarkWheel = false,
        centerTop = Color(0xFFE2E5EB),
        centerBottom = Color(0xFFC4C9D2)
    )
    IpodChassisColor.GRAPHITE -> IpodChassisPalette(
        bodyTop = Color(0xFF3E434B),
        bodyMid = Color(0xFF24282E),
        bodyBottom = Color(0xFF171A1F),
        swatch = Color(0xFF2B3038),
        isDarkWheel = true,
        centerTop = Color(0xFF383D46),
        centerBottom = Color(0xFF202329)
    )
    IpodChassisColor.BLUE -> IpodChassisPalette(
        bodyTop = Color(0xFF45C2F0),
        bodyMid = Color(0xFF1999D4),
        bodyBottom = Color(0xFF0E77AF),
        swatch = Color(0xFF1CA0DC),
        isDarkWheel = false,
        centerTop = Color(0xFF4DC6F2),
        centerBottom = Color(0xFF1384BF)
    )
    IpodChassisColor.GREEN -> IpodChassisPalette(
        bodyTop = Color(0xFFB1E34C),
        bodyMid = Color(0xFF87C626),
        bodyBottom = Color(0xFF66A314),
        swatch = Color(0xFF8BCA28),
        isDarkWheel = false,
        centerTop = Color(0xFFB5E554),
        centerBottom = Color(0xFF70AE19)
    )
    IpodChassisColor.PINK -> IpodChassisPalette(
        bodyTop = Color(0xFFF76DAA),
        bodyMid = Color(0xFFE23E88),
        bodyBottom = Color(0xFFBC2369),
        swatch = Color(0xFFE84790),
        isDarkWheel = false,
        centerTop = Color(0xFFF979B2),
        centerBottom = Color(0xFFC72A72)
    )
    IpodChassisColor.PURPLE -> IpodChassisPalette(
        bodyTop = Color(0xFFA47AE0),
        bodyMid = Color(0xFF7E51C5),
        bodyBottom = Color(0xFF5E36A1),
        swatch = Color(0xFF8457CA),
        isDarkWheel = false,
        centerTop = Color(0xFFAB82E4),
        centerBottom = Color(0xFF683EAE)
    )
    IpodChassisColor.ORANGE -> IpodChassisPalette(
        bodyTop = Color(0xFFFFA13D),
        bodyMid = Color(0xFFF27614),
        bodyBottom = Color(0xFFCD5806),
        swatch = Color(0xFFF57E19),
        isDarkWheel = false,
        centerTop = Color(0xFFFFA84A),
        centerBottom = Color(0xFFD8610A)
    )
    IpodChassisColor.YELLOW -> IpodChassisPalette(
        bodyTop = Color(0xFFFFE44D),
        bodyMid = Color(0xFFF4C618),
        bodyBottom = Color(0xFFD4A106),
        swatch = Color(0xFFF6CB1E),
        isDarkWheel = false,
        centerTop = Color(0xFFFFE85E),
        centerBottom = Color(0xFFDFA90A)
    )
    IpodChassisColor.PRODUCT_RED -> IpodChassisPalette(
        bodyTop = Color(0xFFEE4045),
        bodyMid = Color(0xFFC91B22),
        bodyBottom = Color(0xFF9B0D14),
        swatch = Color(0xFFD42027),
        isDarkWheel = false,
        centerTop = Color(0xFFF24B50),
        centerBottom = Color(0xFFA91118)
    )
}

/**
 * Tactile Classic iPod Click Wheel with real circular angular drag scrolling,
 * haptic scroll notches, quadrant media/menu buttons, and anodized center Select button.
 */
@Composable
fun IpodClickWheel(
    chassisColor: IpodChassisColor,
    isPlaying: Boolean,
    onScrollStep: (Int) -> Unit,
    onMenuClick: () -> Unit,
    onSelectClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onNextClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    // Always invoke the latest callback inside long-lived pointerInput gesture scopes
    val latestOnScrollStep by rememberUpdatedState(onScrollStep)

    val palette = chassisColor.toPalette()
    val isDarkWheel = palette.isDarkWheel

    val wheelOuterBg by animateColorAsState(
        targetValue = if (isDarkWheel) Color(0xFF1F2227) else Color(0xFFF5F6F8),
        animationSpec = tween(240),
        label = "wheel_outer_bg"
    )
    val wheelRingTop by animateColorAsState(
        targetValue = if (isDarkWheel) Color(0xFF2B2F36) else Color(0xFFFFFFFF),
        animationSpec = tween(240),
        label = "wheel_ring_top"
    )
    val wheelRingBottom by animateColorAsState(
        targetValue = if (isDarkWheel) Color(0xFF1B1E23) else Color(0xFFE7E9EE),
        animationSpec = tween(240),
        label = "wheel_ring_bottom"
    )
    val wheelRingGradient = listOf(wheelRingTop, wheelRingBottom)
    val wheelBorder by animateColorAsState(
        targetValue = if (isDarkWheel) Color(0xFF3E444E) else Color(0xFFC4C9D2),
        animationSpec = tween(240),
        label = "wheel_border"
    )
    val labelTint by animateColorAsState(
        targetValue = if (isDarkWheel) Color(0xFFD5DAE3) else Color(0xFF5D6470),
        animationSpec = tween(240),
        label = "wheel_label_tint"
    )
    val centerTop by animateColorAsState(
        targetValue = palette.centerTop,
        animationSpec = tween(260),
        label = "wheel_center_top"
    )
    val centerBottom by animateColorAsState(
        targetValue = palette.centerBottom,
        animationSpec = tween(260),
        label = "wheel_center_bottom"
    )

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val wheelDiameter = minOf(maxWidth, maxHeight).coerceAtMost(264.dp)
        val centerDiameter = (wheelDiameter * 0.36f).coerceAtLeast(56.dp)

        var lastAngleRad by remember { mutableFloatStateOf(0f) }
        var accumulatedAngle by remember { mutableFloatStateOf(0f) }
        var isTrackingWheel by remember { mutableStateOf(false) }

        Box(
            modifier = Modifier
                .size(wheelDiameter)
                .shadow(elevation = 10.dp, shape = CircleShape, clip = false)
                .clip(CircleShape)
                .background(wheelOuterBg)
                .pointerInput(Unit) {
                    val stepRadians = (22.0 * PI / 180.0).toFloat()

                    detectDragGestures(
                        onDragStart = { startOffset ->
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val outerRadius = minOf(size.width, size.height) / 2f
                            val innerRadius = outerRadius * 0.30f
                            val dist = hypot(startOffset.x - center.x, startOffset.y - center.y)
                            if (dist >= innerRadius && dist <= outerRadius * 1.15f) {
                                isTrackingWheel = true
                                lastAngleRad = atan2(startOffset.y - center.y, startOffset.x - center.x)
                                accumulatedAngle = 0f
                            } else {
                                isTrackingWheel = false
                            }
                        },
                        onDragEnd = {
                            isTrackingWheel = false
                            accumulatedAngle = 0f
                        },
                        onDragCancel = {
                            isTrackingWheel = false
                            accumulatedAngle = 0f
                        },
                        onDrag = { change, _ ->
                            if (!isTrackingWheel) return@detectDragGestures
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val outerRadius = minOf(size.width, size.height) / 2f
                            val innerRadius = outerRadius * 0.30f
                            val pos = change.position
                            val dist = hypot(pos.x - center.x, pos.y - center.y)
                            if (dist < innerRadius * 0.65f) return@detectDragGestures

                            change.consume()
                            val currentAngle = atan2(pos.y - center.y, pos.x - center.x)
                            var delta = currentAngle - lastAngleRad
                            if (delta > PI) delta -= (2.0 * PI).toFloat()
                            if (delta < -PI) delta += (2.0 * PI).toFloat()
                            lastAngleRad = currentAngle
                            accumulatedAngle += delta

                            while (accumulatedAngle >= stepRadians) {
                                accumulatedAngle -= stepRadians
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                latestOnScrollStep(1)
                            }
                            while (accumulatedAngle <= -stepRadians) {
                                accumulatedAngle += stepRadians
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                latestOnScrollStep(-1)
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            // Glossy wheel ring
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                drawCircle(
                    brush = Brush.verticalGradient(wheelRingGradient),
                    radius = r
                )
                drawCircle(
                    color = wheelBorder,
                    radius = r - 1.dp.toPx(),
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }

            // TOP: MENU
            val menuCd = stringResource(R.string.cd_ipod_menu)
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 6.dp)
                    .size(width = 96.dp, height = 52.dp)
                    .clip(CircleShape)
                    .semantics {
                        role = Role.Button
                        contentDescription = menuCd
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true, radius = 36.dp),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onMenuClick()
                        }
                    )
                    .testTag("ipod_wheel_menu"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "MENU",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    color = labelTint
                )
            }

            // LEFT: PREVIOUS
            val prevCd = stringResource(R.string.cd_skip_previous)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 6.dp)
                    .size(56.dp)
                    .clip(CircleShape)
                    .semantics {
                        role = Role.Button
                        contentDescription = prevCd
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true, radius = 28.dp),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPreviousClick()
                        }
                    )
                    .testTag("ipod_wheel_prev"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.FastRewind,
                    contentDescription = null,
                    tint = labelTint,
                    modifier = Modifier.size(22.dp)
                )
            }

            // RIGHT: NEXT
            val nextCd = stringResource(R.string.cd_skip_next)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp)
                    .size(56.dp)
                    .clip(CircleShape)
                    .semantics {
                        role = Role.Button
                        contentDescription = nextCd
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true, radius = 28.dp),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onNextClick()
                        }
                    )
                    .testTag("ipod_wheel_next"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.FastForward,
                    contentDescription = null,
                    tint = labelTint,
                    modifier = Modifier.size(22.dp)
                )
            }

            // BOTTOM: PLAY / PAUSE
            val playPauseCd = stringResource(R.string.cd_play_pause)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp)
                    .size(width = 88.dp, height = 52.dp)
                    .clip(CircleShape)
                    .semantics {
                        role = Role.Button
                        contentDescription = playPauseCd
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true, radius = 32.dp),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPlayPauseClick()
                        }
                    )
                    .testTag("ipod_wheel_play_pause"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = labelTint,
                    modifier = Modifier.size(22.dp)
                )
            }

            // CENTER: METALLIC SELECT BUTTON
            val selectCd = stringResource(R.string.cd_ipod_select)
            Box(
                modifier = Modifier
                    .size(centerDiameter)
                    .shadow(elevation = 3.dp, shape = CircleShape)
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(centerTop, centerBottom)))
                    .semantics {
                        role = Role.Button
                        contentDescription = selectCd
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSelectClick()
                        }
                    )
                    .testTag("ipod_wheel_select"),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        color = wheelBorder,
                        radius = size.minDimension / 2f - 1.dp.toPx(),
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
            }
        }
    }
}
