package com.example.ui.screens.wmp

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.example.R
import com.example.data.local.WmpAeroColor
import com.example.data.repository.RepeatMode
import com.example.playback.PlaybackUiState
import com.example.ui.components.CadenceArtwork
import com.example.ui.components.formatDuration
import com.example.ui.theme.OpenSansFamily
import com.example.ui.theme.SplineSansMonoFamily

/**
 * Exact Windows 7 aero.msstyles & Windows Media Player 12 color & optical tokens.
 */
internal object Win7Tokens {
    // Explorer Command Bar (Explorer & Shell > Rebar > Band)
    val CommandBarTop = Color(0xFFF3F7FC)
    val CommandBarMid1 = Color(0xFFE7EFF9)
    val CommandBarMid2 = Color(0xFFDBE6F4)
    val CommandBarBottom = Color(0xFFEBF2FA)
    val CommandBarBorder = Color(0xFFB4C4D8)

    // Explorer ListView Selection Highlight (exact aero.msstyles sky-glass pill)
    val SelectTop = Color(0xFFEDF5FF)
    val SelectMidTop = Color(0xFFDCEBFC)
    val SelectMidBottom = Color(0xFFCDE2FC)
    val SelectBottom = Color(0xFFDCEDFD)
    val SelectBorder = Color(0xFF7DA2CE)
    val SelectBorderFocused = Color(0xFF3C7FB1)

    // Explorer ListView Hover / Hot-Track Highlight
    val HoverTop = Color(0xFFFAFDFE)
    val HoverBottom = Color(0xFFEAF3FE)
    val HoverBorder = Color(0xFFB8D6FB)

    // Standard Windows 7 PushButton (exact aero.msstyles / 7.css)
    val BtnDefaultBorder = Color(0xFF707070)
    val BtnDefaultTop = Color(0xFFF2F2F2)
    val BtnDefaultMid1 = Color(0xFFEBEBEB)
    val BtnDefaultMid2 = Color(0xFFDDDDDD)
    val BtnDefaultBottom = Color(0xFFCFCFCF)

    val BtnHoverBorder = Color(0xFF3C7FB1)
    val BtnHoverTop = Color(0xFFEAF6FD)
    val BtnHoverMid1 = Color(0xFFD9F0FC)
    val BtnHoverMid2 = Color(0xFFBEE6FD)
    val BtnHoverBottom = Color(0xFFA7D9F5)

    val BtnPressedBorder = Color(0xFF2C628B)
    val BtnPressedTop = Color(0xFFE5F4FC)
    val BtnPressedMid1 = Color(0xFFC4E5F6)
    val BtnPressedMid2 = Color(0xFF98D1EF)
    val BtnPressedBottom = Color(0xFF68B3DB)

    // Control Panel & Explorer Typography
    val ControlPanelHeading = Color(0xFF003399)
    val TextPrimary = Color(0xFF1E395B)
    val TextBody = Color(0xFF1A1A1A)
    val TextSecondary = Color(0xFF5A6D82)
    val DividerLight = Color(0xFFD9E3EE)
}

@Immutable
internal data class WmpAeroPalette(
    val glass: Color,
    val deep: Color,
    val glow: Color,
    val selectionFillTop: Color = Win7Tokens.SelectTop,
    val selectionFillBottom: Color = Win7Tokens.SelectMidBottom,
    val selectionBorder: Color = Win7Tokens.SelectBorder
)

@Composable
internal fun rememberAnimatedAeroPalette(aeroColor: WmpAeroColor): WmpAeroPalette {
    val spec = tween<Color>(durationMillis = 360)
    val glass by animateColorAsState(Color(aeroColor.glassHex), spec, label = "aero_glass")
    val deep by animateColorAsState(Color(aeroColor.deepHex), spec, label = "aero_deep")
    val glow by animateColorAsState(Color(aeroColor.glowHex), spec, label = "aero_glow")
    return WmpAeroPalette(
        glass = glass,
        deep = deep,
        glow = glow
    )
}

internal val WmpAeroGlassTextShadow = Shadow(
    color = Color(0xCC000000),
    offset = Offset(0f, 1.2f),
    blurRadius = 3.5f
)

/**
 * Shared live backdrop holder capturing everything rendered behind the floating Aero Glass
 * chrome into a GPU GraphicsLayer so top & bottom glass panes perform true live RenderEffect blur.
 */
@Stable
internal class WmpAeroBackdropState(
    val graphicsLayer: GraphicsLayer
) {
    var rootOffset by mutableStateOf(Offset.Zero)
}

@Composable
internal fun rememberAeroBackdropState(): WmpAeroBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { WmpAeroBackdropState(layer) }
}

internal fun Modifier.recordAeroBackdrop(backdropState: WmpAeroBackdropState): Modifier = this
    .onGloballyPositioned { coords ->
        val pos = coords.positionInRoot()
        if (backdropState.rootOffset != pos) {
            backdropState.rootOffset = pos
        }
    }
    .drawWithContent {
        backdropState.graphicsLayer.record {
            this@drawWithContent.drawContent()
        }
        drawLayer(backdropState.graphicsLayer)
    }

/**
 * Helper drawing an authentic Windows 7 dual-line beveled rounded rectangle:
 * 1px crisp outer border + 1px inner translucent white light bevel inside the edge.
 */
internal fun DrawScope.drawWin7BevelBorder(
    outerColor: Color,
    innerHighlightColor: Color,
    cornerRadiusPx: Float,
    strokePx: Float = 1.dp.toPx()
) {
    // Inner 1px luminous bevel just inside the outer edge
    val innerInset = strokePx * 1.5f
    val innerRadius = (cornerRadiusPx - strokePx).coerceAtLeast(0f)
    if (size.width > innerInset * 2f && size.height > innerInset * 2f) {
        drawRoundRect(
            brush = Brush.verticalGradient(
                0f to innerHighlightColor,
                0.5f to innerHighlightColor.copy(alpha = innerHighlightColor.alpha * 0.65f),
                1f to innerHighlightColor.copy(alpha = innerHighlightColor.alpha * 0.45f)
            ),
            topLeft = Offset(innerInset, innerInset),
            size = Size(size.width - innerInset * 2f, size.height - innerInset * 2f),
            cornerRadius = CornerRadius(innerRadius),
            style = Stroke(width = strokePx)
        )
    }

    // Outer 1px crisp frame border
    drawRoundRect(
        color = outerColor,
        topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
        size = Size(
            (size.width - strokePx).coerceAtLeast(0f),
            (size.height - strokePx).coerceAtLeast(0f)
        ),
        cornerRadius = CornerRadius(cornerRadiusPx),
        style = Stroke(width = strokePx)
    )
}

/**
 * Authentic Windows 7 DWM Aero Glass Frame:
 * 1. Live GPU backdrop blur (`RenderEffect.createBlurEffect` + 165% saturation boost on API 31+)
 *    refracting scrolling content & album art underneath.
 * 2. Smooth light-to-dark semi-transparent Windows 7 theme tint (no harsh abrupt stripes).
 * 3. Subtle natural DWM upper glass meniscus highlight and broad soft glass sheen.
 * 4. Crisp 1px outer dark + 1px inner white DWM seam hairlines where glass meets client area.
 */
@Composable
internal fun WmpAeroGlassSurface(
    backdropState: WmpAeroBackdropState,
    palette: WmpAeroPalette,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    cornerRadius: Dp = 0.dp,
    tintAlpha: Float = 0.44f,
    blurRadius: Dp = 16.dp,
    saturation: Float = 1.65f,
    elevation: Dp = 8.dp,
    drawTopOuterEdge: Boolean = true,
    drawBottomOuterEdge: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val blurRadiusPx = with(density) { blurRadius.toPx() }
    var surfaceOffset by remember { mutableStateOf(Offset.Zero) }

    val blurRenderEffect = remember(blurRadiusPx, saturation) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurRadiusPx > 0.5f) {
            runCatching {
                val blur = RenderEffect.createBlurEffect(
                    blurRadiusPx,
                    blurRadiusPx,
                    Shader.TileMode.CLAMP
                )
                val satMatrix = ColorMatrix().apply { setSaturation(saturation) }
                val satEffect = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(satMatrix))
                RenderEffect.createChainEffect(satEffect, blur).asComposeRenderEffect()
            }.getOrNull()
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .shadow(elevation = elevation, shape = shape, clip = false)
            .clip(shape)
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                if (surfaceOffset != pos) {
                    surfaceOffset = pos
                }
            }
    ) {
        // Layer 1: Real hardware-blurred & saturated live backdrop
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    if (blurRenderEffect != null) {
                        renderEffect = blurRenderEffect
                        clip = true
                    }
                }
                .drawBehind {
                    val layer = backdropState.graphicsLayer
                    if (layer.size.width > 0 && layer.size.height > 0) {
                        val dx = surfaceOffset.x - backdropState.rootOffset.x
                        val dy = surfaceOffset.y - backdropState.rootOffset.y
                        withTransform({
                            translate(left = -dx, top = -dy)
                        }) {
                            drawLayer(layer)
                        }
                    }
                }
        )

        // Layer 2: Authentic DWM Aero Glass optical color balance (cached brushes, zero per-frame allocs)
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawWithCache {
                    val clampedAlpha = tintAlpha.coerceIn(0.36f, 0.56f)
                    val glassTintBrush = Brush.verticalGradient(
                        0f to palette.glow.copy(alpha = (clampedAlpha * 0.72f).coerceIn(0.26f, 0.42f)),
                        0.35f to palette.glass.copy(alpha = clampedAlpha),
                        0.75f to palette.deep.copy(alpha = (clampedAlpha * 1.08f).coerceIn(0.40f, 0.56f)),
                        1f to palette.deep.copy(alpha = (clampedAlpha * 1.18f).coerceIn(0.44f, 0.60f))
                    )
                    val opticalLightingBrush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.24f),
                        0.28f to Color.White.copy(alpha = 0.09f),
                        0.65f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.14f)
                    )
                    val reflectionBrush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.08f),
                            Color.Transparent,
                            Color.White.copy(alpha = 0.06f),
                            Color.Transparent
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width * 0.92f, size.height * 1.1f)
                    )
                    val strokePx = 1.dp.toPx()
                    val radiusPx = cornerRadius.toPx()
                    val outerDark = Color.Black.copy(alpha = 0.44f)
                    val outerBevelDark = Color.Black.copy(alpha = 0.42f)
                    val innerTopWhite = Color.White.copy(alpha = 0.68f)
                    val innerBevelWhite = Color.White.copy(alpha = 0.62f)
                    val innerBottomWhite = Color.White.copy(alpha = 0.50f)

                    onDrawBehind {
                        drawRect(brush = glassTintBrush)
                        drawRect(brush = opticalLightingBrush)
                        drawRect(brush = reflectionBrush)

                        if (radiusPx > 0.5f) {
                            drawWin7BevelBorder(
                                outerColor = outerBevelDark,
                                innerHighlightColor = innerBevelWhite,
                                cornerRadiusPx = radiusPx,
                                strokePx = strokePx
                            )
                        } else {
                            if (drawTopOuterEdge) {
                                drawLine(
                                    color = outerDark,
                                    start = Offset(0f, strokePx * 0.5f),
                                    end = Offset(size.width, strokePx * 0.5f),
                                    strokeWidth = strokePx
                                )
                                drawLine(
                                    color = innerTopWhite,
                                    start = Offset(0f, strokePx * 1.5f),
                                    end = Offset(size.width, strokePx * 1.5f),
                                    strokeWidth = strokePx
                                )
                            }
                            if (drawBottomOuterEdge) {
                                drawLine(
                                    color = innerBottomWhite,
                                    start = Offset(0f, size.height - strokePx * 1.5f),
                                    end = Offset(size.width, size.height - strokePx * 1.5f),
                                    strokeWidth = strokePx
                                )
                                drawLine(
                                    color = outerDark,
                                    start = Offset(0f, size.height - strokePx * 0.5f),
                                    end = Offset(size.width, size.height - strokePx * 0.5f),
                                    strokeWidth = strokePx
                                )
                            }
                        }
                    }
                }
        )

        // Layer 3: Foreground chrome controls
        content()
    }
}

/**
 * Iconic Windows 7 Explorer / Windows Media Player 12 Pale-Ice Command Bar
 * (`Explorer & Shell > Rebar > Band`) sitting seamlessly beneath the Aero Glass Title/Address Bar.
 */
@Composable
internal fun WmpExplorerCommandBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                // Exact Windows 7 Command Bar pale-ice gradient
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Win7Tokens.CommandBarTop,
                        0.45f to Win7Tokens.CommandBarMid1,
                        0.50f to Win7Tokens.CommandBarMid2,
                        1f to Win7Tokens.CommandBarBottom
                    )
                )
                val strokePx = 1.dp.toPx()
                // Crisp top inner white highlight line
                drawLine(
                    color = Color.White.copy(alpha = 0.85f),
                    start = Offset(0f, strokePx * 0.5f),
                    end = Offset(size.width, strokePx * 0.5f),
                    strokeWidth = strokePx
                )
                // Crisp bottom steel-blue hairline divider
                drawLine(
                    color = Win7Tokens.CommandBarBorder,
                    start = Offset(0f, size.height - strokePx * 0.5f),
                    end = Offset(size.width, size.height - strokePx * 0.5f),
                    strokeWidth = strokePx
                )
            },
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/**
 * Exact Windows 7 Explorer Command Bar Button (e.g. "Albums", "Artists", "All music", "Shuffle all"):
 * Borderless clean navy text when idle; smoothly illuminates (220ms Aero glow physics) on
 * selected, hover, or press into a crisp sky-glass beveled rectangle with 1px inner white rim.
 */
@Composable
internal fun WmpCommandBarButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()

    val glowAlpha by animateFloatAsState(
        targetValue = when {
            isPressed -> 1f
            selected -> 0.92f
            isHovered -> 0.72f
            else -> 0f
        },
        animationSpec = tween(durationMillis = if (isPressed) 80 else 220),
        label = "cmd_bar_glow"
    )
    val shape = RoundedCornerShape(3.dp)

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .hoverable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 32.dp)
                .clip(shape)
                .drawBehind {
                    if (glowAlpha > 0.01f) {
                        val cornerPx = 3.dp.toPx()
                        val strokePx = 1.dp.toPx()
                        val fillBrush = if (isPressed) {
                            Brush.verticalGradient(
                                0f to Win7Tokens.BtnPressedTop.copy(alpha = glowAlpha),
                                0.48f to Win7Tokens.BtnPressedMid1.copy(alpha = glowAlpha),
                                0.52f to Win7Tokens.BtnPressedMid2.copy(alpha = glowAlpha),
                                1f to Win7Tokens.BtnPressedBottom.copy(alpha = glowAlpha)
                            )
                        } else {
                            Brush.verticalGradient(
                                0f to Win7Tokens.SelectTop.copy(alpha = glowAlpha),
                                0.46f to Win7Tokens.SelectMidTop.copy(alpha = glowAlpha),
                                0.52f to Win7Tokens.SelectMidBottom.copy(alpha = glowAlpha),
                                1f to Win7Tokens.SelectBottom.copy(alpha = glowAlpha)
                            )
                        }
                        drawRoundRect(brush = fillBrush, cornerRadius = CornerRadius(cornerPx))

                        if (isPressed) {
                            // Subtle top inset press shadow
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.16f),
                                    0.35f to Color.Transparent
                                ),
                                cornerRadius = CornerRadius(cornerPx)
                            )
                        }

                        drawWin7BevelBorder(
                            outerColor = (if (isPressed) Win7Tokens.BtnPressedBorder else Win7Tokens.SelectBorder)
                                .copy(alpha = glowAlpha),
                            innerHighlightColor = Color.White.copy(alpha = 0.85f * glowAlpha),
                            cornerRadiusPx = cornerPx,
                            strokePx = strokePx
                        )
                    }
                }
                .padding(horizontal = 11.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.offset(y = if (isPressed) 0.75.dp else 0.dp)
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = Win7Tokens.TextPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Text(
                    text = label,
                    fontFamily = OpenSansFamily,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = Win7Tokens.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Luminous Frutiger Aero / Windows 7 desktop aurora backdrop rendered beneath the app
 * so translucent Aero Glass panes smoothly refract the active theme colors.
 */
@Composable
internal fun WmpFrutigerAeroBackdrop(
    palette: WmpAeroPalette,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                0f to palette.deep,
                0.42f to palette.glass,
                0.78f to palette.deep.copy(alpha = 0.94f),
                1f to Color(0xFF0A1422)
            )
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    palette.glow.copy(alpha = 0.65f),
                    palette.glass.copy(alpha = 0.26f),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.82f, size.height * 0.14f),
                radius = size.maxDimension * 0.54f
            ),
            radius = size.maxDimension * 0.54f,
            center = Offset(size.width * 0.82f, size.height * 0.14f)
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.28f),
                    palette.glow.copy(alpha = 0.20f),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.18f, size.height * 0.86f),
                radius = size.maxDimension * 0.46f
            ),
            radius = size.maxDimension * 0.46f,
            center = Offset(size.width * 0.18f, size.height * 0.86f)
        )
    }
}

/**
 * Authentic Windows 7 Explorer / WMP 12 glossy cobalt-sapphire Back & Forward orb button:
 * Exact 3-layer glass sphere (dark metallic outer ring, bright white inner glass bevel,
 * smooth light-to-dark sapphire dome + glossy upper specular reflection + cyan bottom caustic,
 * plus crisp 1px dark glyph shadow and authentic tactile press depression).
 */
@Composable
internal fun WmpAeroNavOrb(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    palette: WmpAeroPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val activeBoost by animateFloatAsState(
        targetValue = if (!enabled) 0f else if (isPressed) 1f else if (isHovered) 0.72f else 0f,
        animationSpec = tween(durationMillis = if (isPressed) 70 else 220),
        label = "nav_orb_active"
    )

    IconButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier.hoverable(interactionSource)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .drawBehind {
                    val alphaMul = if (enabled) 1f else 0.34f
                    val radius = size.minDimension / 2f
                    val strokePx = 1.dp.toPx()

                    // 1. Deep jewel sapphire-cobalt body (darkens slightly on press)
                    drawCircle(
                        brush = if (isPressed) {
                            Brush.verticalGradient(
                                0f to Color(0xFF4F9BE8).copy(alpha = 0.96f * alphaMul),
                                0.45f to Color(0xFF1A5CB5).copy(alpha = 0.98f * alphaMul),
                                1f to Color(0xFF3DAEF5).copy(alpha = 0.96f * alphaMul)
                            )
                        } else {
                            Brush.verticalGradient(
                                0f to Color(0xFF9AD8FF).copy(alpha = 0.96f * alphaMul),
                                0.42f to Color(0xFF3E94EC).copy(alpha = 0.96f * alphaMul),
                                0.54f to Color(0xFF1152AD).copy(alpha = 0.98f * alphaMul),
                                0.86f to Color(0xFF1B76DC).copy(alpha = 0.96f * alphaMul),
                                1f to Color(0xFF72E8FF).copy(alpha = (0.94f + 0.06f * activeBoost) * alphaMul)
                            )
                        }
                    )

                    // 2. Smooth curved glass dome specular sheen (upper hemisphere)
                    if (!isPressed) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = (0.64f + 0.14f * activeBoost) * alphaMul),
                                    Color.White.copy(alpha = 0.18f * alphaMul),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.5f, size.height * 0.14f),
                                radius = size.minDimension * 0.54f
                            )
                        )
                    }

                    // 3. Lower refractive cyan caustic glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF88F5FF).copy(alpha = (0.34f + 0.48f * activeBoost) * alphaMul),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.90f),
                            radius = size.minDimension * 0.46f
                        )
                    )

                    // 4. Inner 1px bright glass rim highlight
                    drawCircle(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.88f * alphaMul),
                            0.5f to Color.White.copy(alpha = 0.42f * alphaMul),
                            1f to Color(0xFFA2F2FF).copy(alpha = 0.78f * alphaMul)
                        ),
                        radius = (radius - strokePx * 1.5f).coerceAtLeast(1f),
                        style = Stroke(width = strokePx)
                    )

                    // 5. Crisp dark steel-navy outer ring (authentic Win7 orb framing)
                    drawCircle(
                        color = Color(0xFF10315E).copy(alpha = 0.78f * alphaMul),
                        radius = radius - strokePx * 0.5f,
                        style = Stroke(width = strokePx)
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            // Crisp 1px glyph drop shadow behind white arrow
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color(0xAA041E42).copy(alpha = if (enabled) 0.70f else 0.25f),
                modifier = Modifier
                    .offset(y = if (isPressed) 1.5.dp else 1.dp)
                    .size(17.dp)
            )
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White.copy(alpha = if (enabled) 1f else 0.55f),
                modifier = Modifier
                    .offset(y = if (isPressed) 0.5.dp else 0.dp)
                    .size(17.dp)
            )
        }
    }
}

/**
 * Authentic Windows 7 Aero Glass round/rounded icon button (used for Settings orb and visualizer arrows):
 * Outer dark glass ring, inner bright white bevel, smooth glossy glass sphere lighting,
 * 220ms Aero hover/active cyan glow physics, and glyph drop shadow.
 */
@Composable
internal fun WmpAeroGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    palette: WmpAeroPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isCircular: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val activeBoost by animateFloatAsState(
        targetValue = when {
            isPressed -> 1f
            active -> 0.88f
            isHovered -> 0.65f
            else -> 0f
        },
        animationSpec = tween(durationMillis = if (isPressed) 70 else 220),
        label = "aero_icon_btn_active"
    )
    val shape = if (isCircular) CircleShape else RoundedCornerShape(4.dp)

    IconButton(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier.hoverable(interactionSource)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(shape)
                .drawBehind {
                    val strokePx = 1.dp.toPx()
                    val brush = if (isPressed) {
                        Brush.verticalGradient(
                            0f to palette.deep.copy(alpha = 0.88f),
                            0.55f to palette.glass.copy(alpha = 0.78f),
                            1f to palette.glow.copy(alpha = 0.72f)
                        )
                    } else {
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.58f + 0.14f * activeBoost),
                            0.42f to palette.glow.copy(alpha = 0.42f + 0.22f * activeBoost),
                            0.54f to palette.deep.copy(alpha = 0.78f + 0.14f * activeBoost),
                            0.88f to palette.glass.copy(alpha = 0.68f + 0.18f * activeBoost),
                            1f to palette.glow.copy(alpha = 0.62f + 0.18f * activeBoost)
                        )
                    }

                    if (isCircular) {
                        val radius = size.minDimension / 2f
                        drawCircle(brush = brush)
                        if (!isPressed) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.54f + 0.14f * activeBoost),
                                        Color.White.copy(alpha = 0.12f),
                                        Color.Transparent
                                    ),
                                    center = Offset(size.width * 0.5f, size.height * 0.14f),
                                    radius = size.minDimension * 0.54f
                                )
                            )
                        }
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    palette.glow.copy(alpha = 0.30f + 0.48f * activeBoost),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.5f, size.height * 0.90f),
                                radius = size.minDimension * 0.48f
                            )
                        )
                        // Inner bright rim
                        drawCircle(
                            brush = Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.88f),
                                0.5f to Color.White.copy(alpha = 0.42f + 0.22f * activeBoost),
                                1f to Color.White.copy(alpha = 0.76f)
                            ),
                            radius = (radius - strokePx * 1.5f).coerceAtLeast(1f),
                            style = Stroke(width = strokePx)
                        )
                        // Outer crisp dark rim
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.48f),
                            radius = radius - strokePx * 0.5f,
                            style = Stroke(width = strokePx)
                        )
                    } else {
                        val cornerPx = 4.dp.toPx()
                        drawRoundRect(brush = brush, cornerRadius = CornerRadius(cornerPx))
                        drawWin7BevelBorder(
                            outerColor = Color.Black.copy(alpha = 0.46f),
                            innerHighlightColor = Color.White.copy(alpha = 0.76f),
                            cornerRadiusPx = cornerPx,
                            strokePx = strokePx
                        )
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color(0xAA000000),
                modifier = Modifier
                    .offset(y = if (isPressed) 1.5.dp else 1.dp)
                    .size(17.dp)
            )
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier
                    .offset(y = if (isPressed) 0.5.dp else 0.dp)
                    .size(17.dp)
            )
        }
    }
}

/**
 * Exact Windows 7 PushButton (`aero.msstyles` `BUTTON` / `7.css` spec) & WMP Glass Tab Button:
 * - On light Control Panel / Library detail surfaces: authentic `3.dp` corner radius,
 *   exact `#707070` / `#3C7FB1` / `#2C628B` outer border + 1px inner white bevel,
 *   exact silver-glass default (`#F2F2F2 -> #EBEBEB -> #DDDDDD -> #CFCFCF`),
 *   Aero blue hot/selected (`#EAF6FD -> #D9F0FC -> #BEE6FD -> #A7D9F5`),
 *   sunken pressed state with top inset shadow and 0.75dp downward click physics!
 * - On dark/glass chrome (Now Playing & Visualizer bars): shiny dark-tinted Aero glass pill
 *   with dual outer-dark / inner-white bevel and smooth `220ms` cyan illumination.
 */
@Composable
internal fun WmpAeroGlossyButton(
    label: String,
    selected: Boolean,
    palette: WmpAeroPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    minHeight: Dp = 48.dp,
    onGlassChrome: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val hoverProgress by animateFloatAsState(
        targetValue = when {
            isPressed -> 1f
            selected -> 1f
            isHovered -> 0.85f
            else -> 0f
        },
        animationSpec = tween(durationMillis = if (isPressed) 70 else 240),
        label = "win7_btn_hover"
    )
    val cornerDp = if (onGlassChrome) 4.dp else 3.dp
    val shape = RoundedCornerShape(cornerDp)
    val textColor = if (onGlassChrome) Color.White else Win7Tokens.TextBody
    val textShadow = if (onGlassChrome) WmpAeroGlassTextShadow else null

    Box(
        modifier = modifier
            .heightIn(min = minHeight)
            .hoverable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = if (onGlassChrome) 6.dp else 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = if (onGlassChrome) 34.dp else 36.dp)
                .clip(shape)
                .drawBehind {
                    val cornerPx = cornerDp.toPx()
                    val strokePx = 1.dp.toPx()

                    if (onGlassChrome) {
                        val fillBrush = when {
                            isPressed -> Brush.verticalGradient(
                                0f to palette.deep.copy(alpha = 0.86f),
                                0.55f to palette.glass.copy(alpha = 0.76f),
                                1f to palette.glow.copy(alpha = 0.64f)
                            )
                            selected -> Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.50f),
                                0.42f to palette.glow.copy(alpha = 0.44f),
                                0.52f to palette.deep.copy(alpha = 0.78f),
                                0.88f to palette.glass.copy(alpha = 0.68f),
                                1f to palette.glow.copy(alpha = 0.58f)
                            )
                            else -> Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.28f + 0.18f * hoverProgress),
                                0.44f to Color.White.copy(alpha = 0.12f + 0.10f * hoverProgress),
                                0.54f to Color.Black.copy(alpha = 0.26f),
                                1f to palette.glass.copy(alpha = 0.20f + 0.26f * hoverProgress)
                            )
                        }
                        drawRoundRect(brush = fillBrush, cornerRadius = CornerRadius(cornerPx))

                        if (!isPressed) {
                            drawRoundRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = if (selected) 0.32f else (0.16f + 0.14f * hoverProgress)),
                                        Color.Transparent
                                    ),
                                    center = Offset(size.width * 0.5f, size.height * 0.10f),
                                    radius = size.width * 0.60f
                                ),
                                cornerRadius = CornerRadius(cornerPx)
                            )
                        }

                        drawWin7BevelBorder(
                            outerColor = Color.Black.copy(alpha = if (selected) 0.56f else 0.42f),
                            innerHighlightColor = Color.White.copy(
                                alpha = if (selected) 0.80f else (0.42f + 0.30f * hoverProgress)
                            ),
                            cornerRadiusPx = cornerPx,
                            strokePx = strokePx
                        )
                    } else {
                        // Exact Windows 7 aero.msstyles PushButton gradient & border physics
                        val baseBrush = Brush.verticalGradient(
                            0f to Win7Tokens.BtnDefaultTop,
                            0.44f to Win7Tokens.BtnDefaultMid1,
                            0.48f to Win7Tokens.BtnDefaultMid2,
                            1f to Win7Tokens.BtnDefaultBottom
                        )
                        drawRoundRect(brush = baseBrush, cornerRadius = CornerRadius(cornerPx))

                        if (isPressed) {
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    0f to Win7Tokens.BtnPressedTop,
                                    0.44f to Win7Tokens.BtnPressedMid1,
                                    0.48f to Win7Tokens.BtnPressedMid2,
                                    1f to Win7Tokens.BtnPressedBottom
                                ),
                                cornerRadius = CornerRadius(cornerPx)
                            )
                            // Authentic sunken top inner shadow on press
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.20f),
                                    0.32f to Color.Transparent
                                ),
                                cornerRadius = CornerRadius(cornerPx)
                            )
                        } else if (hoverProgress > 0.01f) {
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    0f to Win7Tokens.BtnHoverTop.copy(alpha = hoverProgress),
                                    0.44f to Win7Tokens.BtnHoverMid1.copy(alpha = hoverProgress),
                                    0.48f to Win7Tokens.BtnHoverMid2.copy(alpha = hoverProgress),
                                    1f to Win7Tokens.BtnHoverBottom.copy(alpha = hoverProgress)
                                ),
                                cornerRadius = CornerRadius(cornerPx)
                            )
                            // Subtle cyan bottom inner glow on Windows 7 default/hovered buttons
                            drawRoundRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFF8BE2FF).copy(alpha = 0.32f * hoverProgress),
                                        Color.Transparent
                                    ),
                                    center = Offset(size.width * 0.5f, size.height),
                                    radius = size.width * 0.65f
                                ),
                                cornerRadius = CornerRadius(cornerPx)
                            )
                        }

                        val outerBorder = when {
                            isPressed -> Win7Tokens.BtnPressedBorder
                            hoverProgress > 0.5f -> Win7Tokens.BtnHoverBorder
                            else -> Win7Tokens.BtnDefaultBorder
                        }
                        drawWin7BevelBorder(
                            outerColor = outerBorder,
                            innerHighlightColor = if (isPressed) {
                                Color(0xFF9ACCE8).copy(alpha = 0.55f)
                            } else {
                                Color.White.copy(alpha = 0.88f)
                            },
                            cornerRadiusPx = cornerPx,
                            strokePx = strokePx
                        )
                    }
                }
                .padding(horizontal = 13.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.offset(y = if (isPressed) 0.75.dp else 0.dp)
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = textColor,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Text(
                    text = label,
                    style = TextStyle(
                        fontFamily = OpenSansFamily,
                        fontSize = 13.sp,
                        fontWeight = if (selected && onGlassChrome) FontWeight.SemiBold else FontWeight.Medium,
                        color = textColor,
                        shadow = textShadow
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Windows Media Player 12 Live-Blurred Translucent Aero Glass Transport Dock:
 * - On Library / Detail / Settings pages: compact single row with tappable album art + song title/artist
 *   on the left and the enlarged joined Winged Play/Previous/Next cluster on the right.
 * - On Now Playing: hides artwork and song metadata (already displayed in the main stage) and embeds
 *   the recessed glass progress bar, elapsed/remaining track progress, Shuffle, enlarged joined
 *   Winged Play/Previous/Next cluster, and Repeat directly inside the Aero Glass footer.
 */
@Composable
internal fun WmpTransportDock(
    backdropState: WmpAeroBackdropState,
    playbackState: PlaybackUiState,
    palette: WmpAeroPalette,
    imageLoader: ImageLoader,
    isNowPlaying: Boolean,
    onSeekTo: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playbackState.currentTrack
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    val displayFraction = if (isScrubbing) scrubFraction else playbackState.progressFraction
    val displayPosMs = if (isScrubbing && playbackState.durationMs > 0L) {
        (scrubFraction * playbackState.durationMs).toLong()
    } else {
        playbackState.positionMs
    }
    val remainingMs = (playbackState.durationMs - displayPosMs).coerceAtLeast(0L)

    val titleInteractionSource = remember { MutableInteractionSource() }
    val isTitlePressed by titleInteractionSource.collectIsPressedAsState()
    val isTitleHovered by titleInteractionSource.collectIsHoveredAsState()

    WmpAeroGlassSurface(
        backdropState = backdropState,
        palette = palette,
        tintAlpha = 0.48f,
        blurRadius = 16.dp,
        saturation = 1.65f,
        elevation = 10.dp,
        drawTopOuterEdge = true,
        drawBottomOuterEdge = false,
        modifier = modifier
            .fillMaxWidth()
            .testTag("wmp_transport_dock")
    ) {
        if (isNowPlaying) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                WmpAeroProgressBar(
                    progress = displayFraction.coerceIn(0f, 1f),
                    enabled = track != null && playbackState.durationMs > 0L,
                    isScrubbing = isScrubbing,
                    palette = palette,
                    onScrubStartOrMove = { fraction ->
                        isScrubbing = true
                        scrubFraction = fraction
                    },
                    onScrubCommit = { fraction ->
                        if (playbackState.durationMs > 0L) {
                            onSeekTo((fraction * playbackState.durationMs).toLong())
                        }
                        isScrubbing = false
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wmp_dock_scrubber")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDuration(displayPosMs),
                        style = TextStyle(
                            fontFamily = SplineSansMonoFamily,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.94f),
                            shadow = WmpAeroGlassTextShadow
                        )
                    )
                    Text(
                        text = if (playbackState.durationMs > 0L) {
                            "-${formatDuration(remainingMs)} / ${formatDuration(playbackState.durationMs)}"
                        } else {
                            "0:00"
                        },
                        style = TextStyle(
                            fontFamily = SplineSansMonoFamily,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.86f),
                            shadow = WmpAeroGlassTextShadow
                        )
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 2.dp)
                ) {
                    IconButton(
                        onClick = onToggleShuffle,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .testTag("wmp_dock_shuffle")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shuffle,
                            contentDescription = stringResource(R.string.cd_shuffle),
                            tint = if (playbackState.shuffleEnabled) Color(0xFF7BF5FF) else Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    WmpJoinedTransportCluster(
                        isPlaying = playbackState.isPlaying,
                        palette = palette,
                        largeMode = true,
                        onSkipPrevious = onSkipPrevious,
                        onTogglePlayPause = onTogglePlayPause,
                        onSkipNext = onSkipNext,
                        modifier = Modifier.align(Alignment.Center)
                    )

                    IconButton(
                        onClick = onCycleRepeat,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .testTag("wmp_dock_repeat")
                    ) {
                        Icon(
                            imageVector = if (playbackState.repeatMode == RepeatMode.ONE) {
                                Icons.Outlined.RepeatOne
                            } else {
                                Icons.Outlined.Repeat
                            },
                            contentDescription = stringResource(R.string.cd_repeat),
                            tint = if (playbackState.repeatMode != RepeatMode.OFF) Color(0xFF7BF5FF) else Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .hoverable(titleInteractionSource)
                        .drawBehind {
                            if (track != null && (isTitlePressed || isTitleHovered)) {
                                drawRoundRect(
                                    color = Color.White.copy(alpha = if (isTitlePressed) 0.22f else 0.12f),
                                    cornerRadius = CornerRadius(4.dp.toPx())
                                )
                            }
                        }
                        .clickable(
                            enabled = track != null,
                            interactionSource = titleInteractionSource,
                            indication = null,
                            onClick = onOpenNowPlaying
                        )
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .testTag("wmp_dock_track_title"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (track != null) {
                        val artShape = RoundedCornerShape(4.dp)
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .shadow(4.dp, artShape)
                                .clip(artShape)
                                .border(1.dp, Color.White.copy(alpha = 0.78f), artShape)
                                .testTag("wmp_dock_album_art")
                        ) {
                            CadenceArtwork(
                                artworkUrl = track.artworkUrl,
                                contentDescription = "${track.album} album art",
                                imageLoader = imageLoader,
                                modifier = Modifier.fillMaxSize(),
                                shape = artShape,
                                fallbackLabel = track.album
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = TextStyle(
                                    fontFamily = OpenSansFamily,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    shadow = WmpAeroGlassTextShadow
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.artist,
                                style = TextStyle(
                                    fontFamily = OpenSansFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = Color.White.copy(alpha = 0.88f),
                                    shadow = WmpAeroGlassTextShadow
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Text(
                            text = "Ready",
                            style = TextStyle(
                                fontFamily = OpenSansFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                shadow = WmpAeroGlassTextShadow
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                WmpJoinedTransportCluster(
                    isPlaying = playbackState.isPlaying,
                    palette = palette,
                    largeMode = false,
                    onSkipPrevious = onSkipPrevious,
                    onTogglePlayPause = onTogglePlayPause,
                    onSkipNext = onSkipNext
                )
            }
        }
    }
}

/**
 * Enlarged iconic WMP 12 Joined Winged Play Cluster: unified glass capsule cradle + center protruding 3D Play Orb.
 */
@Composable
private fun WmpJoinedTransportCluster(
    isPlaying: Boolean,
    palette: WmpAeroPalette,
    largeMode: Boolean,
    onSkipPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val capsuleWidth = if (largeMode) 178.dp else 156.dp
    val capsuleHeight = if (largeMode) 44.dp else 40.dp
    val playOrbSize = if (largeMode) 64.dp else 56.dp
    val playIconSize = if (largeMode) 34.dp else 30.dp
    val wingTouchWidth = if (largeMode) 56.dp else 50.dp
    val wingVisualWidth = if (largeMode) 54.dp else 48.dp
    val wingVisualHeight = if (largeMode) 42.dp else 38.dp
    val wingIconSize = if (largeMode) 26.dp else 23.dp

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = capsuleWidth, height = capsuleHeight)
                .clip(RoundedCornerShape(capsuleHeight / 2))
                .drawBehind {
                    val cornerPx = (capsuleHeight / 2).toPx()
                    val strokePx = 1.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.44f),
                            0.42f to palette.glow.copy(alpha = 0.28f),
                            0.52f to palette.deep.copy(alpha = 0.72f),
                            0.88f to palette.glass.copy(alpha = 0.56f),
                            1f to palette.glow.copy(alpha = 0.46f)
                        ),
                        cornerRadius = CornerRadius(cornerPx)
                    )
                    drawWin7BevelBorder(
                        outerColor = Color.Black.copy(alpha = 0.52f),
                        innerHighlightColor = Color.White.copy(alpha = 0.72f),
                        cornerRadiusPx = cornerPx,
                        strokePx = strokePx
                    )
                }
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            WmpJoinedWingButton(
                icon = Icons.Filled.SkipPrevious,
                contentDescription = stringResource(R.string.cd_skip_previous),
                isLeft = true,
                palette = palette,
                touchWidth = wingTouchWidth,
                visualWidth = wingVisualWidth,
                visualHeight = wingVisualHeight,
                iconSize = wingIconSize,
                onClick = onSkipPrevious,
                modifier = Modifier.testTag("wmp_dock_prev")
            )

            WmpPlayPauseOrb(
                isPlaying = isPlaying,
                palette = palette,
                orbSize = playOrbSize,
                iconSize = playIconSize,
                onClick = onTogglePlayPause,
                modifier = Modifier.testTag("wmp_dock_play_pause")
            )

            WmpJoinedWingButton(
                icon = Icons.Filled.SkipNext,
                contentDescription = stringResource(R.string.cd_skip_next),
                isLeft = false,
                palette = palette,
                touchWidth = wingTouchWidth,
                visualWidth = wingVisualWidth,
                visualHeight = wingVisualHeight,
                iconSize = wingIconSize,
                onClick = onSkipNext,
                modifier = Modifier.testTag("wmp_dock_next")
            )
        }
    }
}

/**
 * Authentic Windows Media Player 12 (Windows 7) Recessed Glass Progress Bar:
 * Deeply inset carved glass channel, smooth luminous electric-blue/cyan fill,
 * and glossy metallic pill-gem thumb with 48.dp touch target for tap & drag scrubbing.
 */
@Composable
internal fun WmpAeroProgressBar(
    progress: Float,
    enabled: Boolean,
    isScrubbing: Boolean,
    palette: WmpAeroPalette,
    onScrubStartOrMove: (Float) -> Unit,
    onScrubCommit: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbGlow by animateFloatAsState(
        targetValue = if (isScrubbing) 1f else 0.40f,
        animationSpec = tween(160),
        label = "wmp_scrubber_glow"
    )

    Box(
        modifier = modifier
            .height(48.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val horizontalInsetPx = 10.dp.toPx()
                fun xToFraction(x: Float): Float {
                    val trackW = (size.width - horizontalInsetPx * 2f).coerceAtLeast(1f)
                    return ((x - horizontalInsetPx) / trackW).coerceIn(0f, 1f)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var lastFraction = xToFraction(down.position.x)
                    onScrubStartOrMove(lastFraction)
                    down.consume()

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            lastFraction = xToFraction(change.position.x)
                            change.consume()
                            onScrubCommit(lastFraction)
                            break
                        }
                        lastFraction = xToFraction(change.position.x)
                        onScrubStartOrMove(lastFraction)
                        change.consume()
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val horizontalInset = 10.dp.toPx()
            val trackLeft = horizontalInset
            val trackWidth = (size.width - horizontalInset * 2f).coerceAtLeast(1f)
            val trackHeight = 7.dp.toPx()
            val trackTop = (size.height - trackHeight) / 2f
            val trackCorner = CornerRadius(trackHeight / 2f)
            val strokePx = 1.dp.toPx()

            // 1. Sunken carved translucent Aero Glass channel
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0f to Color(0xFF040D18).copy(alpha = 0.68f),
                    0.48f to Color(0xFF0C1C30).copy(alpha = 0.50f),
                    1f to Color(0xFF284360).copy(alpha = 0.36f)
                ),
                topLeft = Offset(trackLeft, trackTop),
                size = Size(trackWidth, trackHeight),
                cornerRadius = trackCorner
            )

            // Recessed groove edge (dark upper shadow, crisp lower white glass catchlight)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.66f),
                    0.55f to Color.Black.copy(alpha = 0.24f),
                    1f to Color.White.copy(alpha = 0.66f)
                ),
                topLeft = Offset(trackLeft, trackTop),
                size = Size(trackWidth, trackHeight),
                cornerRadius = trackCorner,
                style = Stroke(width = strokePx)
            )

            // 2. Luminous WMP 12 glossy electric-blue/cyan liquid fill
            val clampedProgress = progress.coerceIn(0f, 1f)
            val fillWidth = (trackWidth * clampedProgress).coerceIn(0f, trackWidth)
            if (fillWidth > 1.5f) {
                val innerInset = strokePx
                val innerH = (trackHeight - innerInset * 2f).coerceAtLeast(2f)
                val innerTop = trackTop + innerInset
                val innerCorner = CornerRadius(innerH / 2f)

                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to Color(0xFFB4F4FF).copy(alpha = if (enabled) 0.96f else 0.45f),
                        0.40f to Color(0xFF47B8FF).copy(alpha = if (enabled) 0.95f else 0.42f),
                        0.72f to Color(0xFF1574E0).copy(alpha = if (enabled) 0.96f else 0.42f),
                        1f to Color(0xFF0A4CA8).copy(alpha = if (enabled) 0.96f else 0.45f)
                    ),
                    topLeft = Offset(trackLeft + innerInset, innerTop),
                    size = Size((fillWidth - innerInset).coerceAtLeast(1f), innerH),
                    cornerRadius = innerCorner
                )

                val tipCenterX = trackLeft + fillWidth
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xAA9CF8FF).copy(alpha = if (enabled) 0.72f * thumbGlow else 0f),
                            Color.Transparent
                        ),
                        center = Offset(tipCenterX, size.height / 2f),
                        radius = 15.dp.toPx()
                    ),
                    radius = 15.dp.toPx(),
                    center = Offset(tipCenterX, size.height / 2f)
                )
            }

            // 3. Authentic Windows Media Player 12 glossy rounded capsule scrubber thumb
            if (enabled) {
                val thumbW = 19.dp.toPx()
                val thumbH = 12.dp.toPx()
                val thumbCenterX = trackLeft + fillWidth
                val thumbLeft = thumbCenterX - thumbW / 2f
                val thumbTop = (size.height - thumbH) / 2f
                val thumbCorner = CornerRadius(thumbH / 2f)

                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to Color.White,
                        0.45f to Color(0xFFD5F1FF),
                        0.55f to Color(0xFF7CC8FA),
                        1f to Color(0xFF3E95EA)
                    ),
                    topLeft = Offset(thumbLeft, thumbTop),
                    size = Size(thumbW, thumbH),
                    cornerRadius = thumbCorner
                )

                drawRoundRect(
                    color = Color(0xFF123663).copy(alpha = 0.75f),
                    topLeft = Offset(thumbLeft, thumbTop),
                    size = Size(thumbW, thumbH),
                    cornerRadius = thumbCorner,
                    style = Stroke(width = strokePx)
                )
            }
        }
    }
}

/**
 * Iconic WMP 12 Protruding 3D Sapphire Crystal Play/Pause Orb.
 */
@Composable
private fun WmpPlayPauseOrb(
    isPlaying: Boolean,
    palette: WmpAeroPalette,
    orbSize: Dp = 56.dp,
    iconSize: Dp = 30.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val activeBoost by animateFloatAsState(
        targetValue = when {
            isPressed -> 1f
            isHovered -> 0.88f
            isPlaying -> 0.65f
            else -> 0.35f
        },
        animationSpec = tween(durationMillis = if (isPressed) 70 else 220),
        label = "play_orb_active"
    )

    Box(
        modifier = modifier
            .size(orbSize)
            .shadow(elevation = if (isPressed) 2.dp else 6.dp, shape = CircleShape, clip = false)
            .clip(CircleShape)
            .hoverable(interactionSource)
            .drawBehind {
                val radius = size.minDimension / 2f
                val strokePx = 1.1.dp.toPx()

                drawCircle(
                    brush = if (isPressed) {
                        Brush.verticalGradient(
                            0f to Color(0xFF4295E8),
                            0.48f to Color(0xFF0E4FA8),
                            1f to Color(0xFF4ED8FF)
                        )
                    } else {
                        Brush.verticalGradient(
                            0f to Color(0xFFC2EEFF),
                            0.40f to Color(0xFF3E9FF5),
                            0.52f to Color(0xFF0B49A0),
                            0.84f to Color(0xFF1472DC),
                            1f to Color(0xFF7AF2FF)
                        )
                    }
                )

                if (!isPressed) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.72f),
                                Color.White.copy(alpha = 0.22f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.16f),
                            radius = size.minDimension * 0.50f
                        )
                    )
                }

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF8EF8FF).copy(alpha = (0.80f * activeBoost).coerceIn(0.36f, 0.92f)),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.90f),
                        radius = size.minDimension * 0.48f
                    )
                )

                drawCircle(
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.95f),
                        0.5f to Color.White.copy(alpha = (0.50f + 0.22f * activeBoost).coerceAtMost(0.84f)),
                        1f to Color(0xFFA8F6FF).copy(alpha = 0.92f)
                    ),
                    radius = (radius - strokePx * 1.6f).coerceAtLeast(1f),
                    style = Stroke(width = strokePx)
                )

                drawCircle(
                    color = Color(0xFF0A2752).copy(alpha = 0.85f),
                    radius = radius - strokePx * 0.5f,
                    style = Stroke(width = strokePx)
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        val glyph = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow
        Icon(
            imageVector = glyph,
            contentDescription = null,
            tint = Color(0xBB041D44),
            modifier = Modifier
                .offset(y = if (isPressed) 1.75.dp else 1.25.dp)
                .size(iconSize)
        )
        Icon(
            imageVector = glyph,
            contentDescription = stringResource(R.string.cd_play_pause),
            tint = Color.White,
            modifier = Modifier
                .offset(y = if (isPressed) 0.75.dp else 0.dp)
                .size(iconSize)
        )
    }
}

/**
 * Left/Right interactive wing inside the unified WMP 12 glass transport capsule cradle (>= 48.dp touch target).
 */
@Composable
private fun WmpJoinedWingButton(
    icon: ImageVector,
    contentDescription: String,
    isLeft: Boolean,
    palette: WmpAeroPalette,
    touchWidth: Dp = 50.dp,
    visualWidth: Dp = 48.dp,
    visualHeight: Dp = 38.dp,
    iconSize: Dp = 23.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val activeBoost by animateFloatAsState(
        targetValue = if (isPressed) 1f else if (isHovered) 0.78f else 0f,
        animationSpec = tween(durationMillis = if (isPressed) 70 else 220),
        label = "joined_wing_active"
    )
    val wingRadius = visualHeight / 2
    val wingShape = if (isLeft) {
        RoundedCornerShape(topStart = wingRadius, bottomStart = wingRadius)
    } else {
        RoundedCornerShape(topEnd = wingRadius, bottomEnd = wingRadius)
    }

    Box(
        modifier = modifier
            .size(width = touchWidth, height = 48.dp)
            .hoverable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = visualWidth, height = visualHeight)
                .clip(wingShape)
                .drawBehind {
                    if (activeBoost > 0.01f) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFF7CEEFF).copy(alpha = 0.56f * activeBoost),
                                    palette.glow.copy(alpha = 0.24f * activeBoost),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.5f, size.height * 0.55f),
                                radius = size.width * 0.65f
                            )
                        )
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val hBias = if (isLeft) (-2).dp else 2.dp
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color(0xAA041B3E),
                modifier = Modifier
                    .offset(x = hBias, y = if (isPressed) 1.5.dp else 1.dp)
                    .size(iconSize)
            )
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier
                    .offset(x = hBias, y = if (isPressed) 0.5.dp else 0.dp)
                    .size(iconSize)
            )
        }
    }
}
