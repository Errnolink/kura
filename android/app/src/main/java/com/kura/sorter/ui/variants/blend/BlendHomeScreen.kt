@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.kura.sorter.ui.variants.blend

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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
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
import com.kura.sorter.ui.common.BlurredThumb
import com.kura.sorter.ui.library.NewBucketDialog
import com.kura.sorter.ui.library.countBySource
import com.kura.sorter.ui.theme.LocalKuraColors
import com.kura.sorter.ui.theme.kuraBucketColor
import com.kura.sorter.ui.variants.SourceQuestionGroup
import com.kura.sorter.ui.variants.extractTopTwo
import com.kura.sorter.ui.variants.formatQuestionGroupTitle
import com.kura.sorter.ui.variants.groupQuestionsBySource
import com.kura.sorter.ui.variants.shelf.ShelfInboxPills
import com.kura.sorter.ui.variants.shelf.ShelfPileCard
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

private data class BlendBatch(
    val id: String,
    val entries: List<MoveHistory>,
    val latestAt: Long
)

@Composable
fun BlendHomeScreen(
    buckets: List<TargetBucket>,
    watchedFolders: List<WatchedFolder>,
    images: List<IndexedImage>,
    reviewItems: List<IndexedImage>,
    stagedImages: List<IndexedImage>,
    moveHistory: List<MoveHistory>,
    settings: AppSettings,
    ecchiUnlocked: Boolean,
    onOpenBucket: (TargetBucket) -> Unit,
    onOpenTrash: () -> Unit,
    onOpenActivity: () -> Unit,
    onApproveAllStaged: () -> Unit,
    onOpenQuestions: (String?, String?) -> Unit,
    onUndoBatch: (String) -> Unit,
    onOpenViewer: (IndexedImage, List<IndexedImage>) -> Unit,
    onAddCustomBucket: (String, Boolean, Boolean) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier
) {
    var deferredSources by remember { mutableStateOf(setOf<String>()) }
    var showNewBucketDialog by remember { mutableStateOf(false) }

    val activeImages = remember(images) { images.filter { it.status != ImageStatus.TRASHED } }
    val trashCount = images.size - activeImages.size
    val imagesByBucket = remember(activeImages) { activeImages.groupBy { it.bucketKey } }
    val imageByPath = remember(images) { images.associateBy { it.path } }
    val bucketNames = remember(buckets) { buckets.associate { it.key to it.displayName } }
    val lockedKeys = remember(buckets) { buckets.filter { it.isLocked }.map { it.key }.toSet() }
    val countsBySource = remember(activeImages) { countBySource(activeImages) }

    val questionGroups = remember(reviewItems, deferredSources) {
        groupQuestionsBySource(reviewItems).filter { it.sourceFolder !in deferredSources }
    }
    val batches = remember(moveHistory) {
        moveHistory.filter { !it.undone }
            .groupBy { it.batchId }
            .map { (id, entries) -> BlendBatch(id, entries, entries.maxOf { it.movedAt }) }
            .sortedByDescending { it.latestAt }
            .take(8)
    }

    val coreKeys = listOf("wallpapers", "artworks", "ecchi", "needs_review")
    val allShelfBuckets = remember(buckets) {
        val core = coreKeys.mapNotNull { k -> buckets.firstOrNull { it.key == k } }
        val custom = buckets.filter { it.key !in coreKeys }
        core + custom
    }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = navBottom + 148.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (stagedImages.isNotEmpty()) {
            item(key = "stagedCard") {
                BlendStagedCard(
                    stagedImages = stagedImages,
                    bucketNames = bucketNames,
                    onApproveAll = onApproveAllStaged,
                    onReviewFirst = { onOpenQuestions(null, null) }
                )
            }
        }

        items(questionGroups, key = { "q-${it.sourceFolder}" }) { group ->
            BlendTimelineEntry(
                nodeColor = LocalKuraColors.current.review,
                nodeIcon = Icons.Rounded.HelpOutline
            ) {
                BlendQuestionFeedCard(
                    group = group,
                    bucketNames = bucketNames,
                    lockedKeys = lockedKeys,
                    onLater = { deferredSources = deferredSources + group.sourceFolder },
                    onAnswer = { onOpenQuestions(group.sourceFolder, if (group.closeCallsOnly) "close" else null) }
                )
            }
        }

        items(batches, key = { "b-${it.id}" }) { batch ->
            val isTrash = batch.entries.all { it.bucketKey == "trash" }
            BlendTimelineEntry(
                nodeColor = if (isTrash) LocalKuraColors.current.trash else LocalKuraColors.current.wallpapers,
                nodeIcon = if (isTrash) Icons.Rounded.Close else Icons.Rounded.Check
            ) {
                BlendBatchCard(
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
            item(key = "quietTimeline") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "Quiet timeline",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Tap Scan below to log batches and close calls here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item(key = "pilesHeader") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Collections",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
                if (trashCount > 0) {
                    TextButton(onClick = onOpenTrash) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Trash $trashCount")
                    }
                }
                TextButton(onClick = { showNewBucketDialog = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("New", fontWeight = FontWeight.Bold)
                }
            }
        }

        item(key = "pilesGrid") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                allShelfBuckets.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { bucket ->
                            val isReview = bucket.key == "needs_review"
                            val list = if (isReview) reviewItems else imagesByBucket[bucket.key].orEmpty()
                            val locked = bucket.isLocked && !ecchiUnlocked
                            ShelfPileCard(
                                bucket = bucket,
                                items = list,
                                locked = locked,
                                onClick = {
                                    if (isReview) onOpenQuestions(null, null) else onOpenBucket(bucket)
                                },
                                countStyle = MaterialTheme.typography.displaySmall,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        if (watchedFolders.isNotEmpty()) {
            item(key = "inboxesRow") {
                ShelfInboxPills(
                    watchedFolders = watchedFolders,
                    countsBySource = countsBySource,
                    isScanning = settings.isScanning,
                    onOpen = onOpenActivity
                )
            }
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
private fun BlendStagedCard(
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${stagedImages.size}",
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "staged for approval",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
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
                            "$n",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            bucketNames[key] ?: key,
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
private fun BlendTimelineEntry(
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
private fun BlendQuestionFeedCard(
    group: SourceQuestionGroup,
    bucketNames: Map<String, String>,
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
                    text = blendRelativeTime(group.latestAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                group.items.take(3).forEach { img ->
                    val topTwo = remember(img.topTags, img.predClass, img.confidence) { extractTopTwo(img) }
                    val scoreLabel = remember(topTwo) {
                        val p1 = (topTwo.firstProb * 100f).roundToInt()
                        if (topTwo.secondKey.isNullOrBlank() || topTwo.secondProb <= 0f) "$p1%" else "$p1 / ${(topTwo.secondProb * 100f).roundToInt()}"
                    }
                    Box(
                        modifier = Modifier
                            .size(82.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        if (img.isHiddenThumb(lockedKeys)) {
                            BlurredThumb(img.path, Modifier.fillMaxSize())
                        } else {
                            AsyncImage(
                                model = File(img.path),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(4.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.scrim.copy(alpha = 0.84f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = scoreLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFE7EDE5),
                                    maxLines = 1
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
private fun BlendBatchCard(
    batch: BlendBatch,
    bucketNames: Map<String, String>,
    lockedKeys: Set<String>,
    imageByPath: Map<String, IndexedImage>,
    onUndo: () -> Unit,
    onOpen: () -> Unit
) {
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
                    text = blendRelativeTime(batch.latestAt),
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
                                BlurredThumb(img.path, Modifier.fillMaxSize())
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
                            fontWeight = FontWeight.ExtraBold,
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

private fun blendRelativeTime(timestampMs: Long): String {
    val diff = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
    val mins = TimeUnit.MILLISECONDS.toMinutes(diff)
    return when {
        mins < 1L -> "just now"
        mins < 60L -> "${mins}m ago"
        mins < 24L * 60L -> "${mins / 60L}h ago"
        else -> "${mins / (24L * 60L)}d ago"
    }
}
