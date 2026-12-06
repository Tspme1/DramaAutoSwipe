package com.example.dramaautoswipe.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Liquid Glass morning-mist diffuse ambient light canvas (Light & Dark adaptive).
 */
@Composable
fun AmbientDiffuseBackground(
    isRunning: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val baseColor = if (isDark) Color(0xFF080A12) else Color(0xFFEDF1FA)

    val topLeftOrbTarget = when {
        isDark && isRunning -> Color(0xFF10B981).copy(alpha = 0.22f)
        isDark -> Color(0xFF6366F1).copy(alpha = 0.26f)
        isRunning -> Color(0xFF34D399).copy(alpha = 0.36f)
        else -> Color(0xFF93C5FD).copy(alpha = 0.50f)
    }
    val topLeftOrbColor by animateColorAsState(
        targetValue = topLeftOrbTarget,
        animationSpec = tween(durationMillis = 450),
        label = "ambientOrb"
    )
    val midRightOrbColor = if (isDark) {
        Color(0xFF8B5CF6).copy(alpha = 0.20f)
    } else {
        Color(0xFFC4B5FD).copy(alpha = 0.44f)
    }
    val bottomLeftOrbColor = if (isDark) {
        Color(0xFF38BDF8).copy(alpha = 0.14f)
    } else {
        Color(0xFFA5B4FC).copy(alpha = 0.30f)
    }

    Box(modifier = modifier.background(baseColor)) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(topLeftOrbColor, Color.Transparent),
                    center = Offset(w * 0.12f, h * 0.08f),
                    radius = w * 0.72f
                ),
                radius = w * 0.72f,
                center = Offset(w * 0.12f, h * 0.08f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(midRightOrbColor, Color.Transparent),
                    center = Offset(w * 0.92f, h * 0.36f),
                    radius = w * 0.78f
                ),
                radius = w * 0.78f,
                center = Offset(w * 0.92f, h * 0.36f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(bottomLeftOrbColor, Color.Transparent),
                    center = Offset(w * 0.18f, h * 0.82f),
                    radius = w * 0.68f
                ),
                radius = w * 0.68f,
                center = Offset(w * 0.18f, h * 0.82f)
            )
        }
        content()
    }
}

/**
 * Translucent Liquid Glass card with crisp specular edge highlight.
 */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    isHero: Boolean = false,
    isRunning: Boolean = false,
    contentPadding: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val shape = RoundedCornerShape(cornerRadius)

    val fillBrush = when {
        isDark && isHero && isRunning -> Brush.linearGradient(
            listOf(Color(0xFF141E28).copy(alpha = 0.82f), Color(0xFF0E2620).copy(alpha = 0.78f))
        )
        isDark && isHero -> Brush.linearGradient(
            listOf(Color(0xFF171B2B).copy(alpha = 0.82f), Color(0xFF1F1938).copy(alpha = 0.78f))
        )
        isDark -> Brush.verticalGradient(
            listOf(Color(0xFF171C2E).copy(alpha = 0.78f), Color(0xFF121624).copy(alpha = 0.74f))
        )
        isHero && isRunning -> Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.84f), Color(0xFFECFDF5).copy(alpha = 0.78f))
        )
        isHero -> Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.84f), Color(0xFFF5F3FF).copy(alpha = 0.78f))
        )
        else -> Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.78f), Color.White.copy(alpha = 0.68f))
        )
    }

    val borderBrush = if (isDark) {
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.06f))
        )
    } else {
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.96f), Color.White.copy(alpha = 0.55f))
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fillBrush)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Sleek Style-2-inspired slim glowing gradient slider (no stock M3 look, zero bloat).
 */
@Composable
fun ExpressiveGlowSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Float = 50f,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val latestOnChange by rememberUpdatedState(onValueChange)
    var isDragging by remember { mutableStateOf(false) }

    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.15f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "thumbScale"
    )

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    val trackBg = if (isDark) {
        Color.White.copy(alpha = 0.12f)
    } else {
        Color(0xFF94A3B8).copy(alpha = 0.24f)
    }
    val activeColors = if (isDark) {
        listOf(Color(0xFFA855F7), Color(0xFF22D3EE))
    } else {
        listOf(Color(0xFF8B5CF6), Color(0xFF3B82F6))
    }
    val glowColor = if (isDark) Color(0xFF22D3EE) else Color(0xFF6366F1)
    val ringColor = if (isDark) Color(0xFF38BDF8) else Color(0xFF6D28D9)

    fun dispatchPosition(xPx: Float, widthPx: Float) {
        val usable = widthPx.coerceAtLeast(1f)
        val frac = (xPx / usable).coerceIn(0f, 1f)
        val raw = valueRange.start + frac * span
        val snapped = if (step > 0f) {
            ((raw / step).roundToInt() * step).coerceIn(valueRange.start, valueRange.endInclusive)
        } else {
            raw.coerceIn(valueRange.start, valueRange.endInclusive)
        }
        latestOnChange(snapped)
    }

    Box(
        modifier = modifier
            .height(30.dp)
            .pointerInput(valueRange, step) {
                detectTapGestures { offset ->
                    dispatchPosition(offset.x, size.width.toFloat())
                }
            }
            .pointerInput(valueRange, step) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dispatchPosition(offset.x, size.width.toFloat())
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dispatchPosition(change.position.x, size.width.toFloat())
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val trackHeight = 6.dp.toPx()
            val thumbRadius = 8.5.dp.toPx() * thumbScale
            val padX = 9.dp.toPx()
            val trackW = (w - padX * 2f).coerceAtLeast(1f)
            val centerY = h / 2f
            val thumbX = padX + trackW * fraction

            // Background pill track
            drawRoundRect(
                color = trackBg,
                topLeft = Offset(padX, centerY - trackHeight / 2f),
                size = Size(trackW, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
            )

            // Active glowing gradient track
            val fillW = (thumbX - padX).coerceAtLeast(0f)
            if (fillW > 0f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = activeColors,
                        startX = padX,
                        endX = padX + trackW
                    ),
                    topLeft = Offset(padX, centerY - trackHeight / 2f),
                    size = Size(fillW, trackHeight),
                    cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                )
            }

            // Outer glow halo around thumb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glowColor.copy(alpha = 0.40f), Color.Transparent),
                    center = Offset(thumbX, centerY),
                    radius = thumbRadius * 1.75f
                ),
                radius = thumbRadius * 1.75f,
                center = Offset(thumbX, centerY)
            )

            // Crisp thumb core + accent ring
            drawCircle(
                color = ringColor,
                radius = thumbRadius,
                center = Offset(thumbX, centerY)
            )
            drawCircle(
                color = Color.White,
                radius = thumbRadius - 2.3.dp.toPx(),
                center = Offset(thumbX, centerY)
            )
        }
    }
}

/**
 * Floating frosted segmented pill selector for speed options.
 */
@Composable
fun GlassSegmentedBar(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val trackColor = if (isDark) {
        Color.White.copy(alpha = 0.07f)
    } else {
        Color(0xFF94A3B8).copy(alpha = 0.16f)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(trackColor)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val pillBg by animateColorAsState(
                targetValue = when {
                    selected && isDark -> Color(0xFF6D28D9)
                    selected -> Color.White.copy(alpha = 0.94f)
                    else -> Color.Transparent
                },
                animationSpec = tween(160),
                label = "segBg"
            )
            val textColor by animateColorAsState(
                targetValue = when {
                    selected && isDark -> Color.White
                    selected -> Color(0xFF4F46E5)
                    isDark -> Color(0xFF94A3B8)
                    else -> Color(0xFF475569)
                },
                animationSpec = tween(160),
                label = "segText"
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(pillBg)
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = textColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Specular gradient CTA button (violet-blue for start, vivid crimson-red for stop).
 */
@Composable
fun GlassGradientButton(
    text: String,
    brush: Brush,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(brush)
            .border(
                width = 0.8.dp,
                color = Color.White.copy(alpha = 0.35f),
                shape = shape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            softWrap = false
        )
    }
}
