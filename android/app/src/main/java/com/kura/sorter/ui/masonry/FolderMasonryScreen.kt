package com.kura.sorter.ui.masonry

import android.app.Activity
import android.view.View
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import androidx.compose.ui.draw.blur
import com.kura.sorter.data.db.isHiddenThumb
import com.kura.sorter.data.db.IndexedImage
import com.kura.sorter.data.db.TargetBucket
import com.kura.sorter.ui.common.BlurredThumb
import kotlinx.coroutines.CancellationException
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FolderMasonryScreen(
    title: String,
    items: List<IndexedImage>,
    buckets: List<TargetBucket>,
    isTrashView: Boolean,
    isSensitive: Boolean = false,
    defaultColumns: Int = 2,
    currentBucketKey: String? = null,
    onBack: () -> Unit,
    onOpenViewer: (IndexedImage, List<IndexedImage>) -> Unit,
    onBatchMove: (List<IndexedImage>, String) -> Unit,
    onBatchTrash: (List<IndexedImage>) -> Unit,
    onRestoreTrash: (List<IndexedImage>) -> Unit,
    onDeleteForever: (List<IndexedImage>) -> Unit
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current
    var columns by remember(defaultColumns) { mutableIntStateOf(defaultColumns) }
    var aspectFilter by remember { mutableStateOf("ALL") }
    var selectedPaths by remember { mutableStateOf(setOf<String>()) }
    var showMoveSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val filtered = remember(items, aspectFilter) {
        when (aspectFilter) {
            "PORTRAIT" -> items.filter { it.height > it.width }
            "LANDSCAPE" -> items.filter { it.width > it.height }
            else -> items
        }
    }
    val chosen = remember(filtered, selectedPaths) {
        filtered.filter { it.path in selectedPaths }
    }
    val moveTargets = remember(buckets, currentBucketKey) {
        if (currentBucketKey == null) buckets else buckets.filter { it.key != currentBucketKey }
    }
    val lockedKeys = remember(buckets) { buckets.filter { it.isLocked }.map { it.key }.toSet() }
    val inSelectMode = chosen.isNotEmpty()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    PredictiveBackHandler(enabled = inSelectMode) { progress ->
        try {
            progress.collect {}
            selectedPaths = emptySet()
        } catch (_: CancellationException) {
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f)
                ),
                navigationIcon = {
                    IconButton(onClick = {
                        if (inSelectMode) selectedPaths = emptySet() else onBack()
                    }) {
                        Icon(
                            if (inSelectMode) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            if (inSelectMode) "${chosen.size} selected" else title,
                            fontWeight = FontWeight.Bold
                        )
                        if (!inSelectMode) {
                            Text("${filtered.size} items", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                actions = {
                    if (inSelectMode) {
                        IconButton(onClick = { selectedPaths = filtered.map { it.path }.toSet() }) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = "Select all")
                        }
                    } else {
                        IconButton(onClick = { columns = if (columns == 2) 3 else 2 }) {
                            Icon(Icons.Rounded.GridView, contentDescription = "Toggle columns")
                        }
                    }
                }
            )
        },
        bottomBar = {
            AnimatedVisibility(
                visible = inSelectMode,
                enter = slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { it } + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
            ) {
                Surface(
                    tonalElevation = 6.dp,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isTrashView) {
                            TextButton(onClick = {
                                onRestoreTrash(chosen)
                                selectedPaths = emptySet()
                            }) {
                                Icon(Icons.Rounded.RestoreFromTrash, contentDescription = null)
                                Spacer(Modifier.size(6.dp))
                                Text("Restore")
                            }
                            TextButton(onClick = {
                                showDeleteConfirm = true
                            }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                                Spacer(Modifier.size(6.dp))
                                Text("Delete Forever")
                            }
                        } else {
                            TextButton(onClick = { showMoveSheet = true }) {
                                Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null)
                                Spacer(Modifier.size(6.dp))
                                Text("Move")
                            }
                            TextButton(onClick = {
                                onBatchTrash(chosen)
                                selectedPaths = emptySet()
                            }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                                Spacer(Modifier.size(6.dp))
                                Text("Trash")
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("ALL" to "All", "PORTRAIT" to "Portrait", "LANDSCAPE" to "Landscape").forEach { (k, label) ->
                    FilterChip(
                        selected = aspectFilter == k,
                        onClick = {
                            if (aspectFilter != k) {
                                aspectFilter = k
                                selectedPaths = emptySet()
                            }
                        },
                        label = { Text(label) }
                    )
                }
            }

            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(columns),
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 6.dp, bottom = navBottom + 96.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalItemSpacing = 6.dp,
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.path }) { item ->
                    val isSelected = item.path in selectedPaths
                    val tileScale by animateFloatAsState(
                        targetValue = if (isSelected) 0.92f else 1f,
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                        label = "tileScale"
                    )
                    val ratio = if (item.width > 0 && item.height > 0) {
                        (item.width.toFloat() / item.height.toFloat()).coerceIn(0.45f, 2.2f)
                    } else 0.8f

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(ratio)
                            .graphicsLayer {
                                scaleX = tileScale
                                scaleY = tileScale
                            }
                            .clip(RoundedCornerShape(if (columns == 3) 12.dp else 16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .combinedClickable(
                                onClick = {
                                    if (inSelectMode) {
                                        selectedPaths = if (isSelected) selectedPaths - item.path else selectedPaths + item.path
                                    } else {
                                        onOpenViewer(item, filtered)
                                    }
                                },
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    selectedPaths = if (isSelected) selectedPaths - item.path else selectedPaths + item.path
                                }
                            )
                    ) {
                        if (item.isHiddenThumb(lockedKeys) && !isSensitive) {
                            BlurredThumb(
                                path = item.path,
                                modifier = Modifier.fillMaxSize(),
                                radius = 24.dp
                            )
                        } else {
                            AsyncImage(
                                model = File(item.path),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = isSelected,
                            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) + scaleIn(MaterialTheme.motionScheme.fastSpatialSpec()),
                            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + scaleOut(MaterialTheme.motionScheme.fastSpatialSpec()),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f))) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm && chosen.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = {
                Text(if (chosen.size == 1) "Delete 1 file forever?" else "Delete ${chosen.size} files forever?")
            },
            text = {
                Text("This permanently deletes the selected files from storage and cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteForever(chosen)
                        selectedPaths = emptySet()
                        showDeleteConfirm = false
                    }
                ) {
                    Text("Delete Forever", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showMoveSheet && chosen.isNotEmpty()) {
        ModalBottomSheet(onDismissRequest = { showMoveSheet = false }) {
            Column(
                modifier = Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Move ${chosen.size} items to...", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                moveTargets.forEach { b ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = {
                            onBatchMove(chosen, b.key)
                            selectedPaths = emptySet()
                            showMoveSheet = false
                        })
                    ) {
                        Text(b.displayName, modifier = Modifier.padding(16.dp), fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.size(16.dp))
            }
        }
    }
}
