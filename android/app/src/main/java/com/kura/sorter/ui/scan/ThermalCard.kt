package com.kura.sorter.ui.scan

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kura.sorter.data.db.AppSettings
import com.kura.sorter.worker.THERMAL_STATUS_SEVERE
import com.kura.sorter.worker.ThermalMode
import com.kura.sorter.worker.ThermalPolicy
import com.kura.sorter.worker.decideThermalPacing
import com.kura.sorter.worker.thermalGaugeFraction
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun ScanTempPill(
    settings: AppSettings,
    modifier: Modifier = Modifier
) {
    if (settings.scanBatteryTempC.isNaN()) return
    val policy = ThermalPolicy(easeAtC = settings.thermalEaseAtC, pauseAtC = settings.thermalPauseAtC)
    val decision = decideThermalPacing(
        batteryTempC = settings.scanBatteryTempC,
        thermalStatus = settings.scanThermalStatus,
        wasPaused = settings.scanThermalPaused,
        policy = policy
    )
    val mode = if (settings.scanThermalPaused) ThermalMode.PAUSE else decision.mode
    val (bg, fg) = when (mode) {
        ThermalMode.PAUSE -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        ThermalMode.EASE -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        ThermalMode.COOL -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    val rounded = settings.scanBatteryTempC.roundToInt()
    Surface(
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .height(28.dp)
            .semantics { contentDescription = "Battery temperature $rounded degrees Celsius" }
    ) {
        Row(
            modifier = Modifier.padding(start = 7.dp, end = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(Icons.Rounded.DeviceThermostat, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(
                text = "${rounded}°",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun ThermalCard(
    settings: AppSettings,
    modifier: Modifier = Modifier
) {
    val policy = ThermalPolicy(easeAtC = settings.thermalEaseAtC, pauseAtC = settings.thermalPauseAtC)
    val decision = decideThermalPacing(
        batteryTempC = settings.scanBatteryTempC,
        thermalStatus = settings.scanThermalStatus,
        wasPaused = settings.scanThermalPaused,
        policy = policy
    )
    val mode = if (settings.scanThermalPaused) ThermalMode.PAUSE else decision.mode
    val (badgeBg, badgeFg) = when (mode) {
        ThermalMode.PAUSE -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        ThermalMode.EASE -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        ThermalMode.COOL -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    val stateTitle = when (mode) {
        ThermalMode.COOL -> "Cool"
        ThermalMode.EASE -> "Warm · easing the pace"
        ThermalMode.PAUSE -> "Hot · paused"
    }
    val curSec = settings.scanMsPerImage / 1000f
    val baseSec = settings.scanBaseMsPerImage / 1000f
    val easeInt = settings.thermalEaseAtC.roundToInt()
    val pauseInt = settings.thermalPauseAtC.roundToInt()
    val resumeInt = (settings.thermalPauseAtC - policy.resumeDropC).roundToInt()
    val subtitle = when (mode) {
        ThermalMode.PAUSE -> if (settings.scanThermalStatus >= THERMAL_STATUS_SEVERE && (settings.scanBatteryTempC.isNaN() || settings.scanBatteryTempC < settings.thermalPauseAtC)) {
            "Device thermal severe · resumes when cool"
        } else {
            "Battery temp · resumes below ${resumeInt}°"
        }
        ThermalMode.EASE -> if (settings.scanMsPerImage > 0L && settings.scanBaseMsPerImage > 0L && curSec > baseSec + 0.01f) {
            "Battery · ${String.format(Locale.US, "%.2f", curSec)} s/img instead of ${String.format(Locale.US, "%.2f", baseSec)} · pauses at ${pauseInt}°"
        } else {
            "Battery temp · pauses at ${pauseInt}°"
        }
        ThermalMode.COOL -> if (settings.scanMsPerImage > 0L) {
            "Battery · ${String.format(Locale.US, "%.2f", curSec)} s/img · eases at ${easeInt}°"
        } else {
            "Battery temp · eases at ${easeInt}°, pauses at ${pauseInt}°"
        }
    }
    val tempLabel = if (settings.scanBatteryTempC.isNaN()) "--" else "${settings.scanBatteryTempC.roundToInt()}"

    val minC = 30f
    val peakC = settings.scanPeakTempC
    val maxC = max(62f, if (peakC.isNaN()) 62f else peakC + 2f)
    val easeFrac = thermalGaugeFraction(settings.thermalEaseAtC, minC, maxC)
    val pauseFrac = thermalGaugeFraction(settings.thermalPauseAtC, minC, maxC)
    val currFrac = if (settings.scanBatteryTempC.isNaN()) null else thermalGaugeFraction(settings.scanBatteryTempC, minC, maxC)
    val peakFrac = if (peakC.isNaN()) null else thermalGaugeFraction(peakC, minC, maxC)

    val coolColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val easeColor = MaterialTheme.colorScheme.tertiary
    val hotColor = MaterialTheme.colorScheme.error
    val dotColor = MaterialTheme.colorScheme.onSurface
    val cardColor = MaterialTheme.colorScheme.surfaceContainer

    Surface(
        color = cardColor,
        shape = RoundedCornerShape(24.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .background(badgeBg, CircleShape)
                ) {
                    Icon(Icons.Rounded.DeviceThermostat, contentDescription = null, tint = badgeFg, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stateTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = tempLabel,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.width(1.dp))
                    Text(
                        text = "°C",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
            ) {
                val barH = 8.dp.toPx()
                val topY = (size.height - barH) / 2f
                val radius = CornerRadius(barH / 2f, barH / 2f)
                val xEase = size.width * easeFrac
                val xPause = size.width * pauseFrac

                drawRoundRect(
                    color = coolColor,
                    topLeft = Offset(0f, topY),
                    size = Size(size.width, barH),
                    cornerRadius = radius
                )
                drawRect(
                    color = easeColor.copy(alpha = 0.9f),
                    topLeft = Offset(xEase, topY),
                    size = Size((xPause - xEase).coerceAtLeast(0f), barH)
                )
                drawRoundRect(
                    color = hotColor.copy(alpha = if (mode == ThermalMode.PAUSE) 1f else 0.78f),
                    topLeft = Offset(xPause, topY),
                    size = Size((size.width - xPause).coerceAtLeast(0f), barH),
                    cornerRadius = radius
                )
                drawRect(
                    color = hotColor.copy(alpha = if (mode == ThermalMode.PAUSE) 1f else 0.78f),
                    topLeft = Offset(xPause, topY),
                    size = Size(((size.width - xPause) * 0.5f).coerceAtMost(barH), barH)
                )

                peakFrac?.let { pf ->
                    val px = size.width * pf
                    drawRoundRect(
                        color = hotColor,
                        topLeft = Offset(px - 1.dp.toPx(), 0f),
                        size = Size(2.dp.toPx(), size.height),
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                    )
                }

                currFrac?.let { cf ->
                    val cx = (size.width * cf).coerceIn(8.dp.toPx(), size.width - 8.dp.toPx())
                    drawCircle(
                        color = cardColor,
                        radius = 8.dp.toPx(),
                        center = Offset(cx, size.height / 2f)
                    )
                    drawCircle(
                        color = dotColor,
                        radius = 5.5.dp.toPx(),
                        center = Offset(cx, size.height / 2f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${easeInt}° eases · ${pauseInt}° pauses",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!peakC.isNaN()) {
                    Text(
                        text = "peak today ${peakC.roundToInt()}°",
                        style = MaterialTheme.typography.labelSmall,
                        color = hotColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
