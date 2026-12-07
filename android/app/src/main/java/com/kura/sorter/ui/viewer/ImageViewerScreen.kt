package com.kura.sorter.ui.viewer

import android.app.Activity
import android.app.WallpaperManager
import android.content.Intent
import android.graphics.ImageDecoder
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import com.kura.sorter.data.db.ImageStatus
import com.kura.sorter.data.db.IndexedImage
import com.kura.sorter.data.db.TargetBucket
import com.kura.sorter.data.db.isHiddenThumb
import com.kura.sorter.ui.common.BlurredThumb
import com.kura.sorter.ui.common.MixedAnswerButtons
import com.kura.sorter.ui.theme.kuraBucketColor
import com.kura.sorter.ui.variants.extractTopTwo
import com.kura.sorter.ui.variants.readableClassLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageViewerScreen(
    images: List<IndexedImage>,
    currentPath: String,
    buckets: List<TargetBucket>,
    ecchiUnlocked: Boolean = false,
    onCurrentImageChanged: (IndexedImage) -> Unit,
    onBack: () -> Unit,
    onMoveToBucket: (IndexedImage, String) -> Unit,
    onTrash: (IndexedImage) -> Unit,
    onNotify: (String) -> Unit
) {
    if (images.isEmpty()) return

    val ctx = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()

    val initialPage = remember(currentPath) {
        images.indexOfFirst { it.path == currentPath }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { images.size })

    var showChrome by remember { mutableStateOf(true) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var revealedPaths by remember { mutableStateOf(setOf<String>()) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var lastTapMs by remember { mutableLongStateOf(0L) }
    var backProgress by remember { mutableFloatStateOf(0f) }

    val safePage = pagerState.currentPage.coerceIn(0, (images.size - 1).coerceAtLeast(0))
    val currentImage = images[safePage]
    val lockedKeys = remember(buckets) { buckets.filter { it.isLocked }.map { it.key }.toSet() }
    val targetBuckets = remember(buckets) { buckets.filter { it.key != "needs_review" } }
    val bucketNames = remember(buckets) { buckets.associate { it.key to it.displayName } }
    val currentFile = remember(currentImage.path) { File(currentImage.path) }
    val swipeUpPx = with(density) { 56.dp.toPx() }

    LaunchedEffect(images, currentPath) {
        val idx = images.indexOfFirst { it.path == currentPath }
        if (idx >= 0 && idx != pagerState.currentPage && !pagerState.isScrollInProgress) {
            pagerState.scrollToPage(idx)
        }
    }

    LaunchedEffect(currentImage.path) {
        scale = 1f
        offsetX = 0f
        offsetY = 0f
        onCurrentImageChanged(currentImage)
    }

    LaunchedEffect(ecchiUnlocked) {
        if (!ecchiUnlocked) revealedPaths = emptySet()
    }

    PredictiveBackHandler(enabled = !showInfoSheet) { progress ->
        try {
            progress.collect { event -> backProgress = event.progress }
            onBack()
        } catch (_: CancellationException) {
            backProgress = 0f
        }
    }

    DisposableEffect(showChrome) {
        val window = (ctx as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (controller != null) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (showChrome) {
                controller.show(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val s = 1f - 0.08f * backProgress
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape((28f * backProgress).dp))
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = scale <= 1.01f,
            key = { index -> images[index].path },
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val pageImg = images[page]
            val pageFile = remember(pageImg.path) { File(pageImg.path) }
            val pageHidden = pageImg.isHiddenThumb(lockedKeys) && !ecchiUnlocked && pageImg.path !in revealedPaths
            val isCurrentPage = page == safePage

            if (pageHidden) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            revealedPaths = revealedPaths + pageImg.path
                        },
                    contentAlignment = Alignment.Center
                ) {
                    BlurredThumb(
                        path = pageImg.path,
                        modifier = Modifier.fillMaxSize(),
                        radius = 24.dp
                    )
                    Surface(
                        color = Color.Black.copy(alpha = 0.66f),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                "Tap to reveal",
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(pageImg.path, isCurrentPage) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var totalMove = 0f
                                var totalDx = 0f
                                var totalDy = 0f
                                var wasMultiTouch = false
                                var swipeUpTriggered = false
                                var lastPos = down.position

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) break

                                    if (pressed.size >= 2 && isCurrentPage) {
                                        wasMultiTouch = true
                                        val zoomChange = event.calculateZoom()
                                        val panChange = event.calculatePan()
                                        val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
                                        scale = nextScale
                                        if (nextScale > 1.01f) {
                                            val maxX = (size.width * (nextScale - 1f)) * 0.55f
                                            val maxY = (size.height * (nextScale - 1f)) * 0.55f
                                            offsetX = (offsetX + panChange.x).coerceIn(-maxX, maxX)
                                            offsetY = (offsetY + panChange.y).coerceIn(-maxY, maxY)
                                        } else {
                                            scale = 1f
                                            offsetX = 0f
                                            offsetY = 0f
                                        }
                                        event.changes.forEach { it.consume() }
                                    } else if (!wasMultiTouch) {
                                        val c = pressed.first()
                                        val delta = c.position - lastPos
                                        lastPos = c.position
                                        totalMove += delta.getDistance()
                                        totalDx += delta.x
                                        totalDy += delta.y

                                        if (isCurrentPage && scale > 1.01f) {
                                            val maxX = (size.width * (scale - 1f)) * 0.55f
                                            val maxY = (size.height * (scale - 1f)) * 0.55f
                                            offsetX = (offsetX + delta.x).coerceIn(-maxX, maxX)
                                            offsetY = (offsetY + delta.y).coerceIn(-maxY, maxY)
                                            c.consume()
                                        } else if (isCurrentPage && !swipeUpTriggered && totalDy < -swipeUpPx && abs(totalDy) > abs(totalDx) * 1.4f) {
                                            swipeUpTriggered = true
                                            c.consume()
                                            showInfoSheet = true
                                        }
                                    }
                                }

                                if (isCurrentPage && !wasMultiTouch && !swipeUpTriggered && totalMove < viewConfig.touchSlop) {
                                    val nowMs = System.currentTimeMillis()
                                    if (nowMs - lastTapMs < 280L) {
                                        lastTapMs = 0L
                                        if (scale > 1.01f) {
                                            scale = 1f
                                            offsetX = 0f
                                            offsetY = 0f
                                        } else {
                                            scale = 2.4f
                                            offsetX = 0f
                                            offsetY = 0f
                                        }
                                    } else {
                                        lastTapMs = nowMs
                                        showChrome = !showChrome
                                    }
                                }
                            }
                        }
                ) {
                    AsyncImage(
                        model = pageFile,
                        contentDescription = pageFile.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = if (isCurrentPage) scale else 1f,
                                scaleY = if (isCurrentPage) scale else 1f,
                                translationX = if (isCurrentPage) offsetX else 0f,
                                translationY = if (isCurrentPage) offsetY else 0f
                            )
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.84f), Color.Black.copy(alpha = 0.36f), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                    Text(
                        text = currentFile.name,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = currentImage.sourceFolder.ifBlank { "Inbox" },
                        color = Color.White.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.48f))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "${safePage + 1} / ${images.size}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                IconButton(
                    onClick = {
                        runCatching {
                            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", currentFile)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "image/*"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            ctx.startActivity(Intent.createChooser(intent, "Share image"))
                        }
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                IconButton(
                    onClick = {
                        scope.launch(Dispatchers.IO) {
                            runCatching {
                                val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(currentFile)) { decoder, _, _ ->
                                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                                }
                                WallpaperManager.getInstance(ctx).setBitmap(bmp)
                                bmp.recycle()
                            }.onSuccess { onNotify("Wallpaper updated") }
                                .onFailure { onNotify("Failed setting wallpaper") }
                        }
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Rounded.Wallpaper, contentDescription = "Set wallpaper", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = { showInfoSheet = true }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Info, contentDescription = "Details", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }

        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.25f to Color.Black.copy(alpha = 0.68f),
                            1f to Color.Black.copy(alpha = 0.92f)
                        )
                    )
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { showInfoSheet = true }
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    Icon(
                        Icons.Rounded.KeyboardArrowUp,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Swipe up for details",
                        color = Color.White.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                MixedAnswerButtons(
                    item = currentImage,
                    targetBuckets = targetBuckets,
                    bucketNames = bucketNames,
                    onMove = { key -> onMoveToBucket(currentImage, key) },
                    onTrash = { onTrash(currentImage) },
                    showTrash = currentImage.status != ImageStatus.TRASHED,
                    compact = true,
                    onDarkScrim = true
                )
            }
        }
    }

    if (showInfoSheet) {
        val topTwo = remember(currentImage.topTags, currentImage.predClass, currentImage.confidence) {
            extractTopTwo(currentImage)
        }
        val firstName = readableClassLabel(topTwo.firstKey, bucketNames)
        val firstPct = (topTwo.firstProb * 100f).roundToInt()
        val secondName = topTwo.secondKey?.let { readableClassLabel(it, bucketNames) }
        val secondPct = (topTwo.secondProb * 100f).roundToInt()
        val fileBytes = remember(currentImage.path) { if (currentFile.exists()) currentFile.length() else 0L }
        val sizeText = remember(currentImage.width, currentImage.height, fileBytes) {
            val parts = mutableListOf<String>()
            if (currentImage.width > 0 && currentImage.height > 0) {
                parts.add("${currentImage.width} × ${currentImage.height}")
            }
            if (fileBytes > 0L) {
                parts.add(formatByteSize(fileBytes))
            }
            if (parts.isEmpty()) "Unknown" else parts.joinToString(" · ")
        }
        val dateText = remember(currentImage.path, currentImage.updatedAt) {
            val ts = currentFile.lastModified().takeIf { it > 0L } ?: currentImage.updatedAt
            SimpleDateFormat("d MMM yyyy · HH:mm", Locale.getDefault()).format(Date(ts))
        }

        ModalBottomSheet(onDismissRequest = { showInfoSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = currentFile.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = currentImage.sourceFolder.ifBlank { "Inbox" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(kuraBucketColor(topTwo.firstKey))
                            )
                            Text(
                                text = "$firstName $firstPct%",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (secondName != null && topTwo.secondKey != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(kuraBucketColor(topTwo.secondKey))
                                )
                                Text(
                                    text = "$secondName $secondPct%",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(topTwo.firstProb.coerceAtLeast(0.05f))
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(4.dp))
                                .background(kuraBucketColor(topTwo.firstKey))
                        )
                        if (topTwo.secondKey != null && topTwo.secondProb > 0f) {
                            Box(
                                modifier = Modifier
                                    .weight(topTwo.secondProb.coerceAtLeast(0.05f))
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(kuraBucketColor(topTwo.secondKey))
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                InfoMetaRow("Margin", String.format(Locale.US, "%.2f", currentImage.margin))
                InfoMetaRow("Size", sizeText)
                InfoMetaRow("Date", dateText)
                InfoMetaRow("Source", currentImage.sourceFolder.ifBlank { "Inbox" })

                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun InfoMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatByteSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
