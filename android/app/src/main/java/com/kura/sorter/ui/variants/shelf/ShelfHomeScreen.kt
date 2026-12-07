@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.kura.sorter.ui.variants.shelf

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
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
import com.kura.sorter.ui.theme.LocalKuraColors
import com.kura.sorter.ui.theme.kuraBucketColor
import com.kura.sorter.ui.variants.extractTopTwo
import com.kura.sorter.ui.variants.formatTopTwoShort
import com.kura.sorter.ui.variants.pickShelfHeroItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ShelfHomeScreen(
    buckets: List<TargetBucket>,
    watchedFolders: List<WatchedFolder>,
    images: List<IndexedImage>,
    reviewItems: List<IndexedImage>,
    settings: AppSettings,
    ecchiUnlocked: Boolean,
    onOpenBucket: (TargetBucket) -> Unit,
    onOpenTrash: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenActivity: () -> Unit,
    onStartScan: () -> Unit,
    onAddCustomBucket: (String, Boolean, Boolean) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier
) {
    var showNewBucketDialog by remember { mutableStateOf(false) }
    val activeImages = remember(images) { images.filter { it.status != ImageStatus.TRASHED } }
    val trashCount = images.size - activeImages.size
    val imagesByBucket = remember(activeImages) { activeImages.groupBy { it.bucketKey } }
    val bucketNames = remember(buckets) { buckets.associate { it.key to it.displayName } }
    val countsBySource = remember(activeImages) { countBySource(activeImages) }

    val heroItem = remember(reviewItems) { pickShelfHeroItem(reviewItems) }
    val nextThreePreviews = remember(reviewItems, heroItem) {
        val visible = reviewItems.filterNot { it.hideThumbnail }
        if (heroItem != null && !heroItem.hideThumbnail) {
            (listOf(heroItem) + visible.filterNot { it.path == heroItem.path }).take(3).map { it.path }
        } else {
            visible.take(3).map { it.path }
        }
    }
    val heroScoreTag = remember(heroItem, bucketNames) {
        heroItem?.let { formatTopTwoShort(extractTopTwo(it), bucketNames) }
    }

    val coreKeys = listOf("wallpapers", "artworks", "ecchi", "needs_review")
    val coreBuckets = remember(buckets) {
        coreKeys.mapNotNull { k -> buckets.firstOrNull { it.key == k } }
    }
    val customBuckets = remember(buckets) {
        buckets.filter { it.key !in coreKeys }
    }
    val allShelfBuckets = remember(coreBuckets, customBuckets) { coreBuckets + customBuckets }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = navBottom + 148.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "needsYouHero") {
            ShelfNeedsYouHero(
                count = reviewItems.size,
                minutes = (reviewItems.size * 3L / 100).coerceAtLeast(1L),
                previews = nextThreePreviews,
                scoreTag = heroScoreTag,
                onStartSifting = if (reviewItems.isNotEmpty()) onOpenReview else onStartScan
            )
        }

        item(key = "shelfHeader") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Shelf",
                    style = MaterialTheme.typography.headlineSmall,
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

        item(key = "shelfGrid") {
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
                                    if (isReview) onOpenReview() else onOpenBucket(bucket)
                                },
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
private fun ShelfNeedsYouHero(
    count: Int,
    minutes: Long,
    previews: List<String>,
    scoreTag: String?,
    onStartSifting: () -> Unit
) {
    val palette = LocalKuraColors.current
    val heroBg = MaterialTheme.colorScheme.primary
    val heroInk = MaterialTheme.colorScheme.onPrimary
    val ctaBg = if (palette.isDark) MaterialTheme.colorScheme.background else Color(0xFF16122E)
    val ctaFg = if (palette.isDark) MaterialTheme.colorScheme.primary else Color(0xFFC6F26B)
    val cardBorder = ctaBg

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 228.dp)
            .clip(RoundedCornerShape(36.dp))
            .background(heroBg)
            .clickable(onClick = onStartSifting)
            .padding(start = 22.dp, end = 14.dp, top = 18.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (count > 0) "NEEDS YOU" else "ALL CLEAR",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp,
                    color = heroInk.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$count",
                    style = if (count >= 1000) MaterialTheme.typography.displayMedium else MaterialTheme.typography.displayLarge,
                    color = heroInk,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (count > 0) "to sift · about $minutes min" else "nothing waiting right now",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = heroInk.copy(alpha = 0.9f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                color = ctaBg,
                contentColor = ctaFg,
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier
                    .height(50.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .clickable(onClick = onStartSifting)
            ) {
                Row(
                    modifier = Modifier.padding(start = 18.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (count > 0) "Start sifting" else "Scan inboxes",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (previews.isNotEmpty() || scoreTag != null) {
            Box(
                modifier = Modifier.size(width = 148.dp, height = 196.dp)
            ) {
                val rotations = listOf(-11f, -1f, 10f)
                val xOffsets = listOf(0.dp, 22.dp, 44.dp)
                val yOffsets = listOf(22.dp, 6.dp, 20.dp)
                previews.take(3).forEachIndexed { idx, path ->
                    AsyncImage(
                        model = File(path),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .offset(x = xOffsets[idx], y = yOffsets[idx])
                            .zIndex(if (idx == 1) 2f else idx.toFloat())
                            .size(width = 96.dp, height = 140.dp)
                            .graphicsLayer { rotationZ = rotations[idx] }
                            .clip(RoundedCornerShape(22.dp))
                            .border(3.dp, cardBorder, RoundedCornerShape(22.dp))
                    )
                }
                if (scoreTag != null) {
                    Surface(
                        color = ctaBg,
                        contentColor = Color(0xFFF2EFFF),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 2.dp, bottom = 6.dp)
                            .zIndex(4f)
                    ) {
                        Text(
                            text = scoreTag,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ShelfPileCard(
    bucket: TargetBucket,
    items: List<IndexedImage>,
    locked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    countStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.headlineMedium
) {
    val palette = LocalKuraColors.current
    val countColor = kuraBucketColor(bucket.key)
    val cardBg = MaterialTheme.colorScheme.surfaceContainerLow

    Surface(
        color = cardBg,
        shape = RoundedCornerShape(30.dp),
        modifier = modifier
            .height(176.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f), RoundedCornerShape(30.dp))
            .clip(RoundedCornerShape(30.dp))
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
                    .height(106.dp)
            ) {
                val slots = remember(items, locked) {
                    if (locked) {
                        val picked = items.take(3)
                        listOf(picked.getOrNull(1), picked.getOrNull(0), picked.getOrNull(2))
                    } else {
                        val picked = items.take(3)
                        listOf(
                            picked.getOrNull(1),
                            picked.getOrNull(0),
                            picked.getOrNull(2)
                        )
                    }
                }
                val angles = listOf(-10f, 0f, 10f)
                val xShifts = listOf((-34).dp, 0.dp, 34.dp)
                val yShifts = listOf(8.dp, 0.dp, 8.dp)

                slots.forEachIndexed { idx, img ->
                    val z = if (idx == 1) 2f else 1f
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .offset(x = xShifts[idx], y = yShifts[idx])
                            .zIndex(z)
                            .size(width = 72.dp, height = 96.dp)
                            .graphicsLayer { rotationZ = angles[idx] }
                            .clip(RoundedCornerShape(16.dp))
                            .border(3.dp, cardBg, RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        when {
                            img != null && (locked || img.hideThumbnail) -> {
                                com.kura.sorter.ui.common.BlurredThumb(img.path, Modifier.fillMaxSize())
                            }
                            locked -> {
                                FrostedPileCard(
                                    isShield = !locked && bucket.key == "needs_review",
                                    isCenter = idx == 1,
                                    isDark = palette.isDark,
                                    accent = palette.ecchi
                                )
                            }
                            img != null -> {
                                AsyncImage(
                                    model = File(img.path),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            else -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(countColor.copy(alpha = if (idx == 1) 0.16f else 0.08f))
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 15.dp, end = 15.dp, bottom = 11.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f).padding(bottom = 3.dp, end = 6.dp)
                ) {
                    Text(
                        text = bucket.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (locked) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = "Locked",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                Text(
                    text = "${items.size}",
                    style = countStyle,
                    color = countColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun FrostedPileCard(
    isShield: Boolean,
    isCenter: Boolean,
    isDark: Boolean,
    accent: Color
) {
    val base = if (isDark) Color(0xFF2B2347) else Color(0xFFE6DCF5)
    val glow1 = if (isDark) Color(0xFF7A4D78).copy(alpha = 0.7f) else accent.copy(alpha = 0.25f)
    val glow2 = if (isDark) Color(0xFF5A4A8A).copy(alpha = 0.7f) else accent.copy(alpha = 0.16f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(base)
            .background(Brush.radialGradient(listOf(glow1, Color.Transparent), center = Offset(140f, 50f), radius = 160f))
            .background(Brush.radialGradient(listOf(glow2, Color.Transparent), center = Offset(30f, 190f), radius = 160f))
    ) {
        if (isCenter || isShield) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color(0x8C0E0B1F) else Color(0xCCFFFFFF))
            ) {
                Icon(
                    if (isShield) Icons.Rounded.Shield else Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
internal fun ShelfInboxPills(
    watchedFolders: List<WatchedFolder>,
    countsBySource: Map<String, SourceCounts>,
    isScanning: Boolean,
    onOpen: () -> Unit
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(watchedFolders, key = { it.id }) { wf ->
            val counts = countsBySource[wf.displayName] ?: SourceCounts()
            val remaining by produceState(-1, wf.path, wf.includeSubfolders, isScanning, counts.moved) {
                value = withContext(Dispatchers.IO) {
                    val kuraRoot = runCatching { FileMover.kuraRoot().canonicalPath }.getOrDefault("")
                    FileMover.collectImages(File(wf.path), wf.includeSubfolders, kuraRoot).size
                }
            }
            val progress = if (remaining >= 0) sourceProgress(counts, remaining) else null
            val fraction = progress?.fraction ?: 0f
            val ringColor = MaterialTheme.colorScheme.primary
            val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(onClick = onOpen)
            ) {
                Row(
                    modifier = Modifier.padding(start = 8.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .drawWithContent {
                                drawContent()
                                drawCircle(trackColor, style = Stroke(4.5.dp.toPx()))
                                drawArc(
                                    color = if (wf.enabled) ringColor else trackColor,
                                    startAngle = -90f,
                                    sweepAngle = 360f * fraction,
                                    useCenter = false,
                                    style = Stroke(4.5.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                    )
                    Column {
                        Text(
                            text = wf.displayName,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                !wf.enabled -> "paused"
                                progress == null -> "counting"
                                else -> "${progress.done}/${progress.seen}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
