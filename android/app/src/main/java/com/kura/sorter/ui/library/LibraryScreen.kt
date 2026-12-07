@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.kura.sorter.ui.library

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
import com.kura.sorter.ui.scan.ScanTempPill
import com.kura.sorter.ui.theme.LocalKuraColors
import com.kura.sorter.ui.theme.NavyDeep
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibraryScreen(
    buckets: List<TargetBucket>,
    watchedFolders: List<WatchedFolder>,
    images: List<IndexedImage>,
    settings: AppSettings,
    ecchiUnlocked: Boolean,
    needsReview: Int,
    onOpenBucket: (TargetBucket) -> Unit,
    onOpenTrash: () -> Unit,
    onOpenScan: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenActivity: () -> Unit,
    onAddWatchedFolder: () -> Unit,
    onAddCustomBucket: (String, Boolean, Boolean) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier
) {
    var showNewBucketDialog by remember { mutableStateOf(false) }
    val activeImages = remember(images) { images.filter { it.status != ImageStatus.TRASHED } }
    val trashCount = images.size - activeImages.size
    val imagesByBucket = remember(activeImages) { activeImages.groupBy { it.bucketKey } }
    val needsYouPreviews = remember(imagesByBucket) {
        imagesByBucket["needs_review"].orEmpty()
            .asSequence()
            .filterNot { it.hideThumbnail }
            .take(3)
            .map { it.path }
            .toList()
    }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listState = rememberLazyListState()
    LaunchedEffect(settings.isScanning) {
        if (settings.isScanning && listState.firstVisibleItemIndex <= 1) listState.animateScrollToItem(0)
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 6.dp,
            bottom = navBottom + 148.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (settings.isScanning) {
            item(key = "scan") {
                ScanStrip(settings = settings, onOpen = onOpenScan)
            }
        }

        if (needsReview > 0) {
            item(key = "needsYou") {
                NeedsYouCard(
                    count = needsReview,
                    minutes = (needsReview * 3L / 100).coerceAtLeast(1L),
                    previews = needsYouPreviews,
                    onStart = onOpenReview
                )
            }
        }

        item(key = "collectionsHeader") {
            SectionHeader(title = "Collections", onAdd = { showNewBucketDialog = true }, onTrash = onOpenTrash, trashCount = trashCount)
        }

        item(key = "plates") {
            CollectionPlates(
                buckets = buckets,
                imagesByBucket = imagesByBucket,
                ecchiUnlocked = ecchiUnlocked,
                onOpen = onOpenBucket
            )
        }

        item(key = "watchingHeader") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Watching", style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = onOpenActivity) { Text("Manage") }
            }
        }

        item(key = "watching") {
            WatchingPills(
                watchedFolders = watchedFolders,
                images = activeImages,
                isScanning = settings.isScanning,
                onOpen = onOpenActivity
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
private fun ScanStrip(settings: AppSettings, onOpen: () -> Unit) {
    val fraction = if (settings.scanTotal > 0) (settings.scanDone.toFloat() / settings.scanTotal).coerceIn(0f, 1f) else 0f
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 9.dp, bottom = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (settings.scanThermalPaused) "Paused to cool" else "Scanning your inboxes",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        "${settings.scanDone} / ${settings.scanTotal} · ${settings.scanTimeLeft.ifEmpty { "starting" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ScanTempPill(settings = settings)
                if (settings.scanBatteryTempC.isNaN() && settings.scanMsPerImage > 0) {
                    Text(
                        "${settings.scanMsPerImage} ms",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Open scan details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(Modifier.height(6.dp))
            if (settings.scanTotal > 0) {
                LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().padding(end = 10.dp))
            } else {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth().padding(end = 10.dp))
            }
        }
    }
}

@Composable
private fun NeedsYouCard(count: Int, minutes: Long, previews: List<String>, onStart: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth(),
        color = Color.Transparent,
        contentColor = Color(0xFFE6EAF7)
    ) {
        Row(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF3A2B17), Color(0xFF2A2A3F)),
                        start = Offset.Zero,
                        end = Offset.Infinite
                    )
                )
                .border(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.3f), RoundedCornerShape(28.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (previews.isNotEmpty()) ThumbnailFan(previews)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "NEEDS YOU",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = androidx.compose.ui.unit.TextUnit(1.6f, androidx.compose.ui.unit.TextUnitType.Sp),
                    color = Color(0xFFFFB870)
                )
                Text(
                    "$count",
                    style = MaterialTheme.typography.displaySmall,
                    color = Color(0xFFE6EAF7)
                )
                Text(
                    "images · about $minutes min",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFA8B3D0)
                )
            }
            FilledTonalButton(
                onClick = onStart,
                shape = RoundedCornerShape(24.dp),
                colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary
                )
            ) {
                Text("Start", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ThumbnailFan(paths: List<String>) {
    Box(modifier = Modifier.size(width = 86.dp, height = 90.dp)) {
        paths.take(3).forEachIndexed { i, p ->
            AsyncImage(
                model = File(p),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .offset(x = (i * 15).dp, y = if (i == 1) 6.dp else 14.dp)
                    .size(width = 48.dp, height = 68.dp)
                    .graphicsLayer { rotationZ = listOf(-9f, -1f, 9f)[i] }
                    .clip(RoundedCornerShape(13.dp))
                    .border(2.dp, Color(0xFF2B2A3B), RoundedCornerShape(13.dp))
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, onAdd: () -> Unit, onTrash: () -> Unit, trashCount: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        AssistPill(onClick = onAdd, icon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp)) }) {
            Text("New", style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.width(6.dp))
        AssistPill(onClick = onTrash, icon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp)) }) {
            Text("Trash $trashCount", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun AssistPill(onClick: () -> Unit, icon: @Composable () -> Unit, text: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.height(36.dp).clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            icon()
            text()
        }
    }
}

@Composable
internal fun CollectionPlates(
    buckets: List<TargetBucket>,
    imagesByBucket: Map<String, List<IndexedImage>>,
    ecchiUnlocked: Boolean,
    onOpen: (TargetBucket) -> Unit
) {
    val visible = remember(buckets) { buckets.filter { it.key != "needs_review" } }
    val featured = visible.firstOrNull()
    val rest = visible.drop(1)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        featured?.let { b ->
            val bImgs = imagesByBucket[b.key].orEmpty()
            Plate(
                bucket = b,
                images = bImgs,
                locked = b.isLocked && !ecchiUnlocked,
                height = 164.dp,
                bigCount = true,
                onClick = { onOpen(b) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        rest.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { b ->
                    val bImgs = imagesByBucket[b.key].orEmpty()
                    Plate(
                        bucket = b,
                        images = bImgs,
                        locked = b.isLocked && !ecchiUnlocked,
                        height = 176.dp,
                        bigCount = false,
                        onClick = { onOpen(b) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Plate(
    bucket: TargetBucket,
    images: List<IndexedImage>,
    locked: Boolean,
    height: androidx.compose.ui.unit.Dp,
    bigCount: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cover = images.firstOrNull { !it.hideThumbnail }?.path
    val blurredCover = if (locked || cover == null) images.firstOrNull()?.path else null
    val tint = MaterialTheme.colorScheme.secondaryContainer
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onClick)
    ) {
        if (blurredCover != null) {
            com.kura.sorter.ui.common.BlurredThumb(blurredCover, Modifier.fillMaxSize(), radius = 24.dp)
        } else if (cover != null) {
            AsyncImage(
                model = File(cover),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        val scrimColor = LocalKuraColors.current.scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to scrimColor.copy(alpha = 0f),
                        0.3f to scrimColor.copy(alpha = 0.5f),
                        1f to scrimColor.copy(alpha = 0.92f)
                    )
                )
        )
        Column(modifier = Modifier.align(Alignment.BottomStart).padding(16.dp, 12.dp)) {
            Text(
                "${images.size}",
                style = if (bigCount) MaterialTheme.typography.displayMedium else MaterialTheme.typography.displaySmall,
                color = Color.White
            )
            Text(
                bucket.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White
            )
        }
        if (locked) {
            Surface(
                color = Color.Black.copy(alpha = 0.45f),
                contentColor = Color.White,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.align(Alignment.TopEnd).padding(14.dp)
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = "Locked", modifier = Modifier.padding(10.dp).size(20.dp))
            }
        } else if (bucket.key == "wallpapers" || bucket.key == "artworks") {
            Surface(
                color = tint,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                shape = androidx.compose.foundation.shape.CircleShape,
                modifier = Modifier.align(Alignment.TopEnd).padding(14.dp)
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.padding(8.dp).size(18.dp))
            }
        }
    }
}

internal data class SourceCounts(val moved: Int = 0, val staged: Int = 0)

internal data class SourceProgress(val done: Int, val seen: Int) {
    val fraction: Float
        get() = if (seen > 0) (done.toFloat() / seen).coerceIn(0f, 1f) else 0f
}

internal fun countBySource(images: List<IndexedImage>): Map<String, SourceCounts> =
    images.asSequence()
        .filter { it.status != ImageStatus.TRASHED }
        .groupingBy { it.sourceFolder }
        .fold(SourceCounts()) { acc, img ->
            if (img.status == ImageStatus.STAGED) acc.copy(staged = acc.staged + 1)
            else acc.copy(moved = acc.moved + 1)
        }

internal fun sourceProgress(counts: SourceCounts, remainingOnDisk: Int): SourceProgress {
    val done = counts.moved + counts.staged
    val seen = maxOf(remainingOnDisk + counts.moved, done)
    return SourceProgress(done = done, seen = seen)
}

@Composable
private fun WatchingPills(
    watchedFolders: List<WatchedFolder>,
    images: List<IndexedImage>,
    isScanning: Boolean,
    onOpen: () -> Unit
) {
    val countsBySource = remember(images) { countBySource(images) }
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
            val ring = MaterialTheme.colorScheme.primary
            val track = MaterialTheme.colorScheme.surfaceContainerHighest
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.clickable(onClick = onOpen)
            ) {
                Row(
                    modifier = Modifier.padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .drawWithContent {
                                drawContent()
                                drawCircle(track, style = Stroke(5.dp.toPx()))
                                drawArc(
                                    color = if (wf.enabled) ring else track,
                                    startAngle = -90f,
                                    sweepAngle = 360f * fraction,
                                    useCenter = false,
                                    style = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Column {
                        Text(
                            wf.displayName,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            when {
                                !wf.enabled -> "paused"
                                progress == null -> "counting"
                                else -> "${progress.done} / ${progress.seen}"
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

@Composable
internal fun NewBucketDialog(onDismiss: () -> Unit, onCreate: (String, Boolean, Boolean) -> Unit) {
    var name by remember { mutableStateOf("") }
    var lock by remember { mutableStateOf(false) }
    var noMedia by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New collection") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Folder name (e.g. Cosplay, Reference)") },
                    singleLine = true
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = lock, onCheckedChange = { lock = it })
                    Text("Require Biometric / PIN unlock")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = noMedia, onCheckedChange = { noMedia = it })
                    Text("Hide from system gallery (.nomedia)")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onCreate(name.trim(), lock, noMedia) }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
