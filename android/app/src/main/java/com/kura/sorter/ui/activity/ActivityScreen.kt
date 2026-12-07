package com.kura.sorter.ui.activity

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kura.sorter.data.db.AppSettings
import com.kura.sorter.data.db.IndexedImage
import com.kura.sorter.data.db.MoveHistory
import com.kura.sorter.data.db.TargetBucket
import com.kura.sorter.data.db.WatchedFolder
import com.kura.sorter.data.db.isHiddenThumb
import com.kura.sorter.data.db.isStagedHistory
import com.kura.sorter.ui.common.BlurredThumb
import java.io.File
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private val BatchColours = listOf(
    Color(0xFF7DADF9), Color(0xFF5FD8C4), Color(0xFFC4A5F0), Color(0xFFFFB870), Color(0xFFFF9D90), Color(0xFFA8B3D0)
)

private val KnownStagedBucketOrder = listOf("wallpapers", "artworks", "ecchi", "needs_review")

internal fun orderedStagedKeys(keys: Set<String>): List<String> {
    val knownSet = KnownStagedBucketOrder.toSet()
    return KnownStagedBucketOrder.filter { it in keys } + keys.filterNot { it in knownSet }.sorted()
}

internal data class ActivityDateSection(
    val dayKey: Long,
    val label: String,
    val batches: List<Batch>
)

internal fun formatActivityDayLabel(
    day: LocalDate,
    today: LocalDate,
    locale: Locale = Locale.getDefault()
): String = when (day) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> {
        val pattern = if (day.year == today.year) "d MMM" else "d MMM yyyy"
        day.format(DateTimeFormatter.ofPattern(pattern, locale))
    }
}

internal fun groupBatchesByDate(
    moveHistory: List<MoveHistory>,
    nowMs: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault()
): List<ActivityDateSection> {
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    val batches = moveHistory.filter { !it.undone }
        .groupBy { it.batchId }
        .map { (id, entries) -> Batch(id, entries, entries.maxOf { it.movedAt }) }
        .sortedByDescending { it.latestAt }
    return batches
        .groupBy { Instant.ofEpochMilli(it.latestAt).atZone(zone).toLocalDate() }
        .entries
        .sortedByDescending { it.key }
        .map { (day, dayBatches) ->
            ActivityDateSection(
                dayKey = day.toEpochDay(),
                label = formatActivityDayLabel(day, today, locale),
                batches = dayBatches
            )
        }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ActivityScreen(
    settings: AppSettings,
    watchedFolders: List<WatchedFolder>,
    targetBuckets: List<TargetBucket>,
    stagedImages: List<IndexedImage>,
    images: List<IndexedImage>,
    moveHistory: List<MoveHistory>,
    answerCount: Int,
    onToggleWatch: (Boolean) -> Unit,
    onSetDryRun: (Boolean) -> Unit,
    onApproveAllStaged: () -> Unit,
    onOverrideStaged: (IndexedImage, String) -> Unit,
    onAddWatchedFolder: () -> Unit,
    onToggleWatchedFolder: (Long, Boolean) -> Unit,
    onToggleSubfolders: (Long, Boolean) -> Unit,
    onRemoveWatchedFolder: (Long) -> Unit,
    onUndoBatch: (String) -> Unit,
    onStopScan: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenViewer: (IndexedImage, List<IndexedImage>) -> Unit,
    duplicates: DuplicateScanState,
    onFindDuplicates: () -> Unit,
    onTrashDuplicates: (List<DuplicateGroup>) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier
) {
    val bucketNames = remember(targetBuckets) { targetBuckets.associate { it.key to it.displayName } }
    val lockedKeys = remember(targetBuckets) { targetBuckets.filter { it.isLocked }.map { it.key }.toSet() }
    val imageByPath = remember(images) { images.associateBy { it.path } }
    val batchSections = remember(moveHistory) { groupBatchesByDate(moveHistory) }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val haptics = LocalHapticFeedback.current
    var expandedStaged by rememberSaveable { mutableStateOf(false) }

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
        item(key = "watch") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (settings.watchEnabled) "Auto-watch on" else "Auto-watch off",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                "${watchedFolders.count { it.enabled }} inboxes · " + if (settings.dryRunMode) "nothing moves without you" else "moves files on its own",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = settings.watchEnabled, onCheckedChange = onToggleWatch)
                    }

                    if (settings.isScanning) {
                        val fraction = if (settings.scanTotal > 0) (settings.scanDone.toFloat() / settings.scanTotal).coerceIn(0f, 1f) else 0f
                        LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${settings.scanDone} / ${settings.scanTotal} · ${settings.scanMsPerImage} ms/img",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                settings.scanTimeLeft,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(10.dp))
                            FilledTonalButton(onClick = onStopScan, shape = RoundedCornerShape(999.dp)) { Text("Stop") }
                        }
                    }

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = settings.dryRunMode,
                            onClick = { onSetDryRun(true) },
                            shape = SegmentedButtonDefaults.itemShape(0, 2)
                        ) { Text("Dry-run: stage first") }
                        SegmentedButton(
                            selected = !settings.dryRunMode,
                            onClick = { onSetDryRun(false) },
                            shape = SegmentedButtonDefaults.itemShape(1, 2)
                        ) { Text("Live: move on scan") }
                    }
                }
            }
        }

        item(key = "duplicates") {
            DuplicatesCard(
                state = duplicates,
                lockedKeys = lockedKeys,
                onFind = onFindDuplicates,
                onTrash = { groups ->
                    haptics.performHapticFeedback(HapticFeedbackType.Reject)
                    onTrashDuplicates(groups)
                },
                onOpenViewer = onOpenViewer
            )
        }

        if (stagedImages.isNotEmpty()) {
            item(key = "staged") {
                StagedCard(
                    staged = stagedImages,
                    bucketNames = bucketNames,
                    onApprove = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onApproveAllStaged()
                    },
                    onReviewFirst = onOpenReview
                )
            }
            if (expandedStaged) {
                itemsIndexed(stagedImages.asReversed(), key = { _, it -> "staged-${it.path}" }) { _, item ->
                    StagedRow(
                        item = item,
                        bucketNames = bucketNames,
                        lockedKeys = lockedKeys,
                        targetBuckets = targetBuckets,
                        staged = stagedImages,
                        onOverride = onOverrideStaged,
                        onOpenViewer = onOpenViewer
                    )
                }
            }
            item(key = "stagedToggle") {
                TextButton(onClick = { expandedStaged = !expandedStaged }) {
                    Text(if (expandedStaged) "Hide the queue" else "See the ${stagedImages.size} staged images")
                }
            }
        }

        batchSections.forEach { section ->
            item(key = "day-${section.dayKey}") {
                Text(
                    section.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            itemsIndexed(section.batches, key = { _, it -> it.id }) { _, batch ->
                BatchCard(
                    batch = batch,
                    bucketNames = bucketNames,
                    lockedKeys = lockedKeys,
                    imageByPath = imageByPath,
                    onUndo = { onUndoBatch(batch.id) },
                    onOpen = { openBatch(batch, imageByPath, onOpenViewer) }
                )
            }
        }

        if (batchSections.isEmpty() && stagedImages.isEmpty()) {
            item(key = "empty") {
                Text(
                    if (answerCount > 0) "You have taught Kura $answerCount times. Nothing else to show yet." else "Nothing has moved yet. Scan your inboxes and every batch lands here with an Undo.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        }

        item(key = "foldersHeader") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Inboxes", style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = onAddWatchedFolder) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add")
                }
            }
        }

        itemsIndexed(watchedFolders, key = { _, it -> "wf-${it.id}" }) { _, wf ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(wf.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(wf.path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Switch(checked = wf.enabled, onCheckedChange = { onToggleWatchedFolder(wf.id, it) })
                        IconButton(onClick = { onRemoveWatchedFolder(wf.id) }, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove folder", modifier = Modifier.size(18.dp))
                        }
                    }
                    FilterChip(
                        selected = wf.includeSubfolders,
                        onClick = { onToggleSubfolders(wf.id, !wf.includeSubfolders) },
                        label = { Text(if (wf.includeSubfolders) "Includes subfolders" else "Top folder only") }
                    )
                }
            }
        }
    }
}

internal data class Batch(val id: String, val entries: List<MoveHistory>, val latestAt: Long)

private fun openBatch(
    batch: Batch,
    imageByPath: Map<String, IndexedImage>,
    onOpenViewer: (IndexedImage, List<IndexedImage>) -> Unit
) {
    val list = batch.entries.mapNotNull { imageByPath[it.toPath] }
    if (list.isNotEmpty()) onOpenViewer(list.first(), list)
}

@Composable
private fun StagedCard(
    staged: List<IndexedImage>,
    bucketNames: Map<String, String>,
    onApprove: () -> Unit,
    onReviewFirst: () -> Unit
) {
    val splits = remember(staged) {
        val split = staged.groupingBy { it.proposedBucket }.eachCount()
        orderedStagedKeys(split.keys).map { k -> Split(k, split.getValue(k), colourFor(k)) }
    }
    Surface(
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth(),
        color = Color.Transparent,
        contentColor = Color(0xFFE6EAF7)
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF3A2B17), Color(0xFF2A2A3F)),
                        start = Offset.Zero,
                        end = Offset.Infinite
                    )
                )
                .border(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.3f), RoundedCornerShape(28.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${staged.size}",
                    style = MaterialTheme.typography.displayMedium,
                    modifier = Modifier.widthIn(min = 76.dp)
                )
                Column {
                    Text(
                        "STAGED · WAITING FOR YOU",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFFB870)
                    )
                    Text(
                        "Dry-run: nothing has moved yet",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFA8B3D0)
                    )
                }
            }
            SplitBar(splits, bucketNames = bucketNames, onDarkCard = true)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = onApprove,
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary
                    )
                ) {
                    Text("Approve & move", fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onReviewFirst) { Text("Review first", color = Color(0xFFFFB870)) }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SplitBar(split: List<Split>, bucketNames: Map<String, String>, onDarkCard: Boolean = false) {
    val total = split.sumOf { it.n }.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth().height(8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            split.forEach { s ->
                Box(
                    modifier = Modifier
                        .weight(s.n.toFloat() / total)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(999.dp))
                        .background(BatchColours[s.colour % BatchColours.size])
                )
            }
        }
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            split.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(8.dp).background(BatchColours[s.colour % BatchColours.size], CircleShape))
                    Text(
                        "${s.n} ${bucketNames[s.key] ?: s.key}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (onDarkCard) Color(0xFFA8B3D0) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private data class Split(val key: String, val n: Int, val colour: Int)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BatchCard(
    batch: Batch,
    bucketNames: Map<String, String>,
    lockedKeys: Set<String>,
    imageByPath: Map<String, IndexedImage>,
    onUndo: () -> Unit,
    onOpen: () -> Unit
) {
    val entries = batch.entries
    val split = remember(entries) {
        entries.groupingBy { it.bucketKey }.eachCount().entries.sortedBy { it.key }
            .map { Split(it.key, it.value, colourFor(it.key)) }
    }
    val thumbs = remember(entries, imageByPath, lockedKeys) {
        entries.asSequence().mapNotNull { imageByPath[it.toPath] }.filterNot { it.isHiddenThumb(lockedKeys) }.take(6).toList()
    }
    val newest = remember(entries) { entries.maxOf { it.movedAt } }
    val isTrash = remember(entries) { entries.all { it.bucketKey == "trash" } }
    val isStaged = remember(entries) { entries.all { it.isStagedHistory } }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
    ) {
        Row(modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 12.dp), verticalAlignment = Alignment.Top) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(34.dp)
                    .background(BatchColours[colourFor(split.firstOrNull()?.key ?: "") % BatchColours.size], CircleShape)
            ) {
                Icon(
                    if (isTrash) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.Undo,
                    contentDescription = null,
                    tint = Color(0xFF0A142B),
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${entries.size}",
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.widthIn(min = 44.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            when {
                                isTrash -> "to Trash"
                                isStaged && entries.size == 1 -> "image staged"
                                isStaged -> "images staged"
                                entries.size == 1 -> "image moved"
                                else -> "images moved"
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            relativeTime(newest),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(onClick = onUndo, shape = RoundedCornerShape(999.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Undo")
                    }
                }
                SplitBar(split, bucketNames = bucketNames)
                if (thumbs.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(thumbs, key = { _, it -> it.path }) { _, img ->
                            AsyncImage(
                                model = File(img.path),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(58.dp).clip(RoundedCornerShape(12.dp))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StagedRow(
    item: IndexedImage,
    bucketNames: Map<String, String>,
    lockedKeys: Set<String>,
    targetBuckets: List<TargetBucket>,
    staged: List<IndexedImage>,
    onOverride: (IndexedImage, String) -> Unit,
    onOpenViewer: (IndexedImage, List<IndexedImage>) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val hiddenThumb = item.isHiddenThumb(lockedKeys)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenViewer(item, staged) }
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (hiddenThumb) {
                BlurredThumb(
                    path = item.path,
                    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)),
                    radius = 16.dp
                )
            } else {
                AsyncImage(
                    model = File(item.path),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(File(item.path).name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${item.sourceFolder} · ${(item.confidence * 100).toInt()}% · ${prettyReason(item.gateReason)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                FilterChip(
                    selected = true,
                    onClick = { expanded = true },
                    label = { Text(bucketNames[item.proposedBucket] ?: item.proposedBucket) }
                )
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    targetBuckets.forEach { b ->
                        DropdownMenuItem(
                            text = { Text(b.displayName) },
                            onClick = {
                                onOverride(item, b.key)
                                expanded = false
                            }
                        )
                    }
                }
            }
        }
    }
}

internal fun prettyReason(reason: String): String = when {
    reason.startsWith("ecchi_guard") -> "ecchi check"
    reason.startsWith("low_margin") -> "close call"
    reason.startsWith("calibrated") -> "confident"
    reason.startsWith("review_class") -> "looks like " + reason.substringAfter(':')
    else -> reason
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


private fun colourFor(bucketKey: String): Int = when (bucketKey) {
    "wallpapers" -> 0
    "artworks" -> 1
    "ecchi" -> 2
    "needs_review" -> 3
    "trash" -> 4
    else -> 5
}
