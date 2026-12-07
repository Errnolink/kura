package com.kura.sorter.ui.review

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kura.sorter.data.db.AppSettings
import com.kura.sorter.data.db.IndexedImage
import com.kura.sorter.data.db.MoveHistory
import com.kura.sorter.data.db.TargetBucket
import com.kura.sorter.ui.variants.extractTopTwo
import com.kura.sorter.ui.variants.newCollectionName
import com.kura.sorter.data.db.hideThumbnail
import com.kura.sorter.data.db.secondGuess
import com.kura.sorter.data.db.secondGuessConfidence
import com.kura.sorter.ml.computeSettlePreview
import com.kura.sorter.ml.formatSettleSplit
import com.kura.sorter.ui.activity.prettyReason
import com.kura.sorter.ui.theme.LocalKuraColors
import com.kura.sorter.ui.theme.NavyDeep
import com.kura.sorter.ui.theme.kuraBucketColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private val EcchiLavender = Color(0xFFC4A5F0)

internal enum class DeckReleaseAction {
    NONE,
    ACCEPT,
    SECOND_GUESS,
    SKIP
}

internal fun decideDeckRelease(
    offsetX: Float,
    offsetY: Float,
    velocityX: Float,
    velocityY: Float,
    horizontalDistThreshold: Float,
    upDistThreshold: Float,
    horizontalVelThreshold: Float,
    upVelThreshold: Float,
    allowHorizontalCommit: Boolean
): DeckReleaseAction {
    val upTriggered = (offsetY < -upDistThreshold || (velocityY < -upVelThreshold && offsetY < 0f)) &&
        abs(offsetY) >= abs(offsetX) * 0.85f &&
        abs(offsetX) < horizontalDistThreshold
    if (upTriggered) return DeckReleaseAction.SKIP

    if (!allowHorizontalCommit) return DeckReleaseAction.NONE

    if (offsetX > horizontalDistThreshold || (velocityX > horizontalVelThreshold && offsetX > 0f)) {
        return DeckReleaseAction.ACCEPT
    }
    if (offsetX < -horizontalDistThreshold || (velocityX < -horizontalVelThreshold && offsetX < 0f)) {
        return DeckReleaseAction.SECOND_GUESS
    }
    return DeckReleaseAction.NONE
}

enum class ReviewStartMode {
    AUTO,
    DECK
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun ReviewScreen(
    reviewItems: List<IndexedImage>,
    buckets: List<TargetBucket>,
    settings: AppSettings,
    lastUndoBatch: MoveHistory?,
    onMove: (List<IndexedImage>, String) -> Unit,
    onTrash: (List<IndexedImage>) -> Unit,
    onOpenViewer: (IndexedImage, List<IndexedImage>) -> Unit,
    onUndoLast: (String) -> Unit,
    onSettleCloseCalls: (Float, List<IndexedImage>) -> Unit,
    startMode: ReviewStartMode = ReviewStartMode.AUTO,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier
) {
    var gridMode by remember(startMode) {
        mutableStateOf(
            when (startMode) {
                ReviewStartMode.DECK -> false
                ReviewStartMode.AUTO -> reviewItems.size > 24
            }
        )
    }
    var classFilter by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(setOf<String>()) }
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
    val shown = remember(reviewItems, classFilter) {
        if (classFilter == null) reviewItems else reviewItems.filter { reasonKey(it.gateReason) == classFilter }
    }
    val hasCloseCalls = remember(reviewItems) {
        reviewItems.any { it.gateReason.startsWith("low_margin") && !it.gateReason.startsWith("ecchi_guard") }
    }

    LaunchedEffect(classFilter) {
        selected = emptySet()
        skippedOrder = emptyList()
    }
    LaunchedEffect(groups, shown) {
        if (classFilter != null && groups.none { it.first == classFilter }) {
            classFilter = null
            selected = emptySet()
        }
        val visible = shown.map { it.path }.toSet()
        if (selected.any { it !in visible }) selected = selected.intersect(visible)
        if (skippedOrder.any { it !in visible }) skippedOrder = skippedOrder.filter { it in visible }
    }

    val deckQueue = remember(shown, skippedOrder) {
        if (skippedOrder.isEmpty()) {
            shown
        } else {
            val byPath = shown.associateBy { it.path }
            val skippedSet = skippedOrder.toSet()
            shown.filter { it.path !in skippedSet } + skippedOrder.mapNotNull { byPath[it] }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding())
            .navigationBarsPadding()
            .padding(horizontal = 14.dp)
            .padding(bottom = 86.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!gridMode && deckQueue.isNotEmpty()) {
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
                Spacer(Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (lastUndoBatch != null) {
                    FilledTonalButton(
                        onClick = { onUndoLast(lastUndoBatch.batchId) },
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(40.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Rewind", style = MaterialTheme.typography.labelLarge)
                    }
                }
                ModeToggleGroup(
                    gridMode = gridMode,
                    onSelectGrid = { gridMode = true },
                    onSelectDeck = { gridMode = false }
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

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = classFilter == null,
                    onClick = {
                        if (classFilter != null) {
                            classFilter = null
                            selected = emptySet()
                        }
                    },
                    label = { Text("All ${reviewItems.size}") }
                )
            }
            items(groups, key = { it.first }) { (key, label, count) ->
                FilterChip(
                    selected = classFilter == key,
                    onClick = {
                        classFilter = if (classFilter == key) null else key
                        selected = emptySet()
                    },
                    leadingIcon = if (key == "guard") {
                        { Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text("$label $count") }
                )
            }
        }

        if (hasCloseCalls && (classFilter == null || classFilter == "close")) {
            WhatIfSettleCard(
                reviewItems = reviewItems,
                settings = settings,
                validBucketKeys = validBucketKeys,
                bucketNames = bucketNames,
                onApply = { margin -> onSettleCloseCalls(margin, reviewItems) }
            )
        }

        if (gridMode) {
            ReviewBatchGrid(
                shown = shown,
                selected = selected,
                onSelectedChange = { selected = it },
                targets = targetBuckets,
                onMove = onMove,
                onTrash = onTrash,
                onOpenViewer = onOpenViewer,
                modifier = Modifier.weight(1f)
            )
        } else {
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
        }
    }
}

@Composable
private fun ModeToggleGroup(
    gridMode: Boolean,
    onSelectGrid: () -> Unit,
    onSelectDeck: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        val leftShape = RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp, topEnd = 8.dp, bottomEnd = 8.dp)
        val rightShape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 22.dp, bottomEnd = 22.dp)
        Surface(
            color = if (gridMode) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = if (gridMode) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            shape = leftShape,
            modifier = Modifier
                .size(width = 46.dp, height = 42.dp)
                .clip(leftShape)
                .clickable(onClick = onSelectGrid)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.GridView, contentDescription = "Grid view", modifier = Modifier.size(20.dp))
            }
        }
        Surface(
            color = if (!gridMode) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = if (!gridMode) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            shape = rightShape,
            modifier = Modifier
                .size(width = 46.dp, height = 42.dp)
                .clip(rightShape)
                .clickable(onClick = onSelectDeck)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Style, contentDescription = "Deck view", modifier = Modifier.size(20.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReviewFlickDeck(
    queue: List<IndexedImage>,
    targetBuckets: List<TargetBucket>,
    bucketNames: Map<String, String>,
    revealedPaths: Set<String>,
    onReveal: (String) -> Unit,
    onSkip: (String) -> Unit,
    onMove: (List<IndexedImage>, String) -> Unit,
    onTrash: (List<IndexedImage>) -> Unit,
    onOpenViewer: (IndexedImage, List<IndexedImage>) -> Unit,
    modifier: Modifier = Modifier
) {
    if (queue.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("No items in this filter", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    val topItem = queue[0]
    val secondItem = queue.getOrNull(1)
    val thirdItem = queue.getOrNull(2)

    val deckBuckets = remember(topItem, targetBuckets) { withSuggestedCollections(targetBuckets, topItem) }
    val acceptBucket = remember(topItem, deckBuckets) {
        deckBuckets.firstOrNull { it.key == topItem.proposedBucket }
            ?: deckBuckets.firstOrNull { it.key == topItem.predClass }
    }
    val secondBucket = remember(topItem, deckBuckets) {
        topItem.secondGuess?.let { key -> deckBuckets.firstOrNull { it.key == key } }
    }
    val isBlurred = topItem.hideThumbnail && topItem.path !in revealedPaths

    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    val cardAlpha = remember { Animatable(1f) }
    var flightJob by remember { mutableStateOf<Job?>(null) }
    var deckSize by remember { mutableStateOf(IntSize.Zero) }
    var pickerItem by remember { mutableStateOf<IndexedImage?>(null) }

    LaunchedEffect(topItem.path) {
        flightJob?.cancel()
        flightJob = null
        offsetX.snapTo(0f)
        offsetY.snapTo(0f)
        cardAlpha.snapTo(1f)
    }

    val latestTop by rememberUpdatedState(topItem)
    val latestQueue by rememberUpdatedState(queue)
    val latestBlurred by rememberUpdatedState(isBlurred)
    val latestAccept by rememberUpdatedState(acceptBucket)
    val latestSecond by rememberUpdatedState(secondBucket)
    val latestDeckSize by rememberUpdatedState(deckSize)

    val hDistPx = with(density) { 105.dp.toPx() }
    val uDistPx = with(density) { 120.dp.toPx() }
    val hVelPx = with(density) { 850.dp.toPx() }
    val uVelPx = with(density) { 950.dp.toPx() }
    val rotScale = with(density) { 0.10f / this.density }
    val stampFullPx = with(density) { 90.dp.toPx() }
    val padHighlightPx = with(density) { 56.dp.toPx() }

    val dragProgress = (hypot(offsetX.value, offsetY.value) / hDistPx).coerceIn(0f, 1f)
    val highlightedBucketKey: String? = when {
        isBlurred -> null
        offsetX.value > padHighlightPx && abs(offsetX.value) > abs(offsetY.value) * 0.7f -> acceptBucket?.key
        offsetX.value < -padHighlightPx && abs(offsetX.value) > abs(offsetY.value) * 0.7f -> secondBucket?.key
        else -> null
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .onSizeChanged { deckSize = it }
                .pointerInput(topItem.path) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        flightJob?.cancel()
                        flightJob = null
                        val resetHidden = cardAlpha.value <= 0.05f
                        var curX = if (resetHidden) 0f else offsetX.value
                        var curY = if (resetHidden) 0f else offsetY.value
                        scope.launch {
                            offsetX.stop()
                            offsetY.stop()
                            if (resetHidden) {
                                offsetX.snapTo(0f)
                                offsetY.snapTo(0f)
                            }
                            cardAlpha.snapTo(1f)
                        }
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)
                        var totalDrag = 0f
                        val wasDisplacedOnCatch = hypot(curX, curY) > viewConfig.touchSlop
                        var lastPos = down.position

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull() ?: break
                            if (!change.pressed) {
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                break
                            }
                            val delta = change.position - lastPos
                            lastPos = change.position
                            if (delta != Offset.Zero) {
                                totalDrag += delta.getDistance()
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                curX += delta.x
                                curY += delta.y
                                val snapX = curX
                                val snapY = curY
                                scope.launch {
                                    offsetX.snapTo(snapX)
                                    offsetY.snapTo(snapY)
                                }
                            }
                        }

                        val currentItem = latestTop
                        if (totalDrag < viewConfig.touchSlop && !wasDisplacedOnCatch) {
                            if (latestBlurred) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onReveal(currentItem.path)
                            } else {
                                onOpenViewer(currentItem, latestQueue)
                            }
                            return@awaitEachGesture
                        }

                        val vel = velocityTracker.calculateVelocity()
                        val action = decideDeckRelease(
                            offsetX = curX,
                            offsetY = curY,
                            velocityX = vel.x,
                            velocityY = vel.y,
                            horizontalDistThreshold = hDistPx,
                            upDistThreshold = uDistPx,
                            horizontalVelThreshold = hVelPx,
                            upVelThreshold = uVelPx,
                            allowHorizontalCommit = !latestBlurred
                        )

                        when (action) {
                            DeckReleaseAction.NONE -> {
                                if (latestBlurred && abs(curX) > hDistPx * 0.6f) {
                                    haptics.performHapticFeedback(HapticFeedbackType.Reject)
                                }
                                flightJob = scope.launch {
                                    launch { offsetX.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)) }
                                    launch { offsetY.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)) }
                                }
                            }
                            DeckReleaseAction.ACCEPT -> {
                                val target = latestAccept
                                if (target == null) {
                                    flightJob = scope.launch {
                                        launch { offsetX.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium)) }
                                        launch { offsetY.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium)) }
                                    }
                                    pickerItem = currentItem
                                } else {
                                    flightJob = scope.launch {
                                        val exitX = latestDeckSize.width.toFloat().coerceAtLeast(800f) * 1.45f
                                        val jx = launch { offsetX.animateTo(exitX, tween(260)) }
                                        val ja = launch { cardAlpha.animateTo(0f, tween(230)) }
                                        jx.join()
                                        ja.join()
                                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                        onMove(listOf(currentItem), target.key)
                                        delay(600L)
                                        if (latestTop.path == currentItem.path) {
                                            launch { offsetX.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)) }
                                            launch { offsetY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)) }
                                            launch { cardAlpha.animateTo(1f, tween(180)) }
                                        }
                                    }
                                }
                            }
                            DeckReleaseAction.SECOND_GUESS -> {
                                val target = latestSecond
                                if (target == null) {
                                    flightJob = scope.launch {
                                        launch { offsetX.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium)) }
                                        launch { offsetY.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium)) }
                                    }
                                    pickerItem = currentItem
                                } else {
                                    flightJob = scope.launch {
                                        val exitX = -latestDeckSize.width.toFloat().coerceAtLeast(800f) * 1.45f
                                        val jx = launch { offsetX.animateTo(exitX, tween(260)) }
                                        val ja = launch { cardAlpha.animateTo(0f, tween(230)) }
                                        jx.join()
                                        ja.join()
                                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                        onMove(listOf(currentItem), target.key)
                                        delay(600L)
                                        if (latestTop.path == currentItem.path) {
                                            launch { offsetX.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)) }
                                            launch { offsetY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)) }
                                            launch { cardAlpha.animateTo(1f, tween(180)) }
                                        }
                                    }
                                }
                            }
                            DeckReleaseAction.SKIP -> {
                                flightJob = scope.launch {
                                    val exitY = -latestDeckSize.height.toFloat().coerceAtLeast(900f) * 1.25f
                                    val jy = launch { offsetY.animateTo(exitY, tween(230)) }
                                    val ja = launch { cardAlpha.animateTo(0f, tween(210)) }
                                    jy.join()
                                    ja.join()
                                    onSkip(currentItem.path)
                                    if (latestQueue.size <= 1) {
                                        offsetX.snapTo(0f)
                                        offsetY.snapTo(0f)
                                        cardAlpha.snapTo(1f)
                                    } else {
                                        delay(250L)
                                        if (latestTop.path == currentItem.path) {
                                            offsetX.snapTo(0f)
                                            offsetY.snapTo(0f)
                                            cardAlpha.snapTo(1f)
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (thirdItem != null) {
                PeekDeckCard(
                    item = thirdItem,
                    blurred = thirdItem.hideThumbnail && thirdItem.path !in revealedPaths,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 8.dp)
                        .graphicsLayer {
                            translationX = -6.dp.toPx() * (1f - dragProgress * 0.3f)
                            translationY = 20.dp.toPx() * (1f - dragProgress * 0.3f)
                            val s = 0.90f + 0.05f * dragProgress
                            scaleX = s
                            scaleY = s
                            rotationZ = 3f * (1f - dragProgress * 0.3f)
                            alpha = 0.50f + 0.30f * dragProgress
                        }
                )
            }

            if (secondItem != null) {
                PeekDeckCard(
                    item = secondItem,
                    blurred = secondItem.hideThumbnail && secondItem.path !in revealedPaths,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 8.dp)
                        .graphicsLayer {
                            translationX = -4.dp.toPx() * (1f - dragProgress)
                            translationY = 12.dp.toPx() * (1f - dragProgress)
                            val s = 0.95f + 0.05f * dragProgress
                            scaleX = s
                            scaleY = s
                            rotationZ = -3f * (1f - dragProgress)
                            alpha = 0.88f + 0.12f * dragProgress
                        }
                )
            }

            TopDeckCard(
                item = topItem,
                blurred = isBlurred,
                acceptBucket = acceptBucket,
                secondBucket = secondBucket,
                bucketNames = bucketNames,
                offsetX = offsetX.value,
                offsetY = offsetY.value,
                stampFullPx = stampFullPx,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 8.dp)
                    .graphicsLayer {
                        translationX = offsetX.value
                        translationY = offsetY.value
                        rotationZ = (offsetX.value * rotScale).coerceIn(-15f, 15f)
                        alpha = cardAlpha.value
                    }
            )
        }

        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)) {
                    append("Flick right")
                }
                append(" accept · ")
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)) {
                    append("left")
                }
                append(" 2nd guess · ")
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)) {
                    append("up")
                }
                append(" skip")
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            contentPadding = PaddingValues(horizontal = 4.dp)
        ) {
            items(deckBuckets, key = { it.key }) { bucket ->
                BucketPad(
                    label = bucket.displayName,
                    icon = bucketIcon(bucket.key),
                    color = bucketColor(bucket.key),
                    shape = bucketShape(bucket.key),
                    highlighted = highlightedBucketKey == bucket.key,
                    dimmed = highlightedBucketKey != null && highlightedBucketKey != bucket.key,
                    onClick = {
                        flightJob?.cancel()
                        flightJob = null
                        scope.launch {
                            offsetX.snapTo(0f)
                            offsetY.snapTo(0f)
                            cardAlpha.snapTo(1f)
                        }
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onMove(listOf(topItem), bucket.key)
                    }
                )
            }
            item(key = "__trash__") {
                BucketPad(
                    label = "Trash",
                    icon = Icons.Rounded.DeleteOutline,
                    color = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                    shape = bucketShape("trash"),
                    highlighted = false,
                    dimmed = highlightedBucketKey != null,
                    onClick = {
                        flightJob?.cancel()
                        flightJob = null
                        scope.launch {
                            offsetX.snapTo(0f)
                            offsetY.snapTo(0f)
                            cardAlpha.snapTo(1f)
                        }
                        haptics.performHapticFeedback(HapticFeedbackType.Reject)
                        onTrash(listOf(topItem))
                    }
                )
            }
        }
    }

    pickerItem?.let { item ->
        AlertDialog(
            onDismissRequest = { pickerItem = null },
            title = { Text("Choose collection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    deckBuckets.forEach { bucket ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    flightJob?.cancel()
                                    flightJob = null
                                    scope.launch {
                                        offsetX.snapTo(0f)
                                        offsetY.snapTo(0f)
                                        cardAlpha.snapTo(1f)
                                    }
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
                                        .background(bucketColor(bucket.key), bucketShape(bucket.key))
                                ) {
                                    Icon(bucketIcon(bucket.key), contentDescription = null, tint = LocalKuraColors.current.onBucket, modifier = Modifier.size(18.dp))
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
                                flightJob?.cancel()
                                flightJob = null
                                scope.launch {
                                    offsetX.snapTo(0f)
                                    offsetY.snapTo(0f)
                                    cardAlpha.snapTo(1f)
                                }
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
                                    .background(MaterialTheme.colorScheme.error, bucketShape("trash"))
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onError, modifier = Modifier.size(18.dp))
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

private fun withSuggestedCollections(targetBuckets: List<TargetBucket>, item: IndexedImage): List<TargetBucket> {
    val existing = targetBuckets.mapTo(HashSet()) { it.key }
    val top = extractTopTwo(item)
    val suggested = listOfNotNull(top.firstKey, top.secondKey, item.predClass)
        .distinct()
        .filter { it !in existing }
        .mapNotNull { key -> newCollectionName(key)?.let { TargetBucket(key = key, displayName = it, targetPath = "", isSystem = false) } }
    return if (suggested.isEmpty()) targetBuckets else targetBuckets + suggested
}

@Composable
private fun PeekDeckCard(
    item: IndexedImage,
    blurred: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
    ) {
        AsyncImage(
            model = File(item.path),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .then(if (blurred) Modifier.blur(36.dp) else Modifier)
        )
    }
}

@Composable
private fun TopDeckCard(
    item: IndexedImage,
    blurred: Boolean,
    acceptBucket: TargetBucket?,
    secondBucket: TargetBucket?,
    bucketNames: Map<String, String>,
    offsetX: Float,
    offsetY: Float,
    stampFullPx: Float,
    modifier: Modifier = Modifier
) {
    val file = remember(item.path) { File(item.path) }
    val secondClass = item.secondGuess
    val secondProb = item.secondGuessConfidence
    val topLabel = bucketNames[item.predClass] ?: item.predClass.replaceFirstChar { it.uppercase() }
    val secondLabel = secondClass?.let { bucketNames[it] ?: it.replaceFirstChar { c -> c.uppercase() } }
    val topColor = bucketColor(item.predClass)
    val secondColor = secondClass?.let { bucketColor(it) } ?: MaterialTheme.colorScheme.surfaceContainerHighest

    val isUpDominant = offsetY < -20f && abs(offsetY) > abs(offsetX) * 1.15f
    val stampAlpha = if (isUpDominant) {
        (-offsetY / stampFullPx).coerceIn(0f, 1f)
    } else {
        (abs(offsetX) / stampFullPx).coerceIn(0f, 1f)
    }

    val (stampText, stampColor, stampAlign, stampAngle) = when {
        isUpDominant -> Quad("SKIP", MaterialTheme.colorScheme.tertiary, Alignment.TopCenter, 0f)
        blurred && abs(offsetX) > 10f -> Quad(
            "TAP TO REVEAL",
            EcchiLavender,
            if (offsetX >= 0f) Alignment.TopStart else Alignment.TopEnd,
            if (offsetX >= 0f) -10f else 10f
        )
        offsetX >= 0f -> Quad(
            (acceptBucket?.displayName ?: "CHOOSE").uppercase(),
            acceptBucket?.let { bucketColor(it.key) } ?: MaterialTheme.colorScheme.tertiary,
            Alignment.TopStart,
            -12f
        )
        else -> Quad(
            (secondBucket?.displayName ?: "CHOOSE").uppercase(),
            secondBucket?.let { bucketColor(it.key) } ?: MaterialTheme.colorScheme.tertiary,
            Alignment.TopEnd,
            12f
        )
    }

    val dimsPart = if (item.width > 0 && item.height > 0) " · ${item.width}×${item.height}" else ""
    val metaLine = "${file.name} · ${item.sourceFolder}$dimsPart"

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
    ) {
        AsyncImage(
            model = file,
            contentDescription = file.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .then(if (blurred) Modifier.blur(40.dp) else Modifier)
        )

        Surface(
            color = NavyDeep.copy(alpha = 0.78f),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(14.dp)
        ) {
            Text(
                text = buildReasonBadge(item),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
            )
        }

        if (blurred) {
            Surface(
                color = NavyDeep.copy(alpha = 0.78f),
                contentColor = EcchiLavender,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .border(1.dp, EcchiLavender.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Sensitive · tap to reveal", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (stampAlpha > 0.04f) {
            Box(
                modifier = Modifier
                    .align(stampAlign)
                    .padding(top = 64.dp, start = 16.dp, end = 16.dp)
                    .graphicsLayer {
                        alpha = stampAlpha
                        rotationZ = stampAngle
                    }
                    .clip(RoundedCornerShape(14.dp))
                    .background(NavyDeep.copy(alpha = 0.45f))
                    .border(3.dp, stampColor, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    text = stampText,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = stampColor,
                    maxLines = 1
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.4f to NavyDeep.copy(alpha = 0.75f),
                        1f to NavyDeep.copy(alpha = 0.94f)
                    )
                )
                .padding(start = 14.dp, end = 14.dp, top = 36.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val p1 = item.confidence.coerceIn(0f, 1f)
                val p2 = (secondProb ?: 0f).coerceIn(0f, 1f)
                val w1 = if (secondLabel != null && p2 > 0f) {
                    (p1 / (p1 + p2)).coerceIn(0.42f, 0.65f)
                } else 1f
                PredictionChip(
                    label = topLabel,
                    percent = (p1 * 100f).roundToInt(),
                    color = topColor,
                    modifier = Modifier.weight(w1)
                )
                if (secondLabel != null && secondProb != null) {
                    PredictionChip(
                        label = secondLabel,
                        percent = (p2 * 100f).roundToInt(),
                        color = secondColor,
                        modifier = Modifier.weight(1f - w1)
                    )
                }
            }
            Text(
                text = metaLine,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFA8B3D0),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun buildReasonBadge(item: IndexedImage) = buildAnnotatedString {
    when {
        item.gateReason.startsWith("low_margin") -> {
            withStyle(SpanStyle(color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)) {
                append("CLOSE CALL")
            }
            withStyle(SpanStyle(color = Color(0xFFE6EAF7))) {
                append(" · margin ${String.format(Locale.US, "%.2f", item.margin)}")
            }
        }
        item.gateReason.startsWith("ecchi_guard") -> {
            withStyle(SpanStyle(color = EcchiLavender, fontWeight = FontWeight.Bold)) {
                append("SENSITIVE")
            }
            withStyle(SpanStyle(color = Color(0xFFE6EAF7))) {
                append(" · ${(item.ecchiProb * 100f).roundToInt()}%")
            }
        }
        item.gateReason.startsWith("review_class:") -> {
            withStyle(SpanStyle(color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)) {
                append(item.predClass.uppercase())
            }
            withStyle(SpanStyle(color = Color(0xFFE6EAF7))) {
                append(" · ${(item.confidence * 100f).roundToInt()}%")
            }
        }
        else -> {
            withStyle(SpanStyle(color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)) {
                append("REVIEW")
            }
            withStyle(SpanStyle(color = Color(0xFFE6EAF7))) {
                append(" · ${prettyReason(item.gateReason)}")
            }
        }
    }
}

@Composable
private fun PredictionChip(
    label: String,
    percent: Int,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = color,
        contentColor = LocalKuraColors.current.onBucket,
        shape = RoundedCornerShape(17.dp),
        modifier = modifier.height(34.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "$percent%",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BucketPad(
    label: String,
    icon: ImageVector,
    color: Color,
    shape: Shape,
    highlighted: Boolean,
    dimmed: Boolean,
    onClick: () -> Unit,
    contentColor: Color = LocalKuraColors.current.onBucket
) {
    val scale by animateFloatAsState(
        targetValue = if (highlighted) 1.12f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "padScale"
    )
    val padAlpha by animateFloatAsState(
        targetValue = if (dimmed) 0.45f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "padAlpha"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .width(74.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(52.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = padAlpha
                }
                .background(color, shape)
        ) {
            Icon(icon, contentDescription = label, tint = contentColor, modifier = Modifier.size(22.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (highlighted) FontWeight.Bold else FontWeight.SemiBold,
            color = if (highlighted) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun bucketColor(key: String): Color = kuraBucketColor(key)

private fun bucketIcon(key: String): ImageVector = when (key) {
    "wallpapers" -> Icons.Rounded.Landscape
    "artworks" -> Icons.Rounded.Brush
    "ecchi" -> Icons.Rounded.Lock
    "trash" -> Icons.Rounded.DeleteOutline
    else -> Icons.Rounded.Folder
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun bucketShape(key: String): Shape = when (key) {
    "wallpapers" -> MaterialShapes.Cookie9Sided.toShape()
    "artworks" -> MaterialShapes.Clover4Leaf.toShape()
    "ecchi" -> RoundedCornerShape(16.dp)
    "trash" -> MaterialShapes.Flower.toShape()
    else -> MaterialShapes.Sunny.toShape()
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReviewBatchGrid(
    shown: List<IndexedImage>,
    selected: Set<String>,
    onSelectedChange: (Set<String>) -> Unit,
    targets: List<TargetBucket>,
    onMove: (List<IndexedImage>, String) -> Unit,
    onTrash: (List<IndexedImage>) -> Unit,
    onOpenViewer: (IndexedImage, List<IndexedImage>) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val chosen = remember(shown, selected) { shown.filter { it.path in selected } }
    val selecting = chosen.isNotEmpty()

    PredictiveBackHandler(enabled = selecting) { progress ->
        try {
            progress.collect { }
            onSelectedChange(emptySet())
        } catch (_: CancellationException) {
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (selecting) "${chosen.size} selected" else "Long-press to select",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selecting) FontWeight.Bold else null,
                color = if (selecting) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row {
                if (selecting) {
                    TextButton(onClick = { onSelectedChange(emptySet()) }) { Text("Clear") }
                }
                if (chosen.size < shown.size) {
                    TextButton(onClick = { onSelectedChange(shown.map { it.path }.toSet()) }) { Text("Select all ${shown.size}") }
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            items(shown, key = { it.path }) { item ->
                val isSelected = item.path in selected
                val tileScale by animateFloatAsState(
                    targetValue = if (isSelected) 0.92f else 1f,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "reviewTileScale"
                )
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .graphicsLayer {
                            scaleX = tileScale
                            scaleY = tileScale
                        }
                        .clip(RoundedCornerShape(16.dp))
                        .then(
                            if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.tertiary, RoundedCornerShape(16.dp))
                            else Modifier
                        )
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .combinedClickable(
                            onClick = {
                                if (selecting) {
                                    onSelectedChange(if (isSelected) selected - item.path else selected + item.path)
                                } else {
                                    onOpenViewer(item, shown)
                                }
                            },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSelectedChange(if (isSelected) selected - item.path else selected + item.path)
                            }
                        )
                ) {
                    AsyncImage(
                        model = File(item.path),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().then(if (item.hideThumbnail) Modifier.blur(28.dp) else Modifier)
                    )
                    Surface(
                        color = NavyDeep.copy(alpha = 0.78f),
                        contentColor = Color.White,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.align(Alignment.BottomStart).padding(5.dp)
                    ) {
                        val secP = item.secondGuessConfidence
                        val label = if (secP != null) {
                            "${(item.confidence * 100).roundToInt()} · ${(secP * 100).roundToInt()}"
                        } else {
                            "${item.predClass} ${(item.confidence * 100).roundToInt()}%"
                        }
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    if (isSelected) {
                        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f))) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .background(NavyDeep.copy(alpha = 0.7f), CircleShape)
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = selecting,
            enter = slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { it } + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(24.dp),
                tonalElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Send ${chosen.size} to",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(targets, key = { it.key }) { b ->
                            FilledTonalButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    onMove(chosen, b.key)
                                    onSelectedChange(emptySet())
                                },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.height(48.dp)
                            ) { Text(b.displayName, fontWeight = FontWeight.Bold) }
                        }
                        item {
                            Button(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.Reject)
                                    onTrash(chosen)
                                    onSelectedChange(emptySet())
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Trash", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WhatIfSettleCard(
    reviewItems: List<IndexedImage>,
    settings: AppSettings,
    validBucketKeys: Set<String>,
    bucketNames: Map<String, String>,
    onApply: (Float) -> Unit,
    initiallyExpanded: Boolean = false
) {
    val haptics = LocalHapticFeedback.current
    val savedGate = settings.marginThreshold.coerceIn(0.02f, 0.40f)
    val maxSlider = maxOf(0.10f, savedGate)
    var expanded by remember(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    var sliderMargin by remember(savedGate) {
        mutableFloatStateOf((savedGate - 0.04f).coerceIn(0.02f, maxSlider))
    }
    var lastStep by remember(savedGate) { mutableIntStateOf((sliderMargin * 100f).roundToInt()) }

    val preview = remember(reviewItems, sliderMargin, settings.confThreshold, validBucketKeys) {
        computeSettlePreview(
            reviewItems = reviewItems,
            sliderMargin = sliderMargin,
            confThreshold = settings.confThreshold,
            validBucketKeys = validBucketKeys
        )
    }
    val splitText = remember(preview.splitByBucket, bucketNames) {
        formatSettleSplit(preview.splitByBucket, bucketNames)
    }
    val chevronRot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "whatIfChevron"
    )
    val savedStr = String.format(Locale.US, "%.2f", savedGate)
    val curStr = String.format(Locale.US, "%.2f", sliderMargin)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape)
                ) {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = buildAnnotatedString {
                            append("Let Kura settle ")
                            withStyle(SpanStyle(color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)) {
                                append("${preview.settleable.size}")
                            }
                            append(" of these")
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (preview.settleable.isNotEmpty()) {
                            "Margin gate $savedStr → $curStr · you keep the other ${preview.stayingCount}"
                        } else {
                            "Margin gate $savedStr → $curStr · all ${preview.totalCloseCalls} stay for you"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer { rotationZ = chevronRot }
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val steps = (((maxSlider - 0.02f) * 100f).roundToInt() - 1).coerceAtLeast(0)
                    Slider(
                        value = sliderMargin,
                        onValueChange = { raw ->
                            val snapped = (raw * 100f).roundToInt() / 100f
                            val step = (snapped * 100f).roundToInt()
                            if (step != lastStep) {
                                lastStep = step
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                            sliderMargin = snapped.coerceIn(0.02f, maxSlider)
                        },
                        valueRange = 0.02f..maxSlider,
                        steps = steps,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.tertiary,
                            activeTrackColor = MaterialTheme.colorScheme.tertiary,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    )
                    Text(
                        text = buildAnnotatedString {
                            if (preview.settleable.isNotEmpty()) {
                                append("At $curStr, ")
                                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)) {
                                    append("${preview.settleable.size} of ${preview.totalCloseCalls}")
                                }
                                append(" close calls sort themselves ")
                                withStyle(SpanStyle(color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)) {
                                    append("($splitText)")
                                }
                                append(". ${preview.stayingCount} stay for you.")
                            } else {
                                append("At $curStr, nothing changes: ")
                                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)) {
                                    append("${preview.totalCloseCalls}")
                                }
                                append(" close calls stay for you.")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                onApply(sliderMargin)
                                expanded = false
                            },
                            shape = RoundedCornerShape(24.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary
                            ),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                settleActionLabel(preview.settleable.size, settings.dryRunMode),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = {
                                sliderMargin = savedGate.coerceIn(0.02f, maxSlider)
                                lastStep = (sliderMargin * 100f).roundToInt()
                            },
                            modifier = Modifier.height(44.dp)
                        ) {
                            Text("Reset", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

internal fun settleActionLabel(settleCount: Int, dryRunMode: Boolean): String = when {
    settleCount <= 0 -> "Save gate"
    dryRunMode -> "Stage $settleCount & save gate"
    else -> "Move $settleCount & save gate"
}

internal fun reasonKey(reason: String): String = when {
    reason.startsWith("low_margin") -> "close"
    reason.startsWith("review_class:memes") -> "meme"
    reason.startsWith("ecchi_guard") -> "guard"
    else -> "other"
}

internal fun reasonLabel(key: String): String = when (key) {
    "close" -> "Close calls"
    "meme" -> "Memes"
    "guard" -> "Sensitive"
    else -> "Others"
}
