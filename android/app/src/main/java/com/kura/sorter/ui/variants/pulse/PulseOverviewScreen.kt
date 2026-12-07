@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.kura.sorter.ui.variants.pulse

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kura.sorter.data.db.AppSettings
import com.kura.sorter.data.db.ImageStatus
import com.kura.sorter.data.db.IndexedImage
import com.kura.sorter.data.db.TargetBucket
import com.kura.sorter.data.db.WatchedFolder
import com.kura.sorter.data.db.hideThumbnail
import com.kura.sorter.storage.FileMover
import com.kura.sorter.ui.library.NewBucketDialog
import com.kura.sorter.ui.library.SourceCounts
import com.kura.sorter.ui.library.countBySource
import com.kura.sorter.ui.library.sourceProgress
import com.kura.sorter.ui.scan.ScanTempPill
import com.kura.sorter.ui.theme.LocalKuraColors
import com.kura.sorter.ui.theme.kuraBucketColor
import com.kura.sorter.ui.theme.kuraBucketIcon
import com.kura.sorter.ui.variants.ReviewReasonSplit
import com.kura.sorter.ui.variants.buildSparklineBuckets
import com.kura.sorter.ui.variants.computeReviewReasonSplit
import com.kura.sorter.ui.variants.countBucketThisRun
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@Composable
fun PulseOverviewScreen(
    buckets: List<TargetBucket>,
    watchedFolders: List<WatchedFolder>,
    images: List<IndexedImage>,
    reviewItems: List<IndexedImage>,
    settings: AppSettings,
    ecchiUnlocked: Boolean,
    onOpenBucket: (TargetBucket) -> Unit,
    onOpenTrash: () -> Unit,
    onOpenScan: () -> Unit,
    onStartScan: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenActivity: () -> Unit,
    onAddWatchedFolder: () -> Unit,
    onToggleWatchedFolder: (Long, Boolean) -> Unit,
    onAddCustomBucket: (String, Boolean, Boolean) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier
) {
    var showNewBucketDialog by remember { mutableStateOf(false) }
    val nowMs = remember(images.size) { System.currentTimeMillis() }
    val activeImages = remember(images) { images.filter { it.status != ImageStatus.TRASHED } }
    val sortedCount = remember(activeImages) { activeImages.count { it.bucketKey != "needs_review" } }
    val trashCount = images.size - activeImages.size
    val imagesByBucket = remember(activeImages) { activeImages.groupBy { it.bucketKey } }
    val countsBySource = remember(activeImages) { countBySource(activeImages) }
    val reasonSplit = remember(reviewItems) { computeReviewReasonSplit(reviewItems) }

    val wallpapers = remember(buckets) { buckets.firstOrNull { it.key == "wallpapers" } }
    val artworks = remember(buckets) { buckets.firstOrNull { it.key == "artworks" } }
    val ecchi = remember(buckets) { buckets.firstOrNull { it.key == "ecchi" } }
    val customBuckets = remember(buckets) {
        buckets.filter { it.key !in setOf("wallpapers", "artworks", "ecchi", "needs_review") }
    }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 6.dp,
            bottom = navBottom + 148.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "scanCard") {
            PulseScanCard(
                settings = settings,
                sortedCount = sortedCount,
                onOpenScan = onOpenScan,
                onStartScan = onStartScan
            )
        }

        item(key = "collectionsHeader") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Collections",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onOpenTrash) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (trashCount > 0) "Trash $trashCount" else "Trash")
                }
                TextButton(onClick = { showNewBucketDialog = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("New", fontWeight = FontWeight.Bold)
                }
            }
        }

        item(key = "bentoRow1") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                wallpapers?.let { b ->
                    val list = imagesByBucket[b.key].orEmpty()
                    val delta = remember(list, b.key, nowMs) { countBucketThisRun(list, b.key, nowMs) }
                    val spark = remember(list, nowMs) { buildSparklineBuckets(list.map { it.updatedAt }, nowMs) }
                    val thumbs = remember(list) { list.asSequence().filterNot { it.hideThumbnail }.take(3).map { it.path }.toList() }
                    PulseBucketTile(
                        bucket = b,
                        count = list.size,
                        deltaThisRun = delta,
                        sparkline = spark,
                        thumbnails = thumbs,
                        onClick = { onOpenBucket(b) },
                        modifier = Modifier.weight(1f)
                    )
                }
                artworks?.let { b ->
                    val list = imagesByBucket[b.key].orEmpty()
                    val delta = remember(list, b.key, nowMs) { countBucketThisRun(list, b.key, nowMs) }
                    val spark = remember(list, nowMs) { buildSparklineBuckets(list.map { it.updatedAt }, nowMs) }
                    val thumbs = remember(list) { list.asSequence().filterNot { it.hideThumbnail }.take(3).map { it.path }.toList() }
                    PulseBucketTile(
                        bucket = b,
                        count = list.size,
                        deltaThisRun = delta,
                        sparkline = spark,
                        thumbnails = thumbs,
                        onClick = { onOpenBucket(b) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item(key = "bentoRow2") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ecchi?.let { b ->
                    val list = imagesByBucket[b.key].orEmpty()
                    val delta = remember(list, b.key, nowMs) { countBucketThisRun(list, b.key, nowMs) }
                    PulseEcchiTile(
                        bucket = b,
                        count = list.size,
                        deltaThisRun = delta,
                        locked = b.isLocked && !ecchiUnlocked,
                        onClick = { onOpenBucket(b) },
                        modifier = Modifier.weight(1f)
                    )
                }
                PulseNeedsReviewTile(
                    split = reasonSplit,
                    onClick = onOpenReview,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (customBuckets.isNotEmpty()) {
            item(key = "customBento") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    customBuckets.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { b ->
                                val list = imagesByBucket[b.key].orEmpty()
                                val delta = remember(list, b.key, nowMs) { countBucketThisRun(list, b.key, nowMs) }
                                if (b.isLocked && !ecchiUnlocked) {
                                    PulseEcchiTile(
                                        bucket = b,
                                        count = list.size,
                                        deltaThisRun = delta,
                                        locked = true,
                                        onClick = { onOpenBucket(b) },
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    val spark = remember(list, nowMs) { buildSparklineBuckets(list.map { it.updatedAt }, nowMs) }
                                    val thumbs = remember(list) { list.asSequence().filterNot { it.hideThumbnail }.take(3).map { it.path }.toList() }
                                    PulseBucketTile(
                                        bucket = b,
                                        count = list.size,
                                        deltaThisRun = delta,
                                        sparkline = spark,
                                        thumbnails = thumbs,
                                        onClick = { onOpenBucket(b) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        item(key = "inboxesCard") {
            PulseInboxesCard(
                watchedFolders = watchedFolders,
                countsBySource = countsBySource,
                isScanning = settings.isScanning,
                onAddWatchedFolder = onAddWatchedFolder,
                onToggleWatchedFolder = onToggleWatchedFolder,
                onOpenActivity = onOpenActivity
            )
        }
    }

    if (showNewBucketDialog) {
        NewBucketDialog(
            onDismiss = { showNewBucketDialog = false },
            onCreate = { name, lock, nomedia ->
                onAddCustomBucket(name, lock, nomedia)
                showNewBucketDialog = false
            }
        )
    }
}

@Composable
private fun PulseScanCard(
    settings: AppSettings,
    sortedCount: Int,
    onOpenScan: () -> Unit,
    onStartScan: () -> Unit
) {
    val fraction = if (settings.scanTotal > 0) (settings.scanDone.toFloat() / settings.scanTotal).coerceIn(0f, 1f) else 0f
    val container = if (settings.isScanning) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
    val content = if (settings.isScanning) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val subColor = if (settings.isScanning) content.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f), RoundedCornerShape(28.dp))
            .clip(RoundedCornerShape(28.dp))
            .clickable { if (settings.isScanning) onOpenScan() else onStartScan() }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            settings.scanThermalPaused -> "Paused to cool"
                            settings.isScanning -> "Scanning inboxes"
                            else -> "Inboxes ready"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = if (settings.isScanning) {
                        val msPart = if (settings.scanMsPerImage > 0) " · ${settings.scanMsPerImage} ms/img" else ""
                        val etaPart = if (settings.scanTimeLeft.isNotEmpty()) " · ${settings.scanTimeLeft}" else ""
                        "${settings.scanDone} / ${settings.scanTotal}$msPart$etaPart"
                    } else {
                        val mode = if (settings.dryRunMode) "dry-run" else "auto-move"
                        "$sortedCount sorted · $mode"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = subColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (settings.isScanning) {
                    ScanTempPill(settings = settings)
                    Text(
                        text = "${(fraction * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = content
                    )
                } else {
                    FilledTonalButton(
                        onClick = onStartScan,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Scan", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            if (settings.isScanning) {
                if (settings.scanTotal > 0) {
                    LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun PulseBucketTile(
    bucket: TargetBucket,
    count: Int,
    deltaThisRun: Int,
    sparkline: List<Int>,
    thumbnails: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = kuraBucketColor(bucket.key)
    val onAccent = LocalKuraColors.current.onBucket
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(28.dp),
        modifier = modifier
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f), RoundedCornerShape(28.dp))
            .clip(RoundedCornerShape(28.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(accent)
                ) {
                    Icon(
                        kuraBucketIcon(bucket.key),
                        contentDescription = null,
                        tint = onAccent,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Text(
                    bucket.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                "$count",
                style = MaterialTheme.typography.displayMedium,
                color = accent
            )
            Text(
                "+$deltaThisRun this run",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            PulseSparkline(
                counts = sparkline,
                color = accent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (i in 0 until 3) {
                    val path = thumbnails.getOrNull(i)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        if (path != null) {
                            AsyncImage(
                                model = File(path),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PulseSparkline(
    counts: List<Int>,
    color: Color,
    modifier: Modifier = Modifier
) {
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    Canvas(modifier = modifier) {
        if (counts.isEmpty()) return@Canvas
        val maxVal = (counts.maxOrNull() ?: 0).coerceAtLeast(1)
        val hasData = counts.any { it > 0 }
        val stepX = if (counts.size > 1) size.width / (counts.size - 1) else size.width
        val topPad = 2.dp.toPx()
        val bottomPad = 2.dp.toPx()
        val usableH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        if (!hasData) {
            val y = size.height - bottomPad
            drawLine(trackColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.4.dp.toPx())
            return@Canvas
        }

        val linePath = Path()
        val fillPath = Path()
        counts.forEachIndexed { idx, value ->
            val x = idx * stepX
            val frac = value.toFloat() / maxVal.toFloat()
            val y = topPad + usableH * (1f - frac)
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo((counts.size - 1) * stepX, size.height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                0f to color.copy(alpha = 0.42f),
                1f to color.copy(alpha = 0f)
            )
        )
        drawPath(
            path = linePath,
            color = color,
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun PulseEcchiTile(
    bucket: TargetBucket,
    count: Int,
    deltaThisRun: Int,
    locked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalKuraColors.current
    val accent = kuraBucketColor("ecchi")
    val tileBg = if (palette.isDark) Color(0xFF1B1B3F) else MaterialTheme.colorScheme.surfaceContainerHigh
    val glowTop = if (palette.isDark) Color(0xFF6B4E90).copy(alpha = 0.55f) else accent.copy(alpha = 0.16f)
    val glowBot = if (palette.isDark) Color(0xFF4B3C7C).copy(alpha = 0.50f) else accent.copy(alpha = 0.10f)

    Box(
        modifier = modifier
            .height(148.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(tileBg)
            .background(Brush.radialGradient(listOf(glowTop, Color.Transparent), center = Offset(320f, 40f), radius = 320f))
            .background(Brush.radialGradient(listOf(glowBot, Color.Transparent), center = Offset(30f, 320f), radius = 300f))
            .border(1.dp, accent.copy(alpha = 0.3f), RoundedCornerShape(28.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(accent)
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = palette.onBucket,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    bucket.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                "$count",
                style = MaterialTheme.typography.displaySmall,
                color = accent
            )
            Text(
                if (locked) "+$deltaThisRun · hidden" else "+$deltaThisRun · unlocked",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.align(Alignment.BottomEnd)
        ) {
            Icon(
                if (locked) Icons.Rounded.Fingerprint else Icons.Rounded.Lock,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Text(
                if (locked) "Unlock" else "Open",
                style = MaterialTheme.typography.labelLarge,
                color = accent
            )
        }
    }
}

@Composable
private fun PulseNeedsReviewTile(
    split: ReviewReasonSplit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalKuraColors.current
    val gold = palette.review
    val barMid = gold.copy(alpha = 0.72f)
    val barLow = palette.ecchi.copy(alpha = 0.85f)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(28.dp),
        modifier = modifier
            .height(148.dp)
            .border(1.5.dp, gold.copy(alpha = 0.55f), RoundedCornerShape(28.dp))
            .clip(RoundedCornerShape(28.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(gold)
                    ) {
                        Icon(
                            Icons.Rounded.HelpOutline,
                            contentDescription = null,
                            tint = palette.onBucket,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Text(
                        "Needs Review",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    "${split.total}",
                    style = MaterialTheme.typography.displaySmall,
                    color = gold
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (split.total == 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        )
                    } else {
                        val segments = listOf(
                            split.closeCalls to gold,
                            (split.memes + split.other) to barMid,
                            split.ecchiGuard to barLow
                        ).filter { it.first > 0 }
                        segments.forEach { (n, color) ->
                            Box(
                                modifier = Modifier
                                    .weight(n.toFloat())
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(color)
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    ReasonStat(count = split.closeCalls, label = "close")
                    val middleLabel = when {
                        split.memes > 0 && split.other > 0 -> "memes+"
                        split.other > 0 -> "other"
                        else -> "memes"
                    }
                    ReasonStat(count = split.memes + split.other, label = middleLabel)
                    ReasonStat(count = split.ecchiGuard, label = "guard")
                }
            }
        }
    }
}

@Composable
private fun ReasonStat(count: Int, label: String) {
    Column {
        Text(
            "$count",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PulseInboxesCard(
    watchedFolders: List<WatchedFolder>,
    countsBySource: Map<String, SourceCounts>,
    isScanning: Boolean,
    onAddWatchedFolder: () -> Unit,
    onToggleWatchedFolder: (Long, Boolean) -> Unit,
    onOpenActivity: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f), RoundedCornerShape(28.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Inboxes", style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = onAddWatchedFolder) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add path")
                }
            }
            if (watchedFolders.isEmpty()) {
                Text(
                    "No watched folders yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            } else {
                watchedFolders.forEachIndexed { idx, wf ->
                    val counts = countsBySource[wf.displayName] ?: SourceCounts()
                    val remaining by produceState(-1, wf.path, wf.includeSubfolders, isScanning, counts.moved) {
                        value = withContext(Dispatchers.IO) {
                            val kuraRoot = runCatching { FileMover.kuraRoot().canonicalPath }.getOrDefault("")
                            FileMover.collectImages(File(wf.path), wf.includeSubfolders, kuraRoot).size
                        }
                    }
                    val progress = if (remaining >= 0) sourceProgress(counts, remaining) else null
                    val fraction = progress?.fraction ?: 0f
                    val rowBg = if (idx % 2 == 1) {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f)
                    } else {
                        Color.Transparent
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(rowBg)
                            .clickable(onClick = onOpenActivity)
                            .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        ) {
                            Icon(
                                Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                wf.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                shortRelativePath(wf.path),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.width(68.dp)
                        ) {
                            Text(
                                text = if (progress == null) "..." else "${progress.done}/${progress.seen}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(if (wf.enabled) fraction else 0f)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                        Switch(
                            checked = wf.enabled,
                            onCheckedChange = { onToggleWatchedFolder(wf.id, it) }
                        )
                    }
                }
            }
        }
    }
}

private fun shortRelativePath(path: String): String {
    val marker = "/storage/emulated/0/"
    val idx = path.indexOf(marker)
    return if (idx >= 0) path.substring(idx + marker.length) else File(path).name.ifEmpty { path }
}
