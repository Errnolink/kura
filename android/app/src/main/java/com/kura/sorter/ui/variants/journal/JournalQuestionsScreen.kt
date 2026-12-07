@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.kura.sorter.ui.variants.journal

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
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
import kotlin.math.roundToInt

@Composable
fun JournalQuestionsScreen(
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
    var classFilter by remember(sourceFilter, initialClassFilter) { mutableStateOf(initialClassFilter) }
    var laterPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var revealedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var dismissedBulkClasses by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pickerItem by remember { mutableStateOf<IndexedImage?>(null) }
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
        if (sourceFilter != null && baseItems.isEmpty()) {
            onClearSourceFilter()
        }
    }
    LaunchedEffect(groups) {
        if (classFilter != null && groups.none { it.first == classFilter }) {
            classFilter = null
        }
    }
    LaunchedEffect(filtered) {
        val visible = filtered.map { it.path }.toSet()
        if (laterPaths.any { it !in visible }) {
            laterPaths = laterPaths.filter { it in visible }
        }
    }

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
                        JournalFilterChip(
                            selected = true,
                            label = "From $sourceFilter",
                            count = baseItems.size,
                            trailingClose = true,
                            onClick = onClearSourceFilter
                        )
                    }
                }
                item(key = "allChip") {
                    JournalFilterChip(
                        selected = classFilter == null,
                        label = "All",
                        count = baseItems.size,
                        onClick = { classFilter = null }
                    )
                }
                items(groups, key = { it.first }) { (key, label, count) ->
                    JournalFilterChip(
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

        val current = queue.firstOrNull()
        if (current != null) {
            item(key = "hero-${current.path}") {
                JournalHeroQuestionCard(
                    item = current,
                    validBucketKeys = validBucketKeys,
                    bucketNames = bucketNames,
                    blurred = current.isHiddenThumb(lockedKeys) && current.path !in revealedPaths,
                    onReveal = { revealedPaths = revealedPaths + current.path },
                    onOpenViewer = { onOpenViewer(current, queue) },
                    onAction = { action ->
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        when (action) {
                            is TriageAction.Move -> onMove(listOf(current), action.bucketKey)
                            TriageAction.Trash -> onTrash(listOf(current))
                        }
                    },
                    onNeither = { pickerItem = current },
                    onEcchi = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onMove(listOf(current), "ecchi")
                    },
                    onTrash = {
                        haptics.performHapticFeedback(HapticFeedbackType.Reject)
                        onTrash(listOf(current))
                    },
                    onLater = {
                        laterPaths = laterPaths.filterNot { it == current.path } + current.path
                    }
                )
            }
        }

        val firstUndo = lastUndoBatchEntries.firstOrNull()
        if (firstUndo != null) {
            item(key = "lastUndo-${firstUndo.batchId}") {
                val movedImage = imageByPath[firstUndo.toPath]
                val receipt = formatLastBatchReceipt(
                    entries = lastUndoBatchEntries,
                    bucketNames = bucketNames,
                    learnedCount = lastUndoLearnedCount,
                    totalUserLabels = userLabelCount
                )
                JournalLastAnswerReceipt(
                    title = receipt.title,
                    subtitle = receipt.subtitle,
                    thumbPath = movedImage?.path ?: firstUndo.toPath,
                    hideThumb = movedImage?.isHiddenThumb(lockedKeys) == true || firstUndo.bucketKey == "ecchi" || firstUndo.bucketKey in lockedKeys,
                    onUndo = { onUndoLast(firstUndo.batchId) }
                )
            }
        }

        items(bulkGroups, key = { "bulk-${it.classKey}" }) { bulk ->
            JournalBulkCard(
                group = bulk,
                onTrashAll = {
                    confirmTrashBulk = bulk
                },
                onOneByOne = {
                    dismissedBulkClasses = dismissedBulkClasses + bulk.classKey
                    classFilter = if (bulk.classKey == "memes") "meme" else "other"
                }
            )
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

    pickerItem?.let { item ->
        val palette = LocalKuraColors.current
        AlertDialog(
            onDismissRequest = { pickerItem = null },
            title = { Text("Choose collection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    targetBuckets.forEach { bucket ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onMove(listOf(item), bucket.key)
                                    pickerItem = null
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .background(kuraBucketColor(bucket.key), kuraBucketShape(bucket.key))
                                ) {
                                    Icon(
                                        kuraBucketIcon(bucket.key),
                                        contentDescription = null,
                                        tint = palette.onBucket,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Text(bucket.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.Reject)
                                onTrash(listOf(item))
                                pickerItem = null
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .background(MaterialTheme.colorScheme.error, kuraBucketShape("trash"))
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = palette.onBucket,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text("Trash", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickerItem = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun JournalFilterChip(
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
private fun JournalHeroQuestionCard(
    item: IndexedImage,
    validBucketKeys: Set<String>,
    bucketNames: Map<String, String>,
    blurred: Boolean,
    onReveal: () -> Unit,
    onOpenViewer: () -> Unit,
    onAction: (TriageAction) -> Unit,
    onNeither: () -> Unit,
    onEcchi: () -> Unit,
    onTrash: () -> Unit,
    onLater: () -> Unit
) {
    val palette = LocalKuraColors.current
    val topTwo = remember(item.topTags, item.predClass, item.confidence) { extractTopTwo(item) }
    val (action1, action2) = remember(item, validBucketKeys) { resolveTriageActions(item, validBucketKeys) }

    val label1 = actionLabel(action1, bucketNames)
    val label2 = actionLabel(action2, bucketNames)
    val color1 = actionColor(action1)
    val color2 = actionColor(action2)

    val secondClassForHeadline = topTwo.secondKey ?: when (action2) {
        is TriageAction.Move -> action2.bucketKey
        TriageAction.Trash -> "trash"
    }
    val headline = formatQuestionHeadline(topTwo.firstKey, secondClassForHeadline, bucketNames)
    val p1 = (topTwo.firstProb * 100f).roundToInt()
    val p2 = (topTwo.secondProb * 100f).roundToInt()
    val name1 = bucketNames[topTwo.firstKey] ?: topTwo.firstKey.replaceFirstChar { it.uppercase() }
    val name2 = topTwo.secondKey?.let { bucketNames[it] ?: it.replaceFirstChar { c -> c.uppercase() } }
    val pctLine = if (name2 != null) {
        "$name1 $p1% · $name2 $p2%"
    } else {
        "$name1 $p1% · ${item.sourceFolder}"
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(30.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(232.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable {
                        if (blurred) onReveal() else onOpenViewer()
                    }
            ) {
                AsyncImage(
                    model = File(item.path),
                    contentDescription = File(item.path).name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (blurred) Modifier.blur(40.dp) else Modifier)
                )
                if (blurred) {
                    Surface(
                        color = palette.scrim.copy(alpha = 0.80f),
                        contentColor = palette.ecchi,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .border(1.dp, palette.ecchi.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Sensitive · tap to reveal", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ScrimMetricPill("p ${String.format(Locale.US, "%.2f", item.confidence)}", palette.scrim)
                    ScrimMetricPill("margin ${String.format(Locale.US, "%.2f", item.margin)}", palette.scrim)
                }
            }

            Column(
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = pctLine,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val leftShape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 10.dp, bottomEnd = 10.dp)
                    val rightShape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp, topEnd = 28.dp, bottomEnd = 28.dp)

                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = leftShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .clip(leftShape)
                            .clickable { onAction(action1) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)
                        ) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(color1))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = label1,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shape = rightShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .clip(rightShape)
                            .clickable { onAction(action2) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)
                        ) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(color2))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = label2,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onNeither, contentPadding = PaddingValues(horizontal = 10.dp)) {
                        Text("Neither", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (TriageAction.Move("ecchi") != action1 && TriageAction.Move("ecchi") != action2) {
                        TextButton(onClick = onEcchi, contentPadding = PaddingValues(horizontal = 10.dp)) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(4.dp))
                            Text(bucketNames["ecchi"] ?: "Private", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (action1 != TriageAction.Trash && action2 != TriageAction.Trash) {
                        TextButton(onClick = onTrash, contentPadding = PaddingValues(horizontal = 10.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(4.dp))
                            Text("Trash", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    TextButton(onClick = onLater, contentPadding = PaddingValues(horizontal = 10.dp)) {
                        Text("Later", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScrimMetricPill(text: String, scrim: Color) {
    Surface(
        color = scrim.copy(alpha = 0.80f),
        contentColor = Color(0xFFE7EDE5),
        shape = RoundedCornerShape(10.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun JournalLastAnswerReceipt(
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
                    com.kura.sorter.ui.common.BlurredThumb(thumbPath, Modifier.fillMaxSize())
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
private fun JournalBulkCard(
    group: BulkReviewGroup,
    onTrashAll: () -> Unit,
    onOneByOne: () -> Unit
) {
    val pct = (group.avgConfidence * 100f).roundToInt()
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

private fun actionLabel(action: TriageAction, bucketNames: Map<String, String>): String = when (action) {
    is TriageAction.Move -> bucketNames[action.bucketKey] ?: action.bucketKey.replaceFirstChar { it.uppercase() }
    TriageAction.Trash -> "Trash"
}

@Composable
private fun actionColor(action: TriageAction): Color = when (action) {
    is TriageAction.Move -> kuraBucketColor(action.bucketKey)
    TriageAction.Trash -> LocalKuraColors.current.trash
}
