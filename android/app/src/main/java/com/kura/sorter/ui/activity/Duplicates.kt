package com.kura.sorter.ui.activity

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kura.sorter.data.db.IndexedImage
import com.kura.sorter.data.db.isHiddenThumb
import com.kura.sorter.ui.common.BlurredThumb
import java.io.File
import java.security.MessageDigest
import java.util.Locale

data class DuplicateGroup(
    val items: List<IndexedImage>,
    val keep: IndexedImage,
    val exact: Boolean,
    val extraBytes: Long
) {
    val extras: List<IndexedImage> get() = items.filter { it.path != keep.path }
}

data class DuplicateScanState(
    val running: Boolean = false,
    val compared: Int = 0,
    val groups: List<DuplicateGroup>? = null
)

fun buildDuplicateGroup(items: List<IndexedImage>): DuplicateGroup {
    val sizes = items.associate { it.path to File(it.path).length() }
    val keep = items.maxWith(compareBy<IndexedImage>({ it.width.toLong() * it.height }, { sizes.getValue(it.path) }))
    val exact = sizes.values.distinct().size == 1 && items.map { md5(File(it.path)) }.distinct().size == 1
    val extraBytes = items.filter { it.path != keep.path }.sumOf { sizes.getValue(it.path) }
    return DuplicateGroup(items.sortedByDescending { it.path == keep.path }, keep, exact, extraBytes)
}

private fun md5(file: File): String = runCatching {
    val md = MessageDigest.getInstance("MD5")
    file.inputStream().use { input ->
        val buf = ByteArray(1 shl 16)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
        }
    }
    md.digest().joinToString("") { "%02x".format(it) }
}.getOrDefault(file.path)

fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.US, "%.1f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", bytes / (1L shl 20).toDouble())
    else -> "${(bytes / 1024).coerceAtLeast(1)} KB"
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DuplicatesCard(
    state: DuplicateScanState,
    lockedKeys: Set<String>,
    onFind: () -> Unit,
    onTrash: (List<DuplicateGroup>) -> Unit,
    onOpenViewer: (IndexedImage, List<IndexedImage>) -> Unit
) {
    val groups = state.groups
    val extras = groups?.sumOf { it.extras.size } ?: 0
    val bytes = groups?.sumOf { it.extraBytes } ?: 0L
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Duplicates", style = MaterialTheme.typography.titleMedium)
                    Text(
                        when {
                            state.running -> "Comparing your images…"
                            groups == null -> "Finds copies across inboxes and collections"
                            groups.isEmpty() -> "No duplicates in ${state.compared} images"
                            else -> "${groups.size} groups · $extras extra ${if (extras == 1) "copy" else "copies"} · ${formatBytes(bytes)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (state.running) {
                    LoadingIndicator(modifier = Modifier.size(36.dp))
                } else if (!groups.isNullOrEmpty()) {
                    FilledTonalButton(onClick = { onTrash(groups) }, shape = RoundedCornerShape(999.dp)) {
                        Text("Trash $extras")
                    }
                } else {
                    FilledTonalButton(onClick = onFind, shape = RoundedCornerShape(999.dp)) {
                        Text(if (groups == null) "Find" else "Scan again")
                    }
                }
            }
            groups?.forEach { group ->
                DuplicateGroupRow(group, lockedKeys, onTrash = { onTrash(listOf(group)) }, onOpenViewer = onOpenViewer)
            }
        }
    }
}

@Composable
private fun DuplicateGroupRow(
    group: DuplicateGroup,
    lockedKeys: Set<String>,
    onTrash: () -> Unit,
    onOpenViewer: (IndexedImage, List<IndexedImage>) -> Unit
) {
    val hideAll = group.items.any { it.isHiddenThumb(lockedKeys) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${if (group.exact) "Exact copies" else "Near copies"} · ${group.items.size}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onTrash) { Text("Trash ${group.extras.size} · ${formatBytes(group.extraBytes)}") }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(group.items, key = { it.path }) { img ->
                val keep = img.path == group.keep.path
                val shape = RoundedCornerShape(14.dp)
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(shape)
                            .then(if (keep) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier.alpha(0.7f))
                            .clickable { onOpenViewer(img, group.items) }
                    ) {
                        if (hideAll) {
                            BlurredThumb(img.path, Modifier.fillMaxSize())
                        } else {
                            AsyncImage(model = File(img.path), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                    Text(
                        if (keep) "Keep · ${img.width}×${img.height}" else "${img.width}×${img.height}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (keep) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
