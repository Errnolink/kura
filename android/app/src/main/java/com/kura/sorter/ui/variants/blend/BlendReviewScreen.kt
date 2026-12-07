@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.kura.sorter.ui.variants.blend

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.kura.sorter.data.db.isHiddenThumb
import com.kura.sorter.ui.common.BlurredThumb
import com.kura.sorter.ui.common.MixedAnswerButtons
import com.kura.sorter.ui.common.TopTwoTagStrip
import com.kura.sorter.ui.review.WhatIfSettleCard
import com.kura.sorter.ui.review.reasonKey
import com.kura.sorter.ui.review.reasonLabel
import com.kura.sorter.ui.theme.LocalKuraColors
import com.kura.sorter.ui.theme.kuraBucketColor
import com.kura.sorter.ui.theme.kuraBucketIcon
import com.kura.sorter.ui.theme.kuraBucketShape
import com.kura.sorter.ui.variants.BulkReviewGroup
import com.kura.sorter.ui.variants.TriageAction
import com.kura.sorter.ui.variants.extractTopTwo
import com.kura.sorter.ui.variants.filterQuestionsBySource
import com.kura.sorter.ui.variants.findConfidentBulkGroups
import com.kura.sorter.ui.variants.formatLastBatchReceipt
import com.kura.sorter.ui.variants.formatQuestionHeadline
import com.kura.sorter.ui.variants.resolveTriageActions
import java.io.File
import java.util.Locale

@Composable
fun BlendReviewScreen(
    reviewItems: List<IndexedImage>,
    allImages: List<IndexedImage>,
    buckets: List<TargetBucket>,
    settings: AppSettings,
    lastUndoBatchEntries: List<MoveHistory>,
    lastUndoLearnedCount: Int,
    userLabelCount: Int,
    sourceFilter: String?,
    initialClassFilter: String? = null,
    onClearSourceFilter: () -> Unit,
    onMove: (List<IndexedImage>, String) -> Unit,
    onTrash: (List<IndexedImage>) -> Unit,
    onOpenViewer: (IndexedImage, List<IndexedImage>) -> Unit,
    onUndoLast: (String) -> Unit,
    onSettleCloseCalls: (Float, List<IndexedImage>) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    var listMode by remember { mutableStateOf(false) }
    var classFilter by remember(sourceFilter, initialClassFilter) { mutableStateOf(initialClassFilter) }
    var laterPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var revealedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var dismissedBulkClasses by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmTrashBulk by remember { mutableStateOf<BulkReviewGroup?>(null) }

    val targetBuckets = remember(buckets) { buckets.filter { it.key != "needs_review" } }
    val validBucketKeys = remember(targetBuckets) { targetBuckets.map { it.key }.toSet() }
    val bucketNames = remember(buckets) { buckets.associate { it.key to it.displayName } }
    val lockedKeys = remember(buckets) { buckets.filter { it.isLocked }.map { it.key }.toSet() }
    val imageByPath = remember(allImages) { allImages.associateBy { it.path } }

    val baseItems = remember(reviewItems, sourceFilter) {
        filterQuestionsBySource(reviewItems, sourceFilter)
    }
    val groups = remember(baseItems) {
        val order = listOf("close", "meme", "guard", "other")
        baseItems.groupingBy { reasonKey(it.gateReason) }.eachCount()
            .map { (k, n) -> Triple(k, reasonLabel(k), n) }
            .sortedBy { order.indexOf(it.first) }
    }
    val filtered = remember(baseItems, classFilter) {
        val list = if (classFilter == null) baseItems else baseItems.filter { reasonKey(it.gateReason) == classFilter }
        list.sortedWith(compareBy<IndexedImage> { it.margin }.thenBy { it.confidence })
    }
    val queue = remember(filtered, laterPaths) {
        if (laterPaths.isEmpty()) {
            filtered
        } else {
            val byPath = filtered.associateBy { it.path }
            val laterSet = laterPaths.toSet()
            filtered.filter { it.path !in laterSet } + laterPaths.mapNotNull { byPath[it] }
        }
    }
    val bulkGroups = remember(baseItems, dismissedBulkClasses) {
        findConfidentBulkGroups(baseItems).filter { it.classKey !in dismissedBulkClasses }
    }
    val hasCloseCalls = remember(baseItems) {
        baseItems.any { it.gateReason.startsWith("low_margin") && !it.gateReason.startsWith("ecchi_guard") }
    }

    LaunchedEffect(sourceFilter, baseItems) {
        if (sourceFilter != null && baseItems.isEmpty()) onClearSourceFilter()
    }
    LaunchedEffect(groups) {
        if (classFilter != null && groups.none { it.first == classFilter }) classFilter = null
    }
    LaunchedEffect(filtered) {
        val visible = filtered.map { it.path }.toSet()
        if (laterPaths.any { it !in visible }) laterPaths = laterPaths.filter { it in visible }
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val firstUndo = lastUndoBatchEntries.firstOrNull()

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
        item(key = "controls") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (queue.isEmpty()) "All clear" else "${queue.size} sorted by margin",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (firstUndo != null) {
                        FilledTonalButton(
                            onClick = { onUndoLast(firstUndo.batchId) },
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(38.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Rewind", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    BlendModeToggle(
                        listMode = listMode,
                        onSelectCard = { listMode = false },
                        onSelectList = { listMode = true }
                    )
                }
            }
        }

        if (reviewItems.isEmpty()) {
            item(key = "empty") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 72.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("No open questions", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Every answered card teaches Kura for future scans.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            return@LazyColumn
        }

        item(key = "chips") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (sourceFilter != null) {
                    item(key = "srcChip") {
                        BlendFilterChip(
                            selected = true,
                            label = "From $sourceFilter",
                            count = baseItems.size,
                            trailingClose = true,
                            onClick = onClearSourceFilter
                        )
                    }
                }
                item(key = "allChip") {
                    BlendFilterChip(
                        selected = classFilter == null,
                        label = "All",
                        count = baseItems.size,
                        onClick = { classFilter = null }
                    )
                }
                items(groups, key = { it.first }) { (key, label, count) ->
                    BlendFilterChip(
                        selected = classFilter == key,
                        label = label,
                        count = count,
                        isGuard = key == "guard",
                        onClick = { classFilter = if (classFilter == key) null else key }
                    )
                }
            }
        }

        if (hasCloseCalls && (classFilter == null || classFilter == "close")) {
            item(key = "settle") {
                WhatIfSettleCard(
                    reviewItems = baseItems,
                    settings = settings,
                    validBucketKeys = validBucketKeys,
                    bucketNames = bucketNames,
                    onApply = { margin -> onSettleCloseCalls(margin, baseItems) },
                    initiallyExpanded = false
                )
            }
        }

        if (listMode) {
            itemsIndexed(queue, key = { _, it -> "row-${it.path}" }) { index, item ->
                val shape = when {
                    queue.size == 1 -> RoundedCornerShape(24.dp)
                    index == 0 -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 8.dp, bottomEnd = 8.dp)
                    index == queue.lastIndex -> RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
                    else -> RoundedCornerShape(10.dp)
                }
                BlendTriageRow(
                    item = item,
                    validBucketKeys = validBucketKeys,
                    bucketNames = bucketNames,
                    lockedKeys = lockedKeys,
                    shape = shape,
                    onOpen = { onOpenViewer(item, queue) },
                    onAction = { action ->
                        when (action) {
                            is TriageAction.Move -> onMove(listOf(item), action.bucketKey)
                            TriageAction.Trash -> onTrash(listOf(item))
                        }
                    }
                )
            }
        } else {
            val current = queue.firstOrNull()
            if (current != null) {
                item(key = "card-${current.path}") {
                    BlendHeroQuestionCard(
                        item = current,
                        targetBuckets = targetBuckets,
                        validBucketKeys = validBucketKeys,
                        bucketNames = bucketNames,
                        blurred = current.isHiddenThumb(lockedKeys) && current.path !in revealedPaths,
                        onReveal = { revealedPaths = revealedPaths + current.path },
                        onOpenViewer = { onOpenViewer(current, queue) },
                        onMove = { key -> onMove(listOf(current), key) },
                        onTrash = { onTrash(listOf(current)) },
                        onLater = { laterPaths = laterPaths.filterNot { it == current.path } + current.path }
                    )
                }
            }

            if (firstUndo != null) {
                item(key = "lastUndo-${firstUndo.batchId}") {
                    val movedImage = imageByPath[firstUndo.toPath]
                    val receipt = formatLastBatchReceipt(
                        entries = lastUndoBatchEntries,
                        bucketNames = bucketNames,
                        learnedCount = lastUndoLearnedCount,
                        totalUserLabels = userLabelCount
                    )
                    BlendLastAnswerReceipt(
                        title = receipt.title,
                        subtitle = receipt.subtitle,
                        thumbPath = movedImage?.path ?: firstUndo.toPath,
                        hideThumb = movedImage?.isHiddenThumb(lockedKeys) == true || firstUndo.bucketKey == "ecchi" || firstUndo.bucketKey in lockedKeys,
                        onUndo = { onUndoLast(firstUndo.batchId) }
                    )
                }
            }

            items(bulkGroups, key = { "bulk-${it.classKey}" }) { bulk ->
                BlendBulkCard(
                    group = bulk,
                    onTrashAll = { confirmTrashBulk = bulk },
                    onOneByOne = {
                        dismissedBulkClasses = dismissedBulkClasses + bulk.classKey
                        classFilter = if (bulk.classKey == "memes") "meme" else "other"
                    }
                )
            }
        }
    }

    confirmTrashBulk?.let { bulk ->
        AlertDialog(
            onDismissRequest = { confirmTrashBulk = null },
            title = { Text("Trash all ${bulk.items.size} ${bulk.labelPlural}?") },
            text = { Text("They will move to Kura's Trash folder. You can undo the batch afterward.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Reject)
                        onTrash(bulk.items)
                        confirmTrashBulk = null
                    }
                ) {
                    Text("Trash all ${bulk.items.size}", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmTrashBulk = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun BlendModeToggle(
    listMode: Boolean,
    onSelectCard: () -> Unit,
    onSelectList: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        val leftShape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 6.dp, bottomEnd = 6.dp)
        val rightShape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 18.dp, bottomEnd = 18.dp)
        Surface(
            color = if (!listMode) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = if (!listMode) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            shape = leftShape,
            modifier = Modifier
                .size(width = 42.dp, height = 38.dp)
                .clip(leftShape)
                .clickable(onClick = onSelectCard)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Style, contentDescription = "Card view", modifier = Modifier.size(19.dp))
            }
        }
        Surface(
            color = if (listMode) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = if (listMode) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            shape = rightShape,
            modifier = Modifier
                .size(width = 42.dp, height = 38.dp)
                .clip(rightShape)
                .clickable(onClick = onSelectList)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = "List view", modifier = Modifier.size(19.dp))
            }
        }
    }
}

@Composable
private fun BlendFilterChip(
    selected: Boolean,
    label: String,
    count: Int,
    isGuard: Boolean = false,
    trailingClose: Boolean = false,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        shape = shape,
        modifier = Modifier
            .height(34.dp)
            .clip(shape)
            .then(
                if (selected) Modifier else Modifier.border(1.dp, MaterialTheme.colorScheme.outline, shape)
            )
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isGuard) {
                Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(14.dp))
            }
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(
                "$count",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
            if (trailingClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Clear filter", modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun BlendHeroQuestionCard(
    item: IndexedImage,
    targetBuckets: List<TargetBucket>,
    validBucketKeys: Set<String>,
    bucketNames: Map<String, String>,
    blurred: Boolean,
    onReveal: () -> Unit,
    onOpenViewer: () -> Unit,
    onMove: (String) -> Unit,
    onTrash: () -> Unit,
    onLater: () -> Unit
) {
    val palette = LocalKuraColors.current
    val topTwo = remember(item.topTags, item.predClass, item.confidence) { extractTopTwo(item) }
    val (_, action2) = remember(item, validBucketKeys) { resolveTriageActions(item, validBucketKeys) }
    val secondClassForHeadline = topTwo.secondKey ?: when (action2) {
        is TriageAction.Move -> action2.bucketKey
        TriageAction.Trash -> "trash"
    }
    val headline = formatQuestionHeadline(topTwo.firstKey, secondClassForHeadline, bucketNames)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(30.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(252.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable {
                        if (blurred) onReveal() else onOpenViewer()
                    }
            ) {
                if (blurred) {
                    BlurredThumb(
                        path = item.path,
                        modifier = Modifier.fillMaxSize(),
                        radius = 24.dp
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(18.dp))
                            .background(palette.scrim.copy(alpha = 0.82f))
                            .border(1.dp, palette.ecchi.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = palette.ecchi, modifier = Modifier.size(16.dp))
                        Text("Sensitive · tap to reveal", color = palette.ecchi, style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    AsyncImage(
                        model = File(item.path),
                        contentDescription = File(item.path).name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, palette.scrim.copy(alpha = 0.86f))
                            )
                        )
                        .padding(start = 12.dp, end = 12.dp, top = 26.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TopTwoTagStrip(
                        topTwo = topTwo,
                        bucketNames = bucketNames,
                        onScrim = true
                    )
                    Text(
                        text = "margin ${String.format(Locale.US, "%.2f", item.margin)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.84f)
                    )
                }
            }

            Column(
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = item.sourceFolder.ifBlank { "Inbox" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                MixedAnswerButtons(
                    item = item,
                    targetBuckets = targetBuckets,
                    bucketNames = bucketNames,
                    onMove = onMove,
                    onTrash = onTrash,
                    onSkip = onLater
                )
            }
        }
    }
}

@Composable
private fun BlendTriageRow(
    item: IndexedImage,
    validBucketKeys: Set<String>,
    bucketNames: Map<String, String>,
    lockedKeys: Set<String>,
    shape: RoundedCornerShape,
    onOpen: () -> Unit,
    onAction: (TriageAction) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val palette = LocalKuraColors.current
    val topTwo = remember(item.topTags, item.predClass, item.confidence) { extractTopTwo(item) }
    val (primaryAction, secondaryAction) = remember(item, validBucketKeys) {
        resolveTriageActions(item, validBucketKeys)
    }
    val fileName = remember(item.path) { File(item.path).name }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .padding(start = 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                if (item.isHiddenThumb(lockedKeys)) {
                    BlurredThumb(item.path, Modifier.fillMaxSize())
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = "Protected",
                        tint = palette.ecchi,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    AsyncImage(
                        model = File(item.path),
                        contentDescription = fileName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = fileName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                TopTwoTagStrip(
                    topTwo = topTwo,
                    bucketNames = bucketNames,
                    onScrim = false
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ShapedQuickAnswerPad(
                    action = primaryAction,
                    emphasized = true,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onAction(primaryAction)
                    }
                )
                ShapedQuickAnswerPad(
                    action = secondaryAction,
                    emphasized = false,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onAction(secondaryAction)
                    }
                )
            }
        }
    }
}

@Composable
private fun ShapedQuickAnswerPad(
    action: TriageAction,
    emphasized: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalKuraColors.current
    val key = when (action) {
        is TriageAction.Move -> action.bucketKey
        TriageAction.Trash -> "trash"
    }
    val color = if (action == TriageAction.Trash) palette.trash else kuraBucketColor(key)
    val bg = if (emphasized) color else color.copy(alpha = 0.22f)
    val fg = if (emphasized) palette.onBucket else color
    val shape = kuraBucketShape(key)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(38.dp)
            .clip(shape)
            .background(bg, shape)
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = kuraBucketIcon(key),
            contentDescription = key,
            tint = fg,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun BlendLastAnswerReceipt(
    title: String,
    subtitle: String,
    thumbPath: String,
    hideThumb: Boolean,
    onUndo: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp))
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                if (hideThumb) {
                    BlurredThumb(thumbPath, Modifier.fillMaxSize())
                } else {
                    AsyncImage(
                        model = File(thumbPath),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = onUndo) {
                Text("Undo", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun BlendBulkCard(
    group: BulkReviewGroup,
    onTrashAll: () -> Unit,
    onOneByOne: () -> Unit
) {
    val pct = (group.avgConfidence * 100f).toInt()
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "${group.items.size} look like ${group.labelPlural}",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Average confidence $pct%. Answer them together?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onTrashAll,
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Trash all ${group.items.size}", fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onOneByOne) {
                    Text("One by one", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
