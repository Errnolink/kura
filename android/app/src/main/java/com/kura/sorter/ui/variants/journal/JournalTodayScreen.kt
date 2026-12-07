@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.kura.sorter.ui.variants.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kura.sorter.data.db.AppSettings
import com.kura.sorter.data.db.ImageStatus
import com.kura.sorter.data.db.IndexedImage
import com.kura.sorter.data.db.MoveHistory
import com.kura.sorter.data.db.TargetBucket
import com.kura.sorter.data.db.WatchedFolder
import com.kura.sorter.data.db.isHiddenThumb
import com.kura.sorter.data.db.isStagedHistory
import com.kura.sorter.ui.scan.ScanTempPill
import com.kura.sorter.ui.theme.LocalKuraColors
import com.kura.sorter.ui.theme.kuraBucketColor
import com.kura.sorter.ui.theme.kuraBucketIcon
import com.kura.sorter.ui.variants.SourceQuestionGroup
import com.kura.sorter.ui.variants.extractTopTwo
import com.kura.sorter.ui.variants.formatQuestionGroupTitle
import com.kura.sorter.ui.variants.groupQuestionsBySource
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

private data class JournalBatch(
    val id: String,
    val entries: List<MoveHistory>,
    val latestAt: Long
)

@Composable
fun JournalTodayScreen(
    buckets: List<TargetBucket>,
    watchedFolders: List<WatchedFolder>,
    images: List<IndexedImage>,
    reviewItems: List<IndexedImage>,
    stagedImages: List<IndexedImage>,
    moveHistory: List<MoveHistory>,
    settings: AppSettings,
    onOpenBucket: (TargetBucket) -> Unit,
    onOpenScan: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onApproveAllStaged: () -> Unit,
    onOpenQuestions: (String?, String?) -> Unit,
    onUndoBatch: (String) -> Unit,
    onOpenViewer: (IndexedImage, List<IndexedImage>) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier
) {
    var deferredSources by remember { mutableStateOf(setOf<String>()) }
    val activeImages = remember(images) { images.filter { it.status != ImageStatus.TRASHED } }
    val imagesByBucket = remember(activeImages) { activeImages.groupBy { it.bucketKey } }
    val imageByPath = remember(images) { images.associateBy { it.path } }
    val bucketNames = remember(buckets) { buckets.associate { it.key to it.displayName } }
    val lockedKeys = remember(buckets) { buckets.filter { it.isLocked }.map { it.key }.toSet() }

    val questionGroups = remember(reviewItems, deferredSources) {
        groupQuestionsBySource(reviewItems).filter { it.sourceFolder !in deferredSources }
    }
    val batches = remember(moveHistory) {
        moveHistory.filter { !it.undone }
            .groupBy { it.batchId }
            .map { (id, entries) -> JournalBatch(id, entries, entries.maxOf { it.movedAt }) }
            .sortedByDescending { it.latestAt }
    }

    val wallpapers = remember(buckets) { buckets.firstOrNull { it.key == "wallpapers" } }
    val artworks = remember(buckets) { buckets.firstOrNull { it.key == "artworks" } }
    val ecchi = remember(buckets) { buckets.firstOrNull { it.key == "ecchi" } }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = navBottom + 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "bucketStrip") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                JournalBucketTile(
                    bucketKey = "wallpapers",
                    label = "Wallpapers",
                    count = imagesByBucket["wallpapers"].orEmpty().size,
                    onClick = { wallpapers?.let(onOpenBucket) },
                    modifier = Modifier.weight(1f)
                )
                JournalBucketTile(
                    bucketKey = "artworks",
                    label = "Artworks",
                    count = imagesByBucket["artworks"].orEmpty().size,
                    onClick = { artworks?.let(onOpenBucket) },
                    modifier = Modifier.weight(1f)
                )
                JournalBucketTile(
                    bucketKey = "ecchi",
                    label = ecchi?.displayName ?: "Private",
                    count = imagesByBucket["ecchi"].orEmpty().size,
                    onClick = { ecchi?.let(onOpenBucket) },
                    modifier = Modifier.weight(1f)
                )
                JournalBucketTile(
                    bucketKey = "needs_review",
                    label = "Review",
                    count = reviewItems.size,
                    onClick = { onOpenQuestions(null, null) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item(key = "scanCard") {
            JournalScanCard(
                settings = settings,
                enabledInboxCount = watchedFolders.count { it.enabled },
                onOpenScan = onOpenScan,
                onStartScan = onStartScan,
                onStopScan = onStopScan
            )
        }

        if (stagedImages.isNotEmpty()) {
            item(key = "stagedCard") {
                JournalStagedCard(
                    stagedImages = stagedImages,
                    bucketNames = bucketNames,
                    onApproveAll = onApproveAllStaged,
                    onReviewFirst = { onOpenQuestions(null, null) }
                )
            }
        }

        items(questionGroups, key = { "q-${it.sourceFolder}" }) { group ->
            JournalTimelineEntry(
                nodeColor = LocalKuraColors.current.review,
                nodeIcon = Icons.Rounded.HelpOutline
            ) {
                JournalQuestionFeedCard(
                    group = group,
                    lockedKeys = lockedKeys,
                    onLater = { deferredSources = deferredSources + group.sourceFolder },
                    onAnswer = { onOpenQuestions(group.sourceFolder, if (group.closeCallsOnly) "close" else null) }
                )
            }
        }

        items(batches, key = { "b-${it.id}" }) { batch ->
            val isTrash = batch.entries.all { it.bucketKey == "trash" }
            JournalTimelineEntry(
                nodeColor = if (isTrash) LocalKuraColors.current.trash else LocalKuraColors.current.wallpapers,
                nodeIcon = if (isTrash) Icons.Rounded.Close else Icons.Rounded.Check
            ) {
                JournalBatchCard(
                    batch = batch,
                    bucketNames = bucketNames,
                    lockedKeys = lockedKeys,
                    imageByPath = imageByPath,
                    onUndo = { onUndoBatch(batch.id) },
                    onOpen = {
                        val list = batch.entries.mapNotNull { imageByPath[it.toPath] }
                        if (list.isNotEmpty()) onOpenViewer(list.first(), list)
                    }
                )
            }
        }

        if (questionGroups.isEmpty() && batches.isEmpty() && stagedImages.isEmpty()) {
            item(key = "emptyFeed") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "Quiet ledger",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Scan your inboxes to log undoable batches and close-call questions here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun JournalBucketTile(
    bucketKey: String,
    label: String,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = kuraBucketColor(bucketKey)
    val onAccent = LocalKuraColors.current.onBucket
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(22.dp),
        modifier = modifier
            .height(84.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(accent)
            ) {
                Icon(
                    kuraBucketIcon(bucketKey),
                    contentDescription = null,
                    tint = onAccent,
                    modifier = Modifier.size(14.dp)
                )
            }
            Column {
                Text(
                    "$count",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun JournalScanCard(
    settings: AppSettings,
    enabledInboxCount: Int,
    onOpenScan: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit
) {
    val fraction = if (settings.scanTotal > 0) (settings.scanDone.toFloat() / settings.scanTotal).coerceIn(0f, 1f) else 0f
    val bg = if (settings.isScanning) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
    val fg = if (settings.isScanning) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val sub = if (settings.isScanning) fg.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .clickable { if (settings.isScanning) onOpenScan() else onStartScan() }
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = if (settings.isScanning) 8.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            settings.scanThermalPaused -> "Paused to cool"
                            settings.isScanning -> "Sorting your inboxes"
                            else -> "Ready to sort"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = if (settings.isScanning) {
                            "${settings.scanStatusText}"
                        } else {
                            "$enabledInboxCount inboxes watching · ${if (settings.dryRunMode) "dry-run" else "live"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = sub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (settings.isScanning) {
                    Text(
                        text = "${settings.scanDone} / ${settings.scanTotal}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    FilledTonalButton(
                        onClick = onStartScan,
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Scan")
                    }
                }
            }

            if (settings.isScanning) {
                if (settings.scanTotal > 0) {
                    LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().padding(end = 4.dp))
                } else {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth().padding(end = 4.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val msText = if (settings.scanMsPerImage > 0) " · ${settings.scanMsPerImage} ms/img" else ""
                        Text(
                            "${settings.scanTimeLeft.ifEmpty { "working" }}$msText",
                            style = MaterialTheme.typography.labelSmall,
                            color = sub
                        )
                        ScanTempPill(settings = settings)
                    }
                    IconButton(onClick = onStopScan, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Pause, contentDescription = "Stop scan", tint = fg)
                    }
                }
            }
        }
    }
}

@Composable
private fun JournalStagedCard(
    stagedImages: List<IndexedImage>,
    bucketNames: Map<String, String>,
    onApproveAll: () -> Unit,
    onReviewFirst: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val counts = remember(stagedImages) {
        stagedImages.groupingBy { it.proposedBucket }.eachCount()
            .entries.sortedByDescending { it.value }
    }
    val total = stagedImages.size.coerceAtLeast(1)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "${stagedImages.size} staged for approval",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    "dry-run",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(modifier = Modifier.fillMaxWidth().height(8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                counts.forEach { (key, n) ->
                    Box(
                        modifier = Modifier
                            .weight(n.toFloat() / total)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp))
                            .background(kuraBucketColor(key))
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                counts.forEach { (key, n) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(kuraBucketColor(key)))
                        Text(
                            "$n ${bucketNames[key] ?: key}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onApproveAll()
                    },
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Text("Approve & move ${stagedImages.size}", fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onReviewFirst) {
                    Text("Review first")
                }
            }
        }
    }
}

@Composable
private fun JournalTimelineEntry(
    nodeColor: Color,
    nodeIcon: ImageVector,
    content: @Composable () -> Unit
) {
    val palette = LocalKuraColors.current
    val spineColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier.width(30.dp).fillMaxHeight(),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 18.dp)
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(spineColor)
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(nodeColor)
                    .border(3.dp, MaterialTheme.colorScheme.background, CircleShape)
            ) {
                Icon(
                    nodeIcon,
                    contentDescription = null,
                    tint = palette.onBucket,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Box(modifier = Modifier.weight(1f)) {
            content()
        }
    }
}

@Composable
private fun JournalQuestionFeedCard(
    group: SourceQuestionGroup,
    lockedKeys: Set<String>,
    onLater: () -> Unit,
    onAnswer: () -> Unit
) {
    val palette = LocalKuraColors.current
    val reviewColor = palette.review
    val count = group.items.size
    val title = formatQuestionGroupTitle(group)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, reviewColor.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
    ) {
        Column(
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                Text(
                    text = relativeTime(group.latestAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                group.items.take(3).forEach { img ->
                    val topTwo = remember(img.topTags, img.predClass, img.confidence) { extractTopTwo(img) }
                    val scoreLabel = if (topTwo.secondKey != null) {
                        "${(topTwo.firstProb * 100f).roundToInt()} / ${(topTwo.secondProb * 100f).roundToInt()}"
                    } else {
                        "${(topTwo.firstProb * 100f).roundToInt()}%"
                    }
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        if (img.isHiddenThumb(lockedKeys)) {
                            com.kura.sorter.ui.common.BlurredThumb(img.path, Modifier.fillMaxSize())
                        } else {
                            AsyncImage(
                                model = File(img.path),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Surface(
                                color = palette.scrim.copy(alpha = 0.82f),
                                contentColor = Color(0xFFE7EDE5),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                            ) {
                                Text(
                                    text = scoreLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onLater) {
                    Text("Later", fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.width(4.dp))
                Button(
                    onClick = onAnswer,
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text("Answer $count", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun JournalBatchCard(
    batch: JournalBatch,
    bucketNames: Map<String, String>,
    lockedKeys: Set<String>,
    imageByPath: Map<String, IndexedImage>,
    onUndo: () -> Unit,
    onOpen: () -> Unit
) {
    val palette = LocalKuraColors.current
    val entries = batch.entries
    val isTrash = remember(entries) { entries.all { it.bucketKey == "trash" } }
    val isStaged = remember(entries) { entries.all { it.isStagedHistory } }
    val split = remember(entries) {
        entries.groupingBy { it.bucketKey }.eachCount().entries.sortedByDescending { it.value }
    }
    val thumbs = remember(entries, imageByPath) {
        entries.asSequence().mapNotNull { imageByPath[it.toPath] }.take(5).toList()
    }
    val headline = when {
        isTrash && entries.size == 1 -> "Trashed 1 image"
        isTrash -> "Trashed ${entries.size} images"
        isStaged && entries.size == 1 -> "Staged 1 image"
        isStaged -> "Staged ${entries.size} images"
        entries.size == 1 -> "Sorted 1 image"
        else -> "Sorted ${entries.size} images"
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onOpen)
    ) {
        Column(
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                Text(
                    text = "#${batch.id.take(4)} · ${relativeTime(batch.latestAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (thumbs.isNotEmpty()) {
                Box(modifier = Modifier.height(52.dp)) {
                    thumbs.forEachIndexed { idx, img ->
                        Box(
                            modifier = Modifier
                                .offset(x = (idx * 44).dp)
                                .size(52.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .border(3.dp, MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        ) {
                            if (img.isHiddenThumb(lockedKeys)) {
                                com.kura.sorter.ui.common.BlurredThumb(img.path, Modifier.fillMaxSize())
                            } else {
                                AsyncImage(
                                    model = File(img.path),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }

            val total = entries.size.coerceAtLeast(1)
            Row(modifier = Modifier.fillMaxWidth().height(7.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                split.forEach { (key, count) ->
                    Box(
                        modifier = Modifier
                            .weight(count.toFloat() / total)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp))
                            .background(kuraBucketColor(key))
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                split.forEach { (key, count) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(kuraBucketColor(key)))
                        Text(
                            "$count",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            bucketNames[key] ?: key.replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onUndo) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Undo batch", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun relativeTime(t: Long): String {
    val m = TimeUnit.MILLISECONDS.toMinutes(System.currentTimeMillis() - t)
    return when {
        m < 1 -> "just now"
        m < 60 -> "$m min ago"
        m < 24 * 60 -> "${m / 60} h ago"
        else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(t))
    }
}
