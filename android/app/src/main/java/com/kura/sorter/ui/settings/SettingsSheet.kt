package com.kura.sorter.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kura.sorter.data.db.AppSettings
import com.kura.sorter.data.db.ScanButtonStyle
import com.kura.sorter.data.db.UiVariant
import com.kura.sorter.ui.SystemHealth
import com.kura.sorter.ui.theme.accentSwatch
import com.kura.sorter.ui.theme.displayName
import com.kura.sorter.ui.theme.surfaceSwatch
import com.kura.sorter.ui.theme.tagline
import com.kura.sorter.worker.THERMAL_EASE_MAX_C
import com.kura.sorter.worker.THERMAL_EASE_MIN_C
import com.kura.sorter.worker.THERMAL_PAUSE_MAX_C
import com.kura.sorter.worker.THERMAL_PAUSE_MIN_C
import com.kura.sorter.worker.adjustEaseThreshold
import com.kura.sorter.worker.adjustPauseThreshold
import com.kura.sorter.worker.clampThermalThresholds
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    settings: AppSettings,
    health: SystemHealth,
    userLabelCount: Int,
    ecchiNoMediaEnabled: Boolean,
    onDismiss: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToggleEcchiNoMedia: (Boolean) -> Unit,
    onImportModel: () -> Unit,
    onExportTrainingPack: () -> Unit,
    onRequestPermissionsRefresh: () -> Unit
) {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var confValue by remember(settings.confThreshold) { mutableFloatStateOf(settings.confThreshold) }
    var marginValue by remember(settings.marginThreshold) { mutableFloatStateOf(settings.marginThreshold) }
    var guardValue by remember(settings.ecchiGuardThreshold) { mutableFloatStateOf(settings.ecchiGuardThreshold) }
    val initThermal = remember(settings.thermalEaseAtC, settings.thermalPauseAtC) {
        clampThermalThresholds(settings.thermalEaseAtC, settings.thermalPauseAtC)
    }
    var easeValue by remember(initThermal) { mutableFloatStateOf(initThermal.first) }
    var pauseValue by remember(initThermal) { mutableFloatStateOf(initThermal.second) }
    var lastConfStep by remember { mutableIntStateOf((settings.confThreshold * 20f).roundToInt()) }
    var lastMarginStep by remember { mutableIntStateOf((settings.marginThreshold * 50f).roundToInt()) }
    var lastGuardStep by remember { mutableIntStateOf((settings.ecchiGuardThreshold * 25f).roundToInt()) }
    var lastEaseStep by remember { mutableIntStateOf(initThermal.first.roundToInt()) }
    var lastPauseStep by remember { mutableIntStateOf(initThermal.second.roundToInt()) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Look", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)

            LookPicker(
                selected = settings.uiVariant,
                onSelect = { variant ->
                    if (variant != settings.uiVariant) {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onUpdateSettings { it.copy(uiVariant = variant) }
                    }
                }
            )

            Text("Scan button", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

            ScanButtonStylePicker(
                selected = settings.scanButtonStyle,
                onSelect = { style ->
                    if (style != settings.scanButtonStyle) {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onUpdateSettings { it.copy(scanButtonStyle = style) }
                    }
                }
            )

            Text("System Health & Models", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)

            // Android setup health checklist
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                HealthRow(
                    title = "All Files Access",
                    subtitle = if (health.hasAllFilesAccess) "Granted" else "Tap to grant MANAGE_EXTERNAL_STORAGE",
                    ok = health.hasAllFilesAccess,
                    topRound = true,
                    botRound = false
                ) {
                    runCatching {
                        ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                    }
                    onRequestPermissionsRefresh()
                }
                HealthRow(
                    title = "Unrestricted Battery",
                    subtitle = if (health.batteryUnrestricted) "Background watch exempt" else "Tap to disable battery restriction",
                    ok = health.batteryUnrestricted,
                    topRound = false,
                    botRound = false
                ) {
                    runCatching {
                        ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                    }
                    onRequestPermissionsRefresh()
                }
                HealthRow(
                    title = "Vision Encoder (Pictures/Kura/models)",
                    subtitle = if (health.visionModelReady) "Ready · ${health.activeManifestName}" else "Missing vision_model.onnx — import below",
                    ok = health.visionModelReady,
                    topRound = false,
                    botRound = true
                ) { onImportModel() }
            }

            // Ecchi Privacy
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hide the private collection from Gallery (.nomedia)", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (health.ecchiNoMediaReady) "Active" else "Disabled",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = ecchiNoMediaEnabled, onCheckedChange = onToggleEcchiNoMedia)
                }
            }

            // BYOM Hot-Swap & Continual Training Export
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = onImportModel,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.weight(1f).height(52.dp)
                ) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Import Model", maxLines = 1)
                }
                Button(
                    onClick = onExportTrainingPack,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.weight(1f).height(52.dp)
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Export ($userLabelCount)", maxLines = 1)
                }
            }

            // Gate Thresholds
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Auto-Move Confidence: ${"%.2f".format(confValue)}", fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = confValue,
                        onValueChange = { v ->
                            confValue = v
                            val step = (v * 20f).roundToInt()
                            if (step != lastConfStep) {
                                lastConfStep = step
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                        },
                        onValueChangeFinished = {
                            onUpdateSettings { it.copy(confThreshold = confValue) }
                        },
                        valueRange = 0.25f..0.90f
                    )
                    Text("Ambiguity Margin: ${"%.2f".format(marginValue)}", fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = marginValue,
                        onValueChange = { v ->
                            marginValue = v
                            val step = (v * 50f).roundToInt()
                            if (step != lastMarginStep) {
                                lastMarginStep = step
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                        },
                        onValueChangeFinished = {
                            onUpdateSettings { it.copy(marginThreshold = marginValue) }
                        },
                        valueRange = 0.02f..0.40f
                    )
                    Text("Sensitive guard: ${"%.2f".format(guardValue)}", fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = guardValue,
                        onValueChange = { v ->
                            guardValue = v
                            val step = (v * 25f).roundToInt()
                            if (step != lastGuardStep) {
                                lastGuardStep = step
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                        },
                        onValueChangeFinished = {
                            onUpdateSettings { it.copy(ecchiGuardThreshold = guardValue) }
                        },
                        valueRange = 0.10f..0.50f
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Scan Heat Pacing", fontWeight = FontWeight.Bold)
                    Text(
                        "Pause stays at least 2 °C above ease. Applied live during scans.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("Ease at: ${easeValue.roundToInt()} °C", fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = easeValue,
                        onValueChange = { v ->
                            val snapped = v.roundToInt().toFloat()
                            val (nextEase, nextPause) = adjustEaseThreshold(snapped, pauseValue)
                            easeValue = nextEase
                            pauseValue = nextPause
                            val step = nextEase.roundToInt()
                            if (step != lastEaseStep) {
                                lastEaseStep = step
                                lastPauseStep = nextPause.roundToInt()
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                        },
                        onValueChangeFinished = {
                            onUpdateSettings { it.copy(thermalEaseAtC = easeValue, thermalPauseAtC = pauseValue) }
                        },
                        valueRange = THERMAL_EASE_MIN_C..THERMAL_EASE_MAX_C,
                        steps = (THERMAL_EASE_MAX_C - THERMAL_EASE_MIN_C).roundToInt() - 1
                    )
                    Text("Pause at: ${pauseValue.roundToInt()} °C", fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = pauseValue,
                        onValueChange = { v ->
                            val snapped = v.roundToInt().toFloat()
                            val (nextEase, nextPause) = adjustPauseThreshold(easeValue, snapped)
                            easeValue = nextEase
                            pauseValue = nextPause
                            val step = nextPause.roundToInt()
                            if (step != lastPauseStep) {
                                lastPauseStep = step
                                lastEaseStep = nextEase.roundToInt()
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                        },
                        onValueChangeFinished = {
                            onUpdateSettings { it.copy(thermalEaseAtC = easeValue, thermalPauseAtC = pauseValue) }
                        },
                        valueRange = THERMAL_PAUSE_MIN_C..THERMAL_PAUSE_MAX_C,
                        steps = (THERMAL_PAUSE_MAX_C - THERMAL_PAUSE_MIN_C).roundToInt() - 1
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Runtime & Diagnostics", fontWeight = FontWeight.Bold)
                    Text("Startup (API 35+): ${health.startupSummary}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Scheduler (API 35+): ${health.pendingJobHint}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ScanButtonStylePicker(
    selected: ScanButtonStyle,
    onSelect: (ScanButtonStyle) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ScanButtonStyle.entries.forEach { style ->
            val isSelected = style == selected
            val shape = RoundedCornerShape(18.dp)
            val title = when (style) {
                ScanButtonStyle.TIDE -> "Tide"
                ScanButtonStyle.RIBBON -> "Ribbon"
                ScanButtonStyle.ORBIT -> "Orbit"
            }
            val caption = when (style) {
                ScanButtonStyle.TIDE -> "Bar fills up"
                ScanButtonStyle.RIBBON -> "Top edge wave"
                ScanButtonStyle.ORBIT -> "Orbiting ring"
            }
            Surface(
                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                shape = shape,
                modifier = Modifier
                    .weight(1f)
                    .clip(shape)
                    .then(
                        if (isSelected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, shape)
                        else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), shape)
                    )
                    .clickable { onSelect(style) }
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        if (isSelected) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun LookPicker(
    selected: UiVariant,
    onSelect: (UiVariant) -> Unit
) {
    val featured = UiVariant.BLEND
    val others = UiVariant.entries.filterNot { it == featured }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LookVariantCard(
            variant = featured,
            isSelected = featured == selected,
            onClick = { onSelect(featured) },
            modifier = Modifier.fillMaxWidth()
        )
        others.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { variant ->
                    LookVariantCard(
                        variant = variant,
                        isSelected = variant == selected,
                        onClick = { onSelect(variant) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun LookVariantCard(
    variant: UiVariant,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(20.dp)
    Surface(
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        shape = shape,
        modifier = modifier
            .clip(shape)
            .then(
                if (isSelected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, shape)
                else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), shape)
            )
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(variant.surfaceSwatch)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(variant.accentSwatch)
                        )
                    }
                    Text(
                        variant.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (isSelected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                variant.tagline,
                style = MaterialTheme.typography.bodySmall,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HealthRow(
    title: String,
    subtitle: String,
    ok: Boolean,
    topRound: Boolean,
    botRound: Boolean,
    onClick: () -> Unit
) {
    val top = if (topRound) 22.dp else 8.dp
    val bot = if (botRound) 22.dp else 8.dp
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bot, bottomEnd = bot),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        }
    }
}
