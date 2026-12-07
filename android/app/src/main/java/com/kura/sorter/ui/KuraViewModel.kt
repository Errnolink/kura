package com.kura.sorter.ui

import android.app.Application
import android.app.job.JobScheduler
import android.net.Uri
import android.os.Environment
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kura.sorter.KuraApplication
import com.kura.sorter.data.db.AppSettings
import com.kura.sorter.data.db.ImageStatus
import com.kura.sorter.data.db.IndexedImage
import com.kura.sorter.data.db.MoveHistory
import com.kura.sorter.data.db.STAGED_UNDO_PREFIX
import com.kura.sorter.data.db.TargetBucket
import com.kura.sorter.data.db.UserLabel
import com.kura.sorter.ml.OnnxImageClassifier
import com.kura.sorter.ml.computeSettlePreview
import com.kura.sorter.ml.DuplicateFinder
import com.kura.sorter.ml.KnnMemory
import com.kura.sorter.ui.activity.DuplicateGroup
import com.kura.sorter.ui.activity.DuplicateScanState
import com.kura.sorter.ui.activity.buildDuplicateGroup
import com.kura.sorter.ui.variants.newCollectionName
import com.kura.sorter.storage.FileMover
import com.kura.sorter.storage.LabelExporter
import com.kura.sorter.worker.WatchScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.Locale
import java.util.UUID

data class SystemHealth(
    val hasAllFilesAccess: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val visionModelReady: Boolean = false,
    val headModelReady: Boolean = false,
    val ecchiNoMediaReady: Boolean = false,
    val activeManifestName: String = "Default",
    val startupSummary: String = "Measuring...",
    val pendingJobHint: String = "No deferred background jobs"
)

data class UndoRestoreTarget(
    val bucketKey: String,
    val status: ImageStatus,
    val useNoMedia: Boolean
)

enum class MoveExecutionMode {
    STAGE,
    MOVE
}

internal fun decideMoveExecutionMode(dryRunMode: Boolean): MoveExecutionMode =
    if (dryRunMode) MoveExecutionMode.STAGE else MoveExecutionMode.MOVE

internal fun encodeStagedUndoFrom(
    previousStatus: ImageStatus,
    previousBucket: String,
    previousProposed: String,
    path: String
): String = "$STAGED_UNDO_PREFIX${previousStatus.name}:$previousBucket:$previousProposed|$path"

internal sealed interface UndoPlan {
    data class RevertStaged(
        val path: String,
        val bucketKey: String,
        val proposedBucket: String,
        val status: ImageStatus
    ) : UndoPlan

    data class MoveFileBack(
        val currentPath: String,
        val originalPath: String,
        val restoreTarget: UndoRestoreTarget
    ) : UndoPlan
}

internal fun resolveUndoPlan(
    entry: MoveHistory,
    buckets: List<TargetBucket>
): UndoPlan {
    if (entry.fromPath.startsWith(STAGED_UNDO_PREFIX)) {
        val payload = entry.fromPath.removePrefix(STAGED_UNDO_PREFIX)
        val header = payload.substringBefore('|')
        val parts = header.split(':')
        val prevStatus = parts.getOrNull(0)?.let { runCatching { ImageStatus.valueOf(it) }.getOrNull() } ?: ImageStatus.STAGED
        val prevBucket = parts.getOrNull(1)?.ifBlank { "needs_review" } ?: "needs_review"
        val prevProposed = parts.getOrNull(2)?.ifBlank { prevBucket } ?: prevBucket
        return UndoPlan.RevertStaged(
            path = entry.toPath,
            bucketKey = prevBucket,
            proposedBucket = prevProposed,
            status = prevStatus
        )
    }
    return UndoPlan.MoveFileBack(
        currentPath = entry.toPath,
        originalPath = entry.fromPath,
        restoreTarget = resolveUndoRestoreTarget(entry.fromPath, buckets)
    )
}

internal fun selectMissingPathsToPrune(
    images: List<IndexedImage>,
    trashDirPath: String,
    fileExists: (String) -> Boolean
): List<String> {
    val cleanTrash = trashDirPath.trimEnd('/', '\\')
    val sep = if (cleanTrash.contains('\\') && !cleanTrash.contains('/')) '\\' else '/'
    val result = mutableListOf<String>()
    for (img in images) {
        if (fileExists(img.path)) continue
        if (img.status == ImageStatus.TRASHED) {
            val name = img.path.substringAfterLast('/').substringAfterLast('\\')
            if (cleanTrash.isNotEmpty() && name.isNotEmpty()) {
                val inTrash = "$cleanTrash$sep$name"
                if (fileExists(inTrash)) continue
            }
        }
        result.add(img.path)
    }
    return result
}

internal fun resolveUndoRestoreTarget(
    origPath: String,
    buckets: List<TargetBucket>
): UndoRestoreTarget {
    val origParent = File(origPath).parentFile
    val origCanonical = origParent?.let { parent -> runCatching { parent.canonicalPath }.getOrElse { parent.absolutePath } }
    val matched = if (origCanonical != null) {
        buckets.firstOrNull { b ->
            val bucketCanonical = runCatching { File(b.targetPath).canonicalPath }.getOrElse { File(b.targetPath).absolutePath }
            bucketCanonical == origCanonical
        }
    } else null
    return if (matched != null) {
        UndoRestoreTarget(
            bucketKey = matched.key,
            status = if (matched.key == "needs_review") ImageStatus.REVIEW else ImageStatus.MOVED,
            useNoMedia = matched.useNoMedia
        )
    } else {
        UndoRestoreTarget(
            bucketKey = "needs_review",
            status = ImageStatus.REVIEW,
            useNoMedia = false
        )
    }
}

class KuraViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as KuraApplication
    val store = app.store

    val watchedFolders = store.watchedFolders
    val targetBuckets = store.targetBuckets
    val images = store.images
    val userLabels = store.userLabels
    val moveHistory = store.moveHistory
    val settings = store.settings

    private val _ecchiUnlocked = MutableStateFlow(false)
    val ecchiUnlocked: StateFlow<Boolean> = _ecchiUnlocked.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<Pair<String, (() -> Unit)?>?>(null)
    val snackbarMessage: StateFlow<Pair<String, (() -> Unit)?>?> = _snackbarMessage.asStateFlow()

    private val _health = MutableStateFlow(SystemHealth())
    val health: StateFlow<SystemHealth> = _health.asStateFlow()

    private val _duplicates = MutableStateFlow(DuplicateScanState())
    val duplicates: StateFlow<DuplicateScanState> = _duplicates.asStateFlow()

    fun findDuplicates() {
        if (_duplicates.value.running) return
        _duplicates.value = _duplicates.value.copy(running = true)
        viewModelScope.launch(Dispatchers.Default) {
            store.ensureInitialized()
            val byPath = store.images.value.filter { it.status != ImageStatus.TRASHED }.associateBy { it.path }
            val blobs = store.loadImageEmbeddings().filterKeys { it in byPath && File(it).exists() }
            val items = blobs.keys.map { byPath.getValue(it) }
            val vectors = items.map { img ->
                val blob = blobs.getValue(img.path)
                KnnMemory.normalizeL2(KnnMemory.decodeFp16(blob, blob.size / 2))
            }
            val groups = DuplicateFinder.group(vectors).map { idx -> buildDuplicateGroup(idx.map { items[it] }) }
                .sortedByDescending { it.extraBytes }
            _duplicates.value = DuplicateScanState(running = false, compared = items.size, groups = groups)
        }
    }

    fun trashDuplicateExtras(groups: List<DuplicateGroup>) {
        val extras = groups.flatMap { it.extras }
        if (extras.isEmpty()) return
        trashImages(extras)
        val gone = extras.mapTo(HashSet()) { it.path }
        _duplicates.value = _duplicates.value.copy(groups = _duplicates.value.groups?.filterNot { g -> g.extras.all { it.path in gone } })
    }

    private val syncMutex = kotlinx.coroutines.sync.Mutex()
    private val fileOpMutex = kotlinx.coroutines.sync.Mutex()

    init {
        refreshSystemHealth()
        syncExistingKuraFiles()
    }

    fun refreshSystemHealth() {
        viewModelScope.launch(Dispatchers.IO) {
            store.ensureInitialized()
            val allFiles = Environment.isExternalStorageManager()
            val pm = app.getSystemService(PowerManager::class.java)
            val batteryOk = pm?.isIgnoringBatteryOptimizations(app.packageName) ?: true
            val clf = OnnxImageClassifier(app)
            val ecchiBucket = store.targetBuckets.value.firstOrNull { it.key == "ecchi" }
            val nomediaOk = ecchiBucket?.let { File(it.targetPath, ".nomedia").exists() } ?: false
            val jobHint = runCatching {
                val js = app.getSystemService(JobScheduler::class.java)
                val jobs = js?.allPendingJobs ?: emptyList()
                val reasons = jobs.flatMap { j ->
                    js?.getPendingJobReasons(j.id)?.toList().orEmpty()
                }.distinct()
                if (reasons.isNotEmpty()) "${jobs.size} job(s) waiting (codes: ${reasons.take(3).joinToString()})"
                else "${jobs.size} scheduled job(s) ready"
            }.getOrDefault("Scheduler OK")

            _health.value = SystemHealth(
                hasAllFilesAccess = allFiles,
                batteryUnrestricted = batteryOk,
                visionModelReady = clf.isVisionModelReady(),
                headModelReady = clf.isHeadModelReady(),
                ecchiNoMediaReady = nomediaOk,
                activeManifestName = clf.loadManifestOnly().name,
                startupSummary = app.lastStartupSummary,
                pendingJobHint = jobHint
            )
        }
    }

    fun syncExistingKuraFiles() {
        viewModelScope.launch(Dispatchers.IO) {
            if (!syncMutex.tryLock()) return@launch
            try {
                store.ensureInitialized()
                if (!Environment.isExternalStorageManager()) return@launch
                if (Environment.getExternalStorageState() != Environment.MEDIA_MOUNTED) return@launch
                val trash = FileMover.trashDir()
                val toPrune = selectMissingPathsToPrune(
                    images = store.images.value,
                    trashDirPath = trash.absolutePath,
                    fileExists = { path -> File(path).exists() }
                ).filter { File(it).parentFile?.isDirectory == true }
                var changed = false
                if (toPrune.isNotEmpty()) {
                    for (path in toPrune) {
                        store.deleteIndexedImageByPath(path)
                    }
                    changed = true
                }
                val prunedSet = toPrune.toSet()
                val existing = store.images.value
                    .filterNot { it.path in prunedSet }
                    .associateBy { it.path }
                var foundNew = false
                for (b in store.targetBuckets.value) {
                    val dir = File(b.targetPath)
                    if (!dir.exists()) continue
                    val files = dir.listFiles()?.filter { FileMover.isImageFile(it) } ?: continue
                    for (f in files) {
                        if (existing.containsKey(f.absolutePath)) continue
                        val status = if (b.key == "needs_review") ImageStatus.REVIEW else ImageStatus.MOVED
                        store.upsertImage(
                            IndexedImage(
                                path = f.absolutePath,
                                fileKey = "${f.length()}:${f.lastModified()}",
                                sourceFolder = b.displayName,
                                bucketKey = b.key,
                                proposedBucket = b.key,
                                predClass = b.key,
                                confidence = 1.0f,
                                margin = 1.0f,
                                ecchiProb = if (b.key == "ecchi") 1.0f else 0.0f,
                                gateReason = "existing_folder",
                                width = 0,
                                height = 0,
                                topTags = "",
                                status = status
                            ),
                            publish = false
                        )
                        foundNew = true
                    }
                }
                trash.listFiles()?.filter { FileMover.isImageFile(it) }?.forEach { f ->
                    if (!existing.containsKey(f.absolutePath)) {
                        store.upsertImage(
                            IndexedImage(
                                path = f.absolutePath,
                                fileKey = "${f.length()}:${f.lastModified()}",
                                sourceFolder = "Trash",
                                bucketKey = "trash",
                                proposedBucket = "needs_review",
                                predClass = "trash",
                                confidence = 1f,
                                margin = 1f,
                                ecchiProb = 0f,
                                gateReason = "trashed",
                                width = 0,
                                height = 0,
                                topTags = "",
                                status = ImageStatus.TRASHED
                            ),
                            publish = false
                        )
                        foundNew = true
                    }
                }
                if (changed || foundNew) store.reloadAll()
            } finally {
                syncMutex.unlock()
            }
        }
    }

    fun setEcchiUnlocked(unlocked: Boolean) {
        _ecchiUnlocked.value = unlocked
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String, undoAction: (() -> Unit)? = null) {
        _snackbarMessage.value = msg to undoAction
    }

    private fun launchFileOp(block: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            fileOpMutex.withLock {
                store.ensureInitialized()
                block()
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val before = store.settings.value.watchEnabled
        store.updateSettings(transform)
        val after = store.settings.value.watchEnabled
        if (before == after) return
        if (after) {
            WatchScheduler.scheduleContentTrigger(app)
            WatchScheduler.schedulePeriodicSafetyNet(app)
        } else {
            WatchScheduler.cancelAll(app)
        }
    }

    fun scanNow() {
        WatchScheduler.triggerImmediateScan(app, rearmTrigger = store.settings.value.watchEnabled)
        showMessage("Background scan started")
    }

    fun stopScan() {
        WatchScheduler.cancelActiveScan(app)
        store.setScanning(false, "Stopped", 0, 0, 0L)
        showMessage("Scan stopped")
    }

    fun addWatchedFolder(path: String, displayName: String, includeSubfolders: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            store.ensureInitialized()
            store.addWatchedFolder(path, displayName, includeSubfolders)
            showMessage("Watching $displayName")
        }
    }

    fun toggleWatchedFolder(id: Long, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            store.ensureInitialized()
            store.toggleWatchedFolder(id, enabled)
        }
    }

    fun toggleWatchedSubfolders(id: Long, include: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            store.ensureInitialized()
            store.toggleWatchedSubfolders(id, include)
        }
    }

    fun removeWatchedFolder(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            store.ensureInitialized()
            store.removeWatchedFolder(id)
        }
    }

    fun addCustomBucket(name: String, lock: Boolean, useNoMedia: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            store.ensureInitialized()
            val b = store.addCustomBucket(name, lock, useNoMedia)
            FileMover.ensureNoMedia(File(b.targetPath), b.useNoMedia)
            showMessage("Created collection ${b.displayName}")
        }
    }

    fun toggleEcchiNoMedia(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            store.ensureInitialized()
            val b = store.targetBuckets.value.firstOrNull { it.key == "ecchi" } ?: return@launch
            store.updateBucketPrivacy("ecchi", b.isLocked, enabled)
            FileMover.ensureNoMedia(File(b.targetPath), enabled)
            refreshSystemHealth()
        }
    }

    fun moveImages(items: List<IndexedImage>, targetBucketKey: String, recordCorrection: Boolean = true) {
        if (items.isEmpty()) return
        launchFileOp {
            val bucket = store.targetBuckets.value.firstOrNull { it.key == targetBucketKey }
                ?: newCollectionName(targetBucketKey)?.let { name ->
                    store.addCustomBucket(name).also { FileMover.ensureNoMedia(File(it.targetPath), it.useNoMedia) }
                }
                ?: return@launchFileOp
            val mode = decideMoveExecutionMode(store.settings.value.dryRunMode)
            val batchId = UUID.randomUUID().toString().take(8)

            if (mode == MoveExecutionMode.STAGE) {
                var stagedCount = 0
                for (item in items) {
                    val src = File(item.path)
                    if (!src.exists()) continue
                    if (item.status == ImageStatus.STAGED && item.bucketKey == bucket.key && item.proposedBucket == bucket.key) continue
                    val emb = if (recordCorrection) item.embeddingFp16 ?: store.getImageEmbedding(item.path) else null
                    store.updateImageStagedState(item.path, bucket.key, bucket.key, ImageStatus.STAGED)
                    store.insertMoveHistory(
                        MoveHistory(
                            batchId = batchId,
                            fromPath = encodeStagedUndoFrom(item.status, item.bucketKey, item.proposedBucket, item.path),
                            toPath = item.path,
                            bucketKey = bucket.key
                        )
                    )
                    if (recordCorrection) {
                        store.upsertUserLabel(
                            UserLabel(
                                filePath = item.path,
                                sourceFolder = item.sourceFolder,
                                predictedBucket = item.predClass,
                                trueLabel = bucket.key,
                                embeddingFp16 = emb
                            )
                        )
                        LabelExporter.saveTrainingCopy(src, bucket.key, item.path)
                    }
                    stagedCount++
                }
                store.reloadAll()
                if (stagedCount > 0) {
                    val label = if (stagedCount == 1) "Staged to ${bucket.displayName}" else "Staged $stagedCount items to ${bucket.displayName}"
                    showMessage(label) { undoBatch(batchId) }
                }
                return@launchFileOp
            }

            val destDir = File(bucket.targetPath)
            FileMover.ensureNoMedia(destDir, bucket.useNoMedia)
            val movedPairs = mutableListOf<Pair<IndexedImage, File>>()
            val scanPaths = mutableListOf<String>()

            for (item in items) {
                val src = File(item.path)
                if (!src.exists()) continue
                if (src.parentFile?.canonicalPath == destDir.canonicalPath) continue
                val dst = runCatching { FileMover.moveFile(src, destDir, null) }.getOrNull() ?: continue
                scanPaths.add(src.absolutePath)
                if (!bucket.useNoMedia) scanPaths.add(dst.absolutePath)
                val emb = if (recordCorrection) item.embeddingFp16 ?: store.getImageEmbedding(item.path) else null
                val newStatus = if (bucket.key == "needs_review") ImageStatus.REVIEW else ImageStatus.MOVED
                store.updateImagePathAndStatus(item.path, dst.absolutePath, bucket.key, newStatus)
                store.insertMoveHistory(
                    MoveHistory(
                        batchId = batchId,
                        fromPath = item.path,
                        toPath = dst.absolutePath,
                        bucketKey = bucket.key
                    )
                )
                if (recordCorrection) {
                    store.upsertUserLabel(
                        UserLabel(
                            filePath = dst.absolutePath,
                            sourceFolder = item.sourceFolder,
                            predictedBucket = item.predClass,
                            trueLabel = bucket.key,
                            embeddingFp16 = emb
                        )
                    )
                    LabelExporter.saveTrainingCopy(dst, bucket.key, dst.absolutePath)
                }
                movedPairs.add(item to dst)
            }
            FileMover.scanMediaBatch(app, scanPaths)
            store.reloadAll()
            if (movedPairs.isNotEmpty()) {
                val label = if (movedPairs.size == 1) "Moved to ${bucket.displayName}" else "Moved ${movedPairs.size} items to ${bucket.displayName}"
                showMessage(label) { undoBatch(batchId) }
            }
        }
    }

    fun overrideStagedProposal(item: IndexedImage, newBucketKey: String) {
        launchFileOp {
            val emb = item.embeddingFp16 ?: store.getImageEmbedding(item.path)
            store.updateImageProposedBucket(item.path, newBucketKey)
            store.upsertUserLabel(
                UserLabel(
                    filePath = item.path,
                    sourceFolder = item.sourceFolder,
                    predictedBucket = item.predClass,
                    trueLabel = newBucketKey,
                    embeddingFp16 = emb
                )
            )
            LabelExporter.saveTrainingCopy(File(item.path), newBucketKey, item.path)
            store.reloadAll()
        }
    }

    fun settleCloseCalls(newMarginThreshold: Float, reviewItems: List<IndexedImage>) {
        val rounded = (kotlin.math.round(newMarginThreshold * 100f) / 100f).coerceIn(0.02f, 0.40f)
        launchFileOp {
            updateSettings { it.copy(marginThreshold = rounded) }
            val s = store.settings.value
            val bucketMap = store.targetBuckets.value
                .filter { it.key != "needs_review" }
                .associateBy { it.key }
            val preview = computeSettlePreview(
                reviewItems = reviewItems,
                sliderMargin = rounded,
                confThreshold = s.confThreshold,
                validBucketKeys = bucketMap.keys
            )
            if (preview.settleable.isEmpty()) {
                showMessage("Margin gate set to ${String.format(Locale.US, "%.2f", rounded)}")
                return@launchFileOp
            }
            if (s.dryRunMode) {
                var staged = 0
                for (item in preview.settleable) {
                    val target = bucketMap[item.predClass] ?: continue
                    store.settleStagedImage(
                        path = item.path,
                        bucketKey = target.key,
                        gateReason = "calibrated:${item.predClass}(${String.format(Locale.US, "%.2f", item.confidence)})"
                    )
                    staged++
                }
                store.reloadAll()
                if (staged > 0) {
                    showMessage("Staged $staged close calls · gate ${String.format(Locale.US, "%.2f", rounded)}")
                }
            } else {
                val batchId = UUID.randomUUID().toString().take(8)
                val scanPaths = mutableListOf<String>()
                var moved = 0
                for (item in preview.settleable) {
                    val target = bucketMap[item.predClass] ?: continue
                    val src = File(item.path)
                    if (!src.exists()) continue
                    val destDir = File(target.targetPath)
                    FileMover.ensureNoMedia(destDir, target.useNoMedia)
                    val dst = runCatching { FileMover.moveFile(src, destDir, null) }.getOrNull() ?: continue
                    scanPaths.add(src.absolutePath)
                    if (!target.useNoMedia) scanPaths.add(dst.absolutePath)
                    store.updateImagePathAndStatus(
                        item.path,
                        dst.absolutePath,
                        target.key,
                        ImageStatus.MOVED,
                        fileKey = "${dst.length()}:${dst.lastModified()}"
                    )
                    store.insertMoveHistory(
                        MoveHistory(
                            batchId = batchId,
                            fromPath = item.path,
                            toPath = dst.absolutePath,
                            bucketKey = target.key
                        )
                    )
                    moved++
                }
                FileMover.scanMediaBatch(app, scanPaths)
                store.reloadAll()
                if (moved > 0) {
                    showMessage("Settled $moved close calls") { undoBatch(batchId) }
                }
            }
        }
    }

    fun approveAllStaged() {
        launchFileOp {
            val staged = store.images.value.filter { it.status == ImageStatus.STAGED }
            if (staged.isEmpty()) return@launchFileOp
            val bucketMap = store.targetBuckets.value.associateBy { it.key }
            val batchId = UUID.randomUUID().toString().take(8)
            var count = 0
            val scanPaths = mutableListOf<String>()
            for (item in staged) {
                val bucket = bucketMap[item.proposedBucket] ?: bucketMap["needs_review"] ?: continue
                val src = File(item.path)
                if (!src.exists()) continue
                val destDir = File(bucket.targetPath)
                FileMover.ensureNoMedia(destDir, bucket.useNoMedia)
                val newStatus = if (bucket.key == "needs_review") ImageStatus.REVIEW else ImageStatus.MOVED
                if (src.parentFile?.canonicalPath == destDir.canonicalPath) {
                    store.updateImagePathAndStatus(item.path, src.absolutePath, bucket.key, newStatus)
                    store.markStagedHistoryUndoneForPath(item.path)
                    continue
                }
                val dst = runCatching { FileMover.moveFile(src, destDir, null) }.getOrNull() ?: continue
                scanPaths.add(src.absolutePath)
                if (!bucket.useNoMedia) scanPaths.add(dst.absolutePath)
                store.updateImagePathAndStatus(item.path, dst.absolutePath, bucket.key, newStatus)
                store.markStagedHistoryUndoneForPath(item.path)
                store.insertMoveHistory(
                    MoveHistory(batchId = batchId, fromPath = item.path, toPath = dst.absolutePath, bucketKey = bucket.key)
                )
                count++
            }
            FileMover.scanMediaBatch(app, scanPaths)
            store.reloadAll()
            if (count > 0) {
                showMessage("Moved $count staged images") { undoBatch(batchId) }
            }
        }
    }

    fun trashImages(items: List<IndexedImage>) {
        if (items.isEmpty()) return
        launchFileOp {
            val batchId = UUID.randomUUID().toString().take(8)
            var count = 0
            val scanPaths = mutableListOf<String>()
            for (item in items) {
                val src = File(item.path)
                if (!src.exists()) continue
                val dst = runCatching { FileMover.moveToTrash(src, null) }.getOrNull() ?: continue
                scanPaths.add(src.absolutePath)
                store.updateImagePathAndStatus(item.path, dst.absolutePath, item.bucketKey, ImageStatus.TRASHED)
                store.insertMoveHistory(
                    MoveHistory(batchId = batchId, fromPath = item.path, toPath = dst.absolutePath, bucketKey = "trash")
                )
                count++
            }
            FileMover.scanMediaBatch(app, scanPaths)
            store.reloadAll()
            if (count > 0) {
                showMessage("Moved $count to Trash") { undoBatch(batchId) }
            }
        }
    }

    fun restoreFromTrash(items: List<IndexedImage>) {
        if (items.isEmpty()) return
        launchFileOp {
            val bucketMap = store.targetBuckets.value.associateBy { it.key }
            val scanPaths = mutableListOf<String>()
            var count = 0
            for (item in items) {
                val bucket = bucketMap[item.proposedBucket] ?: bucketMap["needs_review"] ?: continue
                val src = File(item.path)
                if (!src.exists()) continue
                val dst = runCatching { FileMover.moveFile(src, File(bucket.targetPath), null) }.getOrNull() ?: continue
                scanPaths.add(src.absolutePath)
                if (!bucket.useNoMedia) scanPaths.add(dst.absolutePath)
                val status = if (bucket.key == "needs_review") ImageStatus.REVIEW else ImageStatus.MOVED
                store.updateImagePathAndStatus(item.path, dst.absolutePath, bucket.key, status)
                count++
            }
            FileMover.scanMediaBatch(app, scanPaths)
            store.reloadAll()
            if (count > 0) showMessage("Restored $count items")
        }
    }

    fun deletePermanently(items: List<IndexedImage>) {
        if (items.isEmpty()) return
        launchFileOp {
            var count = 0
            for (item in items) {
                val f = File(item.path)
                if (f.exists() && f.delete()) count++
                store.deleteIndexedImageByPath(item.path)
            }
            store.reloadAll()
            if (count > 0) showMessage("Deleted $count files permanently")
        }
    }

    fun undoBatch(batchId: String) {
        launchFileOp {
            val entries = store.moveHistory.value.filter { it.batchId == batchId && !it.undone }
            val buckets = store.targetBuckets.value
            var reverted = 0
            val scanPaths = mutableListOf<String>()
            for (e in entries) {
                when (val plan = resolveUndoPlan(e, buckets)) {
                    is UndoPlan.RevertStaged -> {
                        store.updateImageStagedState(plan.path, plan.bucketKey, plan.proposedBucket, plan.status)
                        store.deleteUserLabelByPath(e.toPath)
                        store.markHistoryUndone(e.id)
                        reverted++
                    }
                    is UndoPlan.MoveFileBack -> {
                        val current = File(plan.currentPath)
                        val origFile = File(plan.originalPath)
                        val origParent = origFile.parentFile ?: continue
                        if (!current.exists()) continue
                        if (plan.restoreTarget.useNoMedia) FileMover.ensureNoMedia(origParent, true)
                        val back = runCatching {
                            FileMover.moveFile(current, origParent, null, targetName = origFile.name)
                        }.getOrNull() ?: continue
                        scanPaths.add(current.absolutePath)
                        if (!plan.restoreTarget.useNoMedia) scanPaths.add(back.absolutePath)
                        store.updateImagePathAndStatus(
                            plan.currentPath, back.absolutePath, plan.restoreTarget.bucketKey, plan.restoreTarget.status,
                            fileKey = "${back.length()}:${back.lastModified()}"
                        )
                        store.deleteUserLabelByPath(plan.currentPath)
                        store.markHistoryUndone(e.id)
                        reverted++
                    }
                }
            }
            FileMover.scanMediaBatch(app, scanPaths)
            store.reloadAll()
            if (reverted > 0) showMessage("Reverted $reverted item(s)")
        }
    }

    fun exportTrainingPack() {
        viewModelScope.launch(Dispatchers.IO) {
            store.ensureInitialized()
            val labels = store.loadUserLabelsWithEmbeddings()
            if (labels.isEmpty()) {
                showMessage("No saved corrections yet")
                return@launch
            }
            val (jsonFile, _) = LabelExporter.exportTrainingPack(labels)
            store.markLabelsExported()
            showMessage("Exported ${labels.size} labels to ${jsonFile.parentFile?.name}/${jsonFile.name}")
        }
    }

    fun importModelUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = runCatching { LabelExporter.importModelFile(app, uri) }
            res.onSuccess { name ->
                refreshSystemHealth()
                showMessage("Loaded $name into Pictures/Kura/models")
            }.onFailure { err ->
                showMessage("Import failed: ${err.message}")
            }
        }
    }
}
