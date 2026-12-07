@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.kura.sorter.ui.variants.journal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kura.sorter.data.db.AppSettings
import com.kura.sorter.data.db.ImageStatus
import com.kura.sorter.data.db.IndexedImage
import com.kura.sorter.data.db.TargetBucket
import com.kura.sorter.data.db.WatchedFolder
import com.kura.sorter.ui.library.CollectionPlates
import com.kura.sorter.ui.library.NewBucketDialog

@Composable
fun JournalCollectionsScreen(
    buckets: List<TargetBucket>,
    watchedFolders: List<WatchedFolder>,
    images: List<IndexedImage>,
    settings: AppSettings,
    ecchiUnlocked: Boolean,
    onOpenBucket: (TargetBucket) -> Unit,
    onOpenTrash: () -> Unit,
    onToggleWatch: (Boolean) -> Unit,
    onSetDryRun: (Boolean) -> Unit,
    onAddWatchedFolder: () -> Unit,
    onToggleWatchedFolder: (Long, Boolean) -> Unit,
    onToggleSubfolders: (Long, Boolean) -> Unit,
    onRemoveWatchedFolder: (Long) -> Unit,
    onAddCustomBucket: (String, Boolean, Boolean) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier
) {
    var showNewBucketDialog by remember { mutableStateOf(false) }
    val activeImages = remember(images) { images.filter { it.status != ImageStatus.TRASHED } }
    val trashCount = images.size - activeImages.size
    val imagesByBucket = remember(activeImages) { activeImages.groupBy { it.bucketKey } }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = navBottom + 96.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Collections",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { showNewBucketDialog = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("New", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Spacer(Modifier.width(6.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenTrash)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Trash $trashCount", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        item(key = "plates") {
            CollectionPlates(
                buckets = buckets,
                imagesByBucket = imagesByBucket,
                ecchiUnlocked = ecchiUnlocked,
                onOpen = onOpenBucket
            )
        }

        item(key = "watchControls") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (settings.watchEnabled) "Auto-watch on" else "Auto-watch off",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                if (settings.dryRunMode) "Dry-run: stage before moving" else "Live: move files on scan",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = settings.watchEnabled, onCheckedChange = onToggleWatch)
                    }
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = settings.dryRunMode,
                            onClick = { onSetDryRun(true) },
                            shape = SegmentedButtonDefaults.itemShape(0, 2)
                        ) { Text("Dry-run") }
                        SegmentedButton(
                            selected = !settings.dryRunMode,
                            onClick = { onSetDryRun(false) },
                            shape = SegmentedButtonDefaults.itemShape(1, 2)
                        ) { Text("Live move") }
                    }
                }
            }
        }

        item(key = "inboxesHeader") {
            Row(
                modifier = Modifier.fillMaxWidth(),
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

        items(watchedFolders, key = { "jwf-${it.id}" }) { wf ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(wf.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(wf.path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Switch(checked = wf.enabled, onCheckedChange = { onToggleWatchedFolder(wf.id, it) })
                        IconButton(onClick = { onRemoveWatchedFolder(wf.id) }, modifier = Modifier.size(40.dp)) {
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
