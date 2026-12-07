@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.kura.sorter.ui.common

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kura.sorter.data.db.ScanButtonStyle
import com.kura.sorter.ui.theme.LocalKuraColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun rememberReducedMotion(): Boolean {
    val ctx = LocalContext.current
    return remember(ctx) {
        runCatching {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

@Composable
fun BottomNavWithFloatingScan(
    selectedIndex: Int,
    dynamicPillStyle: Boolean,
    homeLabel: String,
    homeIcon: ImageVector,
    reviewLabel: String,
    reviewIcon: ImageVector,
    reviewBadge: Int,
    scanning: Boolean,
    scanDone: Int,
    scanTotal: Int,
    scanButtonStyle: ScanButtonStyle,
    scanAccentColor: Color,
    scanOnAccentColor: Color,
    onSelectIndex: (Int) -> Unit,
    onStartScan: () -> Unit,
    onOpenScanSheet: () -> Unit,
    idleScanVisible: Boolean = true,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val density = LocalDensity.current

    val mergeSpring = remember { spring<Float>(dampingRatio = 0.74f, stiffness = 230f) }
    val mergeProgress by animateFloatAsState(
        targetValue = if (scanning) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else mergeSpring,
        label = "scanMergeProgress"
    )
    val visualProgress by animateFloatAsState(
        targetValue = if (scanning) 1f else 0f,
        animationSpec = if (reducedMotion) tween(160) else mergeSpring,
        label = "scanVisualProgress"
    )
    val clampedMerge = mergeProgress.coerceIn(0f, 1.15f)
    val clampedVisual = visualProgress.coerceIn(0f, 1f)
    val idleScanAlpha by animateFloatAsState(
        targetValue = if (idleScanVisible || scanning) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(140),
        label = "idleScanAlpha"
    )

    val rawFraction = if (scanTotal > 0) (scanDone.toFloat() / scanTotal.toFloat()).coerceIn(0f, 1f) else 0f
    val scanFraction by animateFloatAsState(
        targetValue = rawFraction,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.85f, stiffness = 260f),
        label = "scanFractionAnim"
    )

    val barShape = if (dynamicPillStyle) {
        RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    } else {
        RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
    }
    val barHeight = 78.dp
    val floatingGap = 10.dp
    val floatingHeight = 44.dp

    val dropToCentrePx = with(density) { (floatingGap + barHeight * 0.5f + floatingHeight * 0.5f - 2.dp).toPx() }
    val dropToTopEdgePx = with(density) { (floatingGap + floatingHeight * 0.5f).toPx() }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = barShape,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f), barShape)
        ) {
            Box {
                if (scanButtonStyle == ScanButtonStyle.TIDE && clampedVisual > 0.01f) {
                    TideLiquid(
                        progress = scanFraction,
                        indeterminate = scanTotal <= 0,
                        reveal = clampedVisual,
                        accentColor = scanAccentColor,
                        onAccentColor = scanOnAccentColor,
                        reducedMotion = reducedMotion,
                        modifier = Modifier.matchParentSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .height(barHeight)
                ) {
                    val orbitActive = scanButtonStyle == ScanButtonStyle.ORBIT && clampedVisual > 0.08f
                    if (dynamicPillStyle) {
                        DynamicPillTabsRow(
                            selectedIndex = selectedIndex,
                            homeLabel = homeLabel,
                            homeIcon = homeIcon,
                            reviewLabel = reviewLabel,
                            reviewIcon = reviewIcon,
                            reviewBadge = reviewBadge,
                            orbitActive = orbitActive,
                            orbitProgress = clampedVisual,
                            scanDone = scanDone,
                            scanTotal = scanTotal,
                            scanFraction = scanFraction,
                            orbitColor = scanAccentColor,
                            orbitOnColor = scanOnAccentColor,
                            reducedMotion = reducedMotion,
                            onSelectIndex = { idx ->
                                if (idx == 1 && orbitActive && scanning) onOpenScanSheet()
                                else onSelectIndex(idx)
                            }
                        )
                    } else {
                        StandardTabsRow(
                            selectedIndex = selectedIndex,
                            homeLabel = homeLabel,
                            homeIcon = homeIcon,
                            reviewLabel = reviewLabel,
                            reviewIcon = reviewIcon,
                            reviewBadge = reviewBadge,
                            orbitActive = orbitActive,
                            orbitProgress = clampedVisual,
                            scanDone = scanDone,
                            scanTotal = scanTotal,
                            scanFraction = scanFraction,
                            orbitColor = scanAccentColor,
                            orbitOnColor = scanOnAccentColor,
                            reducedMotion = reducedMotion,
                            onSelectIndex = { idx ->
                                if (idx == 1 && orbitActive && scanning) onOpenScanSheet()
                                else onSelectIndex(idx)
                            }
                        )
                    }
                }
            }
        }

        if (scanButtonStyle == ScanButtonStyle.RIBBON && clampedVisual > 0.08f) {
            val ribbonAlpha = ((clampedVisual - 0.15f) / 0.85f).coerceIn(0f, 1f)
            RibbonTopEdgeOverlay(
                progress = scanFraction,
                indeterminate = scanTotal <= 0,
                revealFraction = if (reducedMotion) 1f else clampedMerge.coerceIn(0f, 1f),
                alpha = ribbonAlpha,
                scanDone = scanDone,
                scanTotal = scanTotal,
                accentColor = scanAccentColor,
                onAccentColor = scanOnAccentColor,
                reducedMotion = reducedMotion,
                onClick = onOpenScanSheet,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = barHeight - 10.dp)
            )
        }

        if (scanButtonStyle == ScanButtonStyle.TIDE && clampedVisual > 0.08f) {
            TideCountChip(
                progress = scanFraction,
                indeterminate = scanTotal <= 0,
                scanDone = scanDone,
                scanTotal = scanTotal,
                accentColor = scanAccentColor,
                onAccentColor = scanOnAccentColor,
                alpha = ((clampedVisual - 0.3f) / 0.7f).coerceIn(0f, 1f),
                onClick = onOpenScanSheet,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(bottom = barHeight - 8.dp)
            )
        }

        val showFloating = idleScanAlpha > 0.01f && if (reducedMotion) {
            clampedVisual < 0.99f
        } else {
            clampedMerge < 0.92f
        }
        if (showFloating) {
            val floatAlpha = when {
                reducedMotion -> (1f - clampedVisual).coerceIn(0f, 1f)
                scanButtonStyle == ScanButtonStyle.ORBIT -> (1f - ((clampedMerge - 0.30f) / 0.50f)).coerceIn(0f, 1f)
                else -> (1f - ((clampedMerge - 0.25f) / 0.48f)).coerceIn(0f, 1f)
            }
            val ty = when {
                reducedMotion -> 0f
                scanButtonStyle == ScanButtonStyle.ORBIT -> dropToCentrePx * clampedMerge
                else -> dropToTopEdgePx * clampedMerge
            }
            val sx = when {
                reducedMotion -> 1f
                scanButtonStyle == ScanButtonStyle.ORBIT -> (1f - 0.72f * clampedMerge).coerceAtLeast(0.24f)
                else -> 1f + 1.35f * clampedMerge
            }
            val sy = when {
                reducedMotion -> 1f
                scanButtonStyle == ScanButtonStyle.ORBIT -> (1f - 0.72f * clampedMerge).coerceAtLeast(0.24f)
                else -> (1f - 0.86f * clampedMerge).coerceAtLeast(0.12f)
            }

            Surface(
                color = scanAccentColor,
                contentColor = scanOnAccentColor,
                shape = RoundedCornerShape(22.dp),
                shadowElevation = if (floatAlpha > 0.5f) 6.dp else 0.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = barHeight + floatingGap)
                    .height(floatingHeight)
                    .graphicsLayer {
                        translationY = ty
                        scaleX = sx
                        scaleY = sy
                        alpha = floatAlpha * idleScanAlpha
                    }
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(enabled = !scanning && idleScanVisible, onClick = onStartScan, role = Role.Button)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = "Scan inboxes",
                        tint = scanOnAccentColor,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = "Scan",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = scanOnAccentColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun RibbonTopEdgeOverlay(
    progress: Float,
    indeterminate: Boolean,
    revealFraction: Float,
    alpha: Float,
    scanDone: Int,
    scanTotal: Int,
    accentColor: Color,
    onAccentColor: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    val phase: Float
    val pulse: Float
    if (reducedMotion) {
        phase = 0f
        pulse = 0.35f
    } else {
        val infinite = rememberInfiniteTransition(label = "ribbonWave")
        val p by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wavePhase"
        )
        val dot by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dotPulse"
        )
        phase = p
        pulse = dot
    }

    val countLabel = if (scanTotal > 0) "$scanDone/$scanTotal" else "Scanning"

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(26.dp)
            .graphicsLayer { this.alpha = alpha }
            .clickable(onClick = onClick, role = Role.Button),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .padding(horizontal = 24.dp)
        ) {
            val midY = size.height * 0.56f
            val totalW = size.width * revealFraction.coerceIn(0.05f, 1f)
            val leftX = (size.width - totalW) * 0.5f
            val rightX = leftX + totalW

            drawLine(
                color = trackColor,
                start = Offset(leftX, midY),
                end = Offset(rightX, midY),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )

            val effectiveFrac = if (indeterminate) {
                0.22f + 0.56f * ((sin(phase.toDouble()).toFloat() + 1f) * 0.5f)
            } else {
                progress.coerceIn(0.03f, 1f)
            }
            val headX = leftX + totalW * effectiveFrac
            val amp = if (reducedMotion) 0f else 2.8.dp.toPx()
            val wavelength = 22.dp.toPx()

            val path = Path()
            val steps = ((headX - leftX) / 3f).toInt().coerceIn(8, 160)
            for (i in 0..steps) {
                val frac = i.toFloat() / steps.toFloat()
                val x = leftX + (headX - leftX) * frac
                val taper = (1f - (1f - frac) * 0.25f)
                val y = midY + sin((x / wavelength) * (2.0 * PI) - phase).toFloat() * amp * taper
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }

            drawPath(
                path = path,
                color = accentColor,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )

            val headY = midY + sin((headX / wavelength) * (2.0 * PI) - phase).toFloat() * amp
            val haloRadius = (5.dp + 4.5.dp * pulse).toPx()
            val haloAlpha = (0.48f - 0.34f * pulse).coerceIn(0.08f, 0.5f)
            drawCircle(
                color = accentColor.copy(alpha = haloAlpha),
                radius = haloRadius,
                center = Offset(headX, headY)
            )
            drawCircle(
                color = accentColor,
                radius = 4.dp.toPx(),
                center = Offset(headX, headY)
            )
            drawCircle(
                color = onAccentColor,
                radius = 1.4.dp.toPx(),
                center = Offset(headX, headY)
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-8).dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 1.dp)
        ) {
            Text(
                text = countLabel,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TideLiquid(
    progress: Float,
    indeterminate: Boolean,
    reveal: Float,
    accentColor: Color,
    onAccentColor: Color,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val phaseState: State<Float>
    val riseState: State<Float>
    if (reducedMotion) {
        phaseState = remember { mutableFloatStateOf(0f) }
        riseState = remember { mutableFloatStateOf(0.5f) }
    } else {
        val infinite = rememberInfiniteTransition(label = "tide")
        phaseState = infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(durationMillis = 1700, easing = LinearEasing), RepeatMode.Restart),
            label = "tidePhase"
        )
        riseState = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 2600, easing = LinearEasing), RepeatMode.Restart),
            label = "tideBubbles"
        )
    }
    Canvas(modifier = modifier) {
        val phase = phaseState.value
        val rise = riseState.value
        val w = size.width
        val h = size.height
        val frac = if (indeterminate) 0.18f + 0.64f * ((sin(phase.toDouble()).toFloat() + 1f) * 0.5f) else progress.coerceIn(0.02f, 1f)
        val headX = w * frac
        val depth = (4.dp + 7.dp * reveal).toPx()
        val amp = if (reducedMotion) 0f else 2.6.dp.toPx() * reveal
        val wavelength = 34.dp.toPx()
        fun surfaceY(x: Float): Float {
            val taper = ((headX - x) / 18.dp.toPx()).coerceIn(0.35f, 1f)
            return depth + sin((x / wavelength) * 2.0 * PI - phase).toFloat() * amp * taper
        }

        val fadeStart = ((headX - 64.dp.toPx()) / headX).coerceIn(0f, 0.95f)
        drawRect(
            brush = Brush.horizontalGradient(
                0f to accentColor.copy(alpha = 0.13f * reveal),
                fadeStart to accentColor.copy(alpha = 0.10f * reveal),
                1f to Color.Transparent,
                endX = headX
            ),
            size = Size(headX, h)
        )

        val headY = surfaceY(headX)
        val front = 9.dp.toPx() * reveal
        val liquid = Path().apply {
            moveTo(0f, 0f)
            lineTo(headX, 0f)
            cubicTo(headX + front, 0f, headX + front * 0.7f, headY, headX - front * 0.25f, headY)
            val steps = (headX / 4f).toInt().coerceIn(6, 220)
            for (i in steps downTo 0) {
                val x = headX * i / steps
                lineTo(x, surfaceY(x))
            }
            close()
        }
        drawPath(
            path = liquid,
            brush = Brush.verticalGradient(
                0f to accentColor.copy(alpha = reveal),
                1f to accentColor.copy(alpha = 0.72f * reveal),
                startY = 0f,
                endY = depth + amp
            )
        )

        val shine = Path().apply {
            val steps = (headX / 4f).toInt().coerceIn(6, 220)
            for (i in 0..steps) {
                val x = headX * i / steps
                val y = surfaceY(x) - 1.5.dp.toPx()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
        }
        drawPath(shine, color = onAccentColor.copy(alpha = 0.18f * reveal), style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round))

        if (!reducedMotion && headX > 24.dp.toPx()) {
            val seeds = floatArrayOf(0.12f, 0.31f, 0.47f, 0.63f, 0.78f, 0.91f)
            seeds.forEachIndexed { i, s ->
                val t = (rise + i * 0.37f) % 1f
                val x = headX * s + sin((t * 6f + i).toDouble()).toFloat() * 2.dp.toPx()
                val y = h * 0.8f - (h * 0.8f - depth) * t
                val fade = (1f - t) * (t * 6f).coerceAtMost(1f)
                drawCircle(
                    color = accentColor.copy(alpha = 0.45f * fade * reveal),
                    radius = (1.4.dp + 1.6.dp * ((i % 3) / 2f)).toPx(),
                    center = Offset(x, y)
                )
            }
        }
    }
}

@Composable
private fun TideCountChip(
    progress: Float,
    indeterminate: Boolean,
    scanDone: Int,
    scanTotal: Int,
    accentColor: Color,
    onAccentColor: Color,
    alpha: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var chipWidth by remember { mutableIntStateOf(0) }
    val label = if (indeterminate) "Scanning" else "$scanDone/$scanTotal"
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val maxPx = constraints.maxWidth.toFloat()
        val edge = with(LocalDensity.current) { 10.dp.toPx() }
        val headPx = maxPx * if (indeterminate) 0.5f else progress.coerceIn(0f, 1f)
        val x = (headPx - chipWidth / 2f).coerceIn(edge, (maxPx - chipWidth - edge).coerceAtLeast(edge))
        Box(
            modifier = Modifier
                .offset { IntOffset(x.roundToInt(), 0) }
                .onSizeChanged { chipWidth = it.width }
                .graphicsLayer { this.alpha = alpha }
                .clip(RoundedCornerShape(12.dp))
                .background(accentColor)
                .clickable(onClick = onClick, role = Role.Button)
                .padding(horizontal = 10.dp, vertical = 3.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.ExtraBold,
                color = onAccentColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun OrbitCenterIcon(
    icon: ImageVector,
    contentDescription: String,
    iconTint: Color,
    orbitActive: Boolean,
    orbitProgress: Float,
    scanDone: Int,
    scanTotal: Int,
    scanFraction: Float,
    orbitColor: Color,
    orbitOnColor: Color,
    reducedMotion: Boolean,
    normalBadge: Int
) {
    val orbitAngle: Float
    if (reducedMotion || !orbitActive) {
        orbitAngle = -90f
    } else {
        val infinite = rememberInfiniteTransition(label = "orbitRing")
        val a by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbitDeg"
        )
        orbitAngle = a
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(44.dp)
    ) {
        if (orbitActive) {
            val ringAlpha = orbitProgress.coerceIn(0f, 1f)
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = ringAlpha }
            ) {
                val pad = 3.dp.toPx()
                val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
                val stroke = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                drawArc(
                    color = orbitColor.copy(alpha = 0.25f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = arcSize,
                    style = stroke
                )
                val sweep = if (reducedMotion && scanTotal > 0) {
                    (360f * scanFraction).coerceAtLeast(32f)
                } else {
                    115f
                }
                drawArc(
                    color = orbitColor,
                    startAngle = orbitAngle,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = arcSize,
                    style = stroke
                )
                if (!reducedMotion) {
                    val headRad = ((orbitAngle + sweep) * PI / 180.0)
                    val rx = arcSize.width * 0.5f
                    val ry = arcSize.height * 0.5f
                    val cx = size.width * 0.5f + cos(headRad).toFloat() * rx
                    val cy = size.height * 0.5f + sin(headRad).toFloat() * ry
                    drawCircle(color = orbitColor, radius = 3.dp.toPx(), center = Offset(cx, cy))
                }
            }
        }

        if (!orbitActive && normalBadge > 0) {
            BadgedBox(
                badge = {
                    Badge(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary
                    ) {
                        Text(if (normalBadge > 99) "99+" else "$normalBadge")
                    }
                }
            ) {
                Icon(icon, contentDescription = contentDescription, tint = iconTint, modifier = Modifier.size(22.dp))
            }
        } else {
            Icon(icon, contentDescription = contentDescription, tint = iconTint, modifier = Modifier.size(20.dp))
        }

        if (orbitActive) {
            val countText = if (scanTotal > 0) "$scanDone" else "..."
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-2).dp)
                    .graphicsLayer { alpha = orbitProgress.coerceIn(0f, 1f) }
                    .clip(RoundedCornerShape(9.dp))
                    .background(orbitColor)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = countText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = orbitOnColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun DynamicPillTabsRow(
    selectedIndex: Int,
    homeLabel: String,
    homeIcon: ImageVector,
    reviewLabel: String,
    reviewIcon: ImageVector,
    reviewBadge: Int,
    orbitActive: Boolean,
    orbitProgress: Float,
    scanDone: Int,
    scanTotal: Int,
    scanFraction: Float,
    orbitColor: Color,
    orbitOnColor: Color,
    reducedMotion: Boolean,
    onSelectIndex: (Int) -> Unit
) {
    val palette = LocalKuraColors.current
    val badgeBg = if (palette.isDark) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onPrimary
    val badgeFg = MaterialTheme.colorScheme.primary
    val weightSpec = if (reducedMotion) snap<Float>() else spring(dampingRatio = 0.74f, stiffness = 320f)

    val homeWeight by animateFloatAsState(
        targetValue = if (selectedIndex == 0) 2.2f else 1f,
        animationSpec = weightSpec,
        label = "dynHomeW"
    )
    val reviewWeight by animateFloatAsState(
        targetValue = if (selectedIndex == 1) 2.2f else 1f,
        animationSpec = weightSpec,
        label = "dynReviewW"
    )
    val activityWeight by animateFloatAsState(
        targetValue = if (selectedIndex == 2) 2.2f else 1f,
        animationSpec = weightSpec,
        label = "dynActivityW"
    )

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        DynamicPillTabItem(
            selected = selectedIndex == 0,
            icon = homeIcon,
            label = homeLabel,
            badgeCount = 0,
            badgeBg = badgeBg,
            badgeFg = badgeFg,
            reducedMotion = reducedMotion,
            onClick = { onSelectIndex(0) },
            modifier = Modifier.weight(homeWeight)
        )

        val reviewSelected = selectedIndex == 1
        val revBg by animateColorAsState(
            targetValue = if (reviewSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
            animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.85f, stiffness = 400f),
            label = "dynRevBg"
        )
        val revFg by animateColorAsState(
            targetValue = if (reviewSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.85f, stiffness = 400f),
            label = "dynRevFg"
        )
        Surface(
            color = revBg,
            contentColor = revFg,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier
                .weight(reviewWeight)
                .height(52.dp)
                .clip(RoundedCornerShape(28.dp))
                .clickable(onClick = { onSelectIndex(1) }, role = Role.Tab)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp)
            ) {
                OrbitCenterIcon(
                    icon = reviewIcon,
                    contentDescription = reviewLabel,
                    iconTint = revFg,
                    orbitActive = orbitActive,
                    orbitProgress = orbitProgress,
                    scanDone = scanDone,
                    scanTotal = scanTotal,
                    scanFraction = scanFraction,
                    orbitColor = if (reviewSelected) revFg else orbitColor,
                    orbitOnColor = if (reviewSelected) revBg else orbitOnColor,
                    reducedMotion = reducedMotion,
                    normalBadge = if (!reviewSelected) reviewBadge else 0
                )
                if (reviewSelected) {
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (orbitActive && scanTotal > 0) "$scanDone/$scanTotal" else reviewLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = revFg,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip
                    )
                    if (!orbitActive && reviewBadge > 0) {
                        Spacer(Modifier.width(7.dp))
                        Surface(
                            color = badgeBg,
                            contentColor = badgeFg,
                            shape = RoundedCornerShape(11.dp)
                        ) {
                            Text(
                                text = if (reviewBadge > 99) "99+" else "$reviewBadge",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }

        DynamicPillTabItem(
            selected = selectedIndex == 2,
            icon = Icons.Rounded.History,
            label = "Activity",
            badgeCount = 0,
            badgeBg = badgeBg,
            badgeFg = badgeFg,
            reducedMotion = reducedMotion,
            onClick = { onSelectIndex(2) },
            modifier = Modifier.weight(activityWeight)
        )
    }
}

@Composable
private fun DynamicPillTabItem(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    badgeCount: Int,
    badgeBg: Color,
    badgeFg: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.85f, stiffness = 400f),
        label = "dynItemBg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.85f, stiffness = 400f),
        label = "dynItemFg"
    )

    Surface(
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(28.dp),
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(28.dp))
            .clickable(onClick = onClick, role = Role.Tab)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp)
        ) {
            Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(21.dp))
            if (selected) {
                Spacer(Modifier.width(7.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = fg,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip
                )
                if (badgeCount > 0) {
                    Spacer(Modifier.width(7.dp))
                    Surface(
                        color = badgeBg,
                        contentColor = badgeFg,
                        shape = RoundedCornerShape(11.dp)
                    ) {
                        Text(
                            text = if (badgeCount > 99) "99+" else "$badgeCount",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StandardTabsRow(
    selectedIndex: Int,
    homeLabel: String,
    homeIcon: ImageVector,
    reviewLabel: String,
    reviewIcon: ImageVector,
    reviewBadge: Int,
    orbitActive: Boolean,
    orbitProgress: Float,
    scanDone: Int,
    scanTotal: Int,
    scanFraction: Float,
    orbitColor: Color,
    orbitOnColor: Color,
    reducedMotion: Boolean,
    onSelectIndex: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StandardTabItem(
            selected = selectedIndex == 0,
            icon = homeIcon,
            label = homeLabel,
            reducedMotion = reducedMotion,
            onClick = { onSelectIndex(0) },
            modifier = Modifier.weight(1f)
        )

        val reviewSelected = selectedIndex == 1
        val pill by animateColorAsState(
            targetValue = if (reviewSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.85f, stiffness = 400f),
            label = "stdRevPill"
        )
        val fg by animateColorAsState(
            targetValue = if (reviewSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.85f, stiffness = 400f),
            label = "stdRevFg"
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = { onSelectIndex(1) }, role = Role.Tab)
                .padding(vertical = 2.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(width = 58.dp, height = 38.dp)
                    .background(pill, CircleShape)
            ) {
                OrbitCenterIcon(
                    icon = reviewIcon,
                    contentDescription = reviewLabel,
                    iconTint = fg,
                    orbitActive = orbitActive,
                    orbitProgress = orbitProgress,
                    scanDone = scanDone,
                    scanTotal = scanTotal,
                    scanFraction = scanFraction,
                    orbitColor = orbitColor,
                    orbitOnColor = orbitOnColor,
                    reducedMotion = reducedMotion,
                    normalBadge = reviewBadge
                )
            }
            Text(
                text = if (orbitActive && scanTotal > 0) "$scanDone/$scanTotal" else reviewLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (reviewSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (reviewSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }

        StandardTabItem(
            selected = selectedIndex == 2,
            icon = Icons.Rounded.History,
            label = "Activity",
            reducedMotion = reducedMotion,
            onClick = { onSelectIndex(2) },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StandardTabItem(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pill by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.85f, stiffness = 400f),
        label = "stdTabPill"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.85f, stiffness = 400f),
        label = "stdTabFg"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick, role = Role.Tab)
            .padding(vertical = 4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = 56.dp, height = 32.dp)
                .background(pill, CircleShape)
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
