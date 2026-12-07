@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.kura.sorter.ui.variants.pulse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.kura.sorter.data.db.hideThumbnail
import com.kura.sorter.ui.review.ReviewFlickDeck
import com.kura.sorter.ui.review.WhatIfSettleCard
import com.kura.sorter.ui.review.reasonKey
import com.kura.sorter.ui.review.reasonLabel
import com.kura.sorter.ui.theme.LocalKuraColors
import com.kura.sorter.ui.theme.kuraBucketColor
import com.kura.sorter.ui.theme.kuraBucketShort
import com.kura.sorter.ui.variants.TriageAction
import com.kura.sorter.ui.variants.extractTopTwo
import com.kura.sorter.ui.variants.formatTopTwoShort
import com.kura.sorter.ui.variants.resolveTriageActions
import java.io.File

@Composable
fun PulseReviewScreen(
    reviewItems: List<IndexedImage>,
    buckets: List<TargetBucket>,
    settings: AppSettings,
    lastUndoBatch: MoveHistory?,
    onMove: (List<IndexedImage>, String) -> Unit,
    onTrash: (List<IndexedImage>) -> Unit,
    onOpenViewer: (IndexedImage, List<IndexedImage>) -> Unit,
    onUndoLast: (String) -> Unit,
    onSettleCloseCalls: (Float, List<IndexedImage>) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier
) {
    var deckMode by remember { mutableStateOf(false) }
    var classFilter by remember { mutableStateOf<String?>(null) }
    var skippedOrder by remember { mutableStateOf<List<String>>(emptyList()) }
    var revealedPaths by remember { mutableStateOf(setOf<String>()) }

    val targetBuckets = remember(buckets) { buckets.filter { it.key != "needs_review" } }
    val validBucketKeys = remember(targetBuckets) { targetBuckets.map { it.key }.toSet() }
    val bucketNames = remember(buckets) { buckets.associate { it.key to it.displayName } }

    val groups = remember(reviewItems) {
        val order = listOf("close", "meme", "guard", "other")
        reviewItems.groupingBy { reasonKey(it.gateReason) }.eachCount()
            .map { (k, n) -> Triple(k, reasonLabel(k), n) }
            .sortedBy { order.indexOf(it.first) }
    }
    val sortedShown = remember(reviewItems, classFilter) {
        val filtered = if (classFilter == null) reviewItems else reviewItems.filter { reasonKey(it.gateReason) == classFilter }
        filtered.sortedWith(compareBy<IndexedImage> { it.margin }.thenBy { it.confidence })
    }
    val hasCloseCalls = remember(reviewItems) {
        reviewItems.any { it.gateReason.startsWith("low_margin") && !it.gateReason.startsWith("ecchi_guard") }
    }

    LaunchedEffect(classFilter) {
        skippedOrder = emptyList()
    }
    LaunchedEffect(groups, sortedShown) {
        if (classFilter != null && groups.none { it.first == classFilter }) {
            classFilter = null
        }
        val visible = sortedShown.map { it.path }.toSet()
        if (skippedOrder.any { it !in visible }) skippedOrder = skippedOrder.filter { it in visible }
    }

    val deckQueue = remember(sortedShown, skippedOrder) {
        if (skippedOrder.isEmpty()) {
            sortedShown
        } else {
            val byPath = sortedShown.associateBy { it.path }
            val skippedSet = skippedOrder.toSet()
            sortedShown.filter { it.path !in skippedSet } + skippedOrder.mapNotNull { byPath[it] }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 86.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (deckMode && deckQueue.isNotEmpty()) {
                val laneSuffix = classFilter?.let { " · ${reasonLabel(it).lowercase()}" } ?: ""
                Text(
                    text = "1 of ${deckQueue.size}$laneSuffix",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Text(
                    text = "${sortedShown.size} sorted by margin",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (lastUndoBatch != null) {
                    FilledTonalButton(
                        onClick = { onUndoLast(lastUndoBatch.batchId) },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(40.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Undo", style = MaterialTheme.typography.labelLarge)
                    }
                }
                PulseModeToggle(
                    deckMode = deckMode,
                    onSelectList = { deckMode = false },
                    onSelectDeck = { deckMode = true }
                )
            }
        }

        if (reviewItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("Review queue is clear", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Low-confidence & non-gallery items appear here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            return
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                PulseFilterChip(
                    selected = classFilter == null,
                    label = "All",
                    count = reviewItems.size,
                    onClick = { classFilter = null }
                )
            }
            items(groups, key = { it.first }) { (key, label, count) ->
                PulseFilterChip(
                    selected = classFilter == key,
                    label = label,
                    count = count,
                    isGuard = key == "guard",
                    onClick = { classFilter = if (classFilter == key) null else key }
                )
            }
        }

        if (deckMode) {
            ReviewFlickDeck(
                queue = deckQueue,
                targetBuckets = targetBuckets,
                bucketNames = bucketNames,
                revealedPaths = revealedPaths,
                onReveal = { path -> revealedPaths = revealedPaths + path },
                onSkip = { path -> skippedOrder = skippedOrder.filterNot { it == path } + path },
                onMove = onMove,
                onTrash = onTrash,
                onOpenViewer = onOpenViewer,
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (hasCloseCalls && (classFilter == null || classFilter == "close")) {
                    item(key = "settlePanel") {
                        Box(modifier = Modifier.padding(bottom = 6.dp)) {
                            WhatIfSettleCard(
                                reviewItems = reviewItems,
                                settings = settings,
                                validBucketKeys = validBucketKeys,
                                bucketNames = bucketNames,
                                onApply = { margin -> onSettleCloseCalls(margin, reviewItems) },
                                initiallyExpanded = true
                            )
                        }
                    }
                }

                item(key = "queueHeader") {
                    val heading = classFilter?.let { reasonLabel(it).uppercase() } ?: "QUEUE"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "${sortedShown.size} $heading · BY MARGIN",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "TOP TWO",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                itemsIndexed(sortedShown, key = { _, it -> it.path }) { index, item ->
                    val shape = when {
                        sortedShown.size == 1 -> RoundedCornerShape(24.dp)
                        index == 0 -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 8.dp, bottomEnd = 8.dp)
                        index == sortedShown.lastIndex -> RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
                        else -> RoundedCornerShape(10.dp)
                    }
                    PulseTriageRow(
                        item = item,
                        validBucketKeys = validBucketKeys,
                        bucketNames = bucketNames,
                        shape = shape,
                        onOpen = { onOpenViewer(item, sortedShown) },
                        onAction = { action ->
                            when (action) {
                                is TriageAction.Move -> onMove(listOf(item), action.bucketKey)
                                TriageAction.Trash -> onTrash(listOf(item))
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PulseModeToggle(
    deckMode: Boolean,
    onSelectList: () -> Unit,
    onSelectDeck: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        val leftShape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 8.dp, bottomEnd = 8.dp)
        val rightShape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 20.dp, bottomEnd = 20.dp)
        Surface(
            color = if (!deckMode) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = if (!deckMode) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            shape = leftShape,
            modifier = Modifier
                .size(width = 44.dp, height = 40.dp)
                .clip(leftShape)
                .clickable(onClick = onSelectList)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = "Triage list", modifier = Modifier.size(20.dp))
            }
        }
        Surface(
            color = if (deckMode) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = if (deckMode) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            shape = rightShape,
            modifier = Modifier
                .size(width = 44.dp, height = 40.dp)
                .clip(rightShape)
                .clickable(onClick = onSelectDeck)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Style, contentDescription = "Deck view", modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun PulseFilterChip(
    selected: Boolean,
    label: String,
    count: Int,
    isGuard: Boolean = false,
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
                fontWeight = FontWeight.Bold,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PulseTriageRow(
    item: IndexedImage,
    validBucketKeys: Set<String>,
    bucketNames: Map<String, String>,
    shape: RoundedCornerShape,
    onOpen: () -> Unit,
    onAction: (TriageAction) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val topTwo = remember(item.topTags, item.predClass, item.confidence) { extractTopTwo(item) }
    val (primaryAction, secondaryAction) = remember(item, validBucketKeys) {
        resolveTriageActions(item, validBucketKeys)
    }
    val fileName = remember(item.path) { File(item.path).name }
    val firstColor = kuraBucketColor(topTwo.firstKey)
    val secondColor = topTwo.secondKey?.let { kuraBucketColor(it) } ?: MaterialTheme.colorScheme.surfaceContainerHighest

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
                .height(66.dp)
                .padding(start = 7.dp, end = 6.dp),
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
                AsyncImage(
                    model = File(item.path),
                    contentDescription = fileName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (item.hideThumbnail) Modifier.blur(20.dp) else Modifier)
                )
                if (item.hideThumbnail) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = "Protected",
                        tint = LocalKuraColors.current.ecchi,
                        modifier = Modifier.size(18.dp)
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = formatTopTwoShort(topTwo, bucketNames),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Row(
                        modifier = Modifier.width(74.dp).height(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val w1 = topTwo.firstProb.coerceAtLeast(0.05f)
                        Box(
                            modifier = Modifier
                                .weight(w1)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(2.dp))
                                .background(firstColor)
                        )
                        if (topTwo.secondKey != null && topTwo.secondProb > 0f) {
                            Box(
                                modifier = Modifier
                                    .weight(topTwo.secondProb.coerceAtLeast(0.05f))
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(secondColor)
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TriageAnswerButton(
                    action = primaryAction,
                    bucketNames = bucketNames,
                    emphasized = true,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onAction(primaryAction)
                    }
                )
                TriageAnswerButton(
                    action = secondaryAction,
                    bucketNames = bucketNames,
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
private fun TriageAnswerButton(
    action: TriageAction,
    bucketNames: Map<String, String>,
    emphasized: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalKuraColors.current
    val bg = if (emphasized) {
        when (action) {
            is TriageAction.Move -> kuraBucketColor(action.bucketKey)
            TriageAction.Trash -> palette.trash
        }
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val fg = if (emphasized) palette.onBucket else MaterialTheme.colorScheme.onSurfaceVariant
    val shape = RoundedCornerShape(12.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(38.dp)
            .clip(shape)
            .background(bg)
            .clickable(onClick = onClick)
    ) {
        when (action) {
            is TriageAction.Move -> Text(
                text = kuraBucketShort(action.bucketKey, bucketNames[action.bucketKey]),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = fg
            )
            TriageAction.Trash -> Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = "Trash",
                tint = fg,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
