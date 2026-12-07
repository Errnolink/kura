package com.kura.sorter.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Environment
import com.kura.sorter.worker.clampThermalThresholds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.time.LocalDate

class KuraStore(context: Context) : SQLiteOpenHelper(context, "kura.db", null, 1) {

    private val appContext = context.applicationContext
    private val prefs by lazy { appContext.getSharedPreferences("kura_prefs", Context.MODE_PRIVATE) }
    private val initLock = Any()
    private val settingsLock = Any()

    @Volatile
    private var initialized = false

    @Volatile
    private var settingsLoaded = false

    private val _watchedFolders = MutableStateFlow<List<WatchedFolder>>(emptyList())
    val watchedFolders: StateFlow<List<WatchedFolder>> = _watchedFolders.asStateFlow()

    private val _targetBuckets = MutableStateFlow<List<TargetBucket>>(emptyList())
    val targetBuckets: StateFlow<List<TargetBucket>> = _targetBuckets.asStateFlow()

    private val _images = MutableStateFlow<List<IndexedImage>>(emptyList())
    val images: StateFlow<List<IndexedImage>> = _images.asStateFlow()
    private val pendingImages = LinkedHashMap<String, IndexedImage>()

    private val _userLabels = MutableStateFlow<List<UserLabel>>(emptyList())
    val userLabels: StateFlow<List<UserLabel>> = _userLabels.asStateFlow()

    private val _moveHistory = MutableStateFlow<List<MoveHistory>>(emptyList())
    val moveHistory: StateFlow<List<MoveHistory>> = _moveHistory.asStateFlow()

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun ensureSettingsLoaded() {
        if (settingsLoaded) return
        synchronized(settingsLock) {
            if (settingsLoaded) return
            val loaded = loadSettings()
            val cur = _settings.value
            _settings.value = loaded.copy(
                isScanning = cur.isScanning,
                scanStatusText = cur.scanStatusText,
                scanDone = cur.scanDone,
                scanTotal = cur.scanTotal,
                scanMsPerImage = cur.scanMsPerImage,
                scanTimeLeft = cur.scanTimeLeft
            )
            settingsLoaded = true
        }
    }

    fun ensureInitialized() {
        if (initialized) return
        synchronized(initLock) {
            if (initialized) return
            ensureSettingsLoaded()
            ensureDefaults()
            reloadAll()
            initialized = true
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE watched_folders (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                path TEXT UNIQUE NOT NULL,
                display_name TEXT NOT NULL,
                enabled INTEGER NOT NULL,
                include_subfolders INTEGER NOT NULL,
                last_scanned_at INTEGER NOT NULL
            )
        """)
        db.execSQL("""
            CREATE TABLE target_buckets (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                bucket_key TEXT UNIQUE NOT NULL,
                display_name TEXT NOT NULL,
                target_path TEXT NOT NULL,
                is_locked INTEGER NOT NULL,
                use_nomedia INTEGER NOT NULL,
                is_system INTEGER NOT NULL,
                sort_order INTEGER NOT NULL
            )
        """)
        db.execSQL("""
            CREATE TABLE indexed_images (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                path TEXT UNIQUE NOT NULL,
                file_key TEXT NOT NULL,
                source_folder TEXT NOT NULL,
                bucket_key TEXT NOT NULL,
                proposed_bucket TEXT NOT NULL,
                pred_class TEXT NOT NULL,
                confidence REAL NOT NULL,
                margin REAL NOT NULL,
                ecchi_prob REAL NOT NULL,
                gate_reason TEXT NOT NULL,
                width INTEGER NOT NULL,
                height INTEGER NOT NULL,
                top_tags TEXT NOT NULL,
                status TEXT NOT NULL,
                embedding_fp16 BLOB,
                updated_at INTEGER NOT NULL
            )
        """)
        db.execSQL("""
            CREATE TABLE user_labels (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                file_path TEXT UNIQUE NOT NULL,
                source_folder TEXT NOT NULL,
                predicted_bucket TEXT NOT NULL,
                true_label TEXT NOT NULL,
                embedding_fp16 BLOB,
                created_at INTEGER NOT NULL,
                exported INTEGER NOT NULL
            )
        """)
        db.execSQL("""
            CREATE TABLE move_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                batch_id TEXT NOT NULL,
                from_path TEXT NOT NULL,
                to_path TEXT NOT NULL,
                bucket_key TEXT NOT NULL,
                moved_at INTEGER NOT NULL,
                undone INTEGER NOT NULL
            )
        """)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private fun kuraRootDir(): File {
        val pics = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        return File(pics, "Kura")
    }

    private fun ensureDefaults() {
        val db = writableDatabase
        val root = kuraRootDir()
        val existingBuckets = db.rawQuery("SELECT COUNT(*) FROM target_buckets", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
        if (existingBuckets == 0) {
            val defaults = listOf(
                TargetBucket(key = "wallpapers", displayName = "Wallpapers", targetPath = File(root, "Wallpapers").absolutePath, isLocked = false, useNoMedia = false, isSystem = true, sortOrder = 0),
                TargetBucket(key = "artworks", displayName = "Artworks", targetPath = File(root, "Artworks").absolutePath, isLocked = false, useNoMedia = false, isSystem = true, sortOrder = 1),
                TargetBucket(key = "ecchi", displayName = "Private", targetPath = File(root, "Private").absolutePath, isLocked = true, useNoMedia = true, isSystem = true, sortOrder = 2),
                TargetBucket(key = "needs_review", displayName = "Needs Review", targetPath = File(root, "Needs Review").absolutePath, isLocked = false, useNoMedia = false, isSystem = true, sortOrder = 3)
            )
            defaults.forEach { b ->
                val cv = ContentValues().apply {
                    put("bucket_key", b.key)
                    put("display_name", b.displayName)
                    put("target_path", b.targetPath)
                    put("is_locked", if (b.isLocked) 1 else 0)
                    put("use_nomedia", if (b.useNoMedia) 1 else 0)
                    put("is_system", if (b.isSystem) 1 else 0)
                    put("sort_order", b.sortOrder)
                }
                db.insertWithOnConflict("target_buckets", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            }
        }

        val existingWatched = db.rawQuery("SELECT COUNT(*) FROM watched_folders", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
        if (existingWatched == 0 && !prefs.getBoolean("seeded_watched", false)) {
            val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val suggested = listOf(
                WatchedFolder(path = dl.absolutePath, displayName = "Download", enabled = true)
            )
            suggested.forEach { wf ->
                val cv = ContentValues().apply {
                    put("path", wf.path)
                    put("display_name", wf.displayName)
                    put("enabled", 1)
                    put("include_subfolders", 0)
                    put("last_scanned_at", 0L)
                }
                db.insertWithOnConflict("watched_folders", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            }
            prefs.edit().putBoolean("seeded_watched", true).apply()
        }
    }

    @Synchronized
    fun reloadAll() {
        pendingImages.clear()
        val db = readableDatabase
        _watchedFolders.value = buildList {
            db.rawQuery("SELECT id, path, display_name, enabled, include_subfolders, last_scanned_at FROM watched_folders ORDER BY id ASC", null).use { c ->
                while (c.moveToNext()) {
                    add(WatchedFolder(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3) == 1, c.getInt(4) == 1, c.getLong(5)))
                }
            }
        }
        _targetBuckets.value = buildList {
            db.rawQuery("SELECT id, bucket_key, display_name, target_path, is_locked, use_nomedia, is_system, sort_order FROM target_buckets ORDER BY sort_order ASC, id ASC", null).use { c ->
                while (c.moveToNext()) {
                    add(TargetBucket(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getInt(4) == 1, c.getInt(5) == 1, c.getInt(6) == 1, c.getInt(7)))
                }
            }
        }
        _images.value = buildList {
            db.rawQuery("SELECT id, path, file_key, source_folder, bucket_key, proposed_bucket, pred_class, confidence, margin, ecchi_prob, gate_reason, width, height, top_tags, status, updated_at FROM indexed_images ORDER BY updated_at DESC", null).use { c ->
                while (c.moveToNext()) {
                    add(
                        IndexedImage(
                            id = c.getLong(0), path = c.getString(1), fileKey = c.getString(2),
                            sourceFolder = c.getString(3), bucketKey = c.getString(4), proposedBucket = c.getString(5),
                            predClass = c.getString(6), confidence = c.getFloat(7), margin = c.getFloat(8),
                            ecchiProb = c.getFloat(9), gateReason = c.getString(10), width = c.getInt(11),
                            height = c.getInt(12), topTags = c.getString(13),
                            status = ImageStatus.valueOf(c.getString(14)),
                            embeddingFp16 = null, updatedAt = c.getLong(15)
                        )
                    )
                }
            }
        }
        _userLabels.value = buildList {
            db.rawQuery("SELECT id, file_path, source_folder, predicted_bucket, true_label, created_at, exported FROM user_labels ORDER BY created_at DESC", null).use { c ->
                while (c.moveToNext()) {
                    add(UserLabel(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), null, c.getLong(5), c.getInt(6) == 1))
                }
            }
        }
        _moveHistory.value = buildList {
            db.rawQuery("SELECT id, batch_id, from_path, to_path, bucket_key, moved_at, undone FROM move_history WHERE undone = 0 ORDER BY moved_at DESC LIMIT 5000", null).use { c ->
                while (c.moveToNext()) {
                    add(MoveHistory(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getLong(5), c.getInt(6) == 1))
                }
            }
        }
    }

    private fun loadTodayPeakTemp(): Float {
        val today = LocalDate.now().toEpochDay()
        val storedDay = prefs.getLong("thermal_peak_day", Long.MIN_VALUE)
        if (storedDay != today) return Float.NaN
        return prefs.getFloat("thermal_peak_c", Float.NaN)
    }

    private fun updateTodayPeakTemp(tempC: Float): Float {
        val today = LocalDate.now().toEpochDay()
        val storedDay = prefs.getLong("thermal_peak_day", Long.MIN_VALUE)
        val current = if (storedDay == today) prefs.getFloat("thermal_peak_c", Float.NaN) else Float.NaN
        if (tempC.isNaN() || tempC <= 0f) return current
        val next = if (current.isNaN() || tempC > current) tempC else current
        if (storedDay != today || current.isNaN() || next > current) {
            prefs.edit()
                .putLong("thermal_peak_day", today)
                .putFloat("thermal_peak_c", next)
                .apply()
        }
        return next
    }

    private fun loadSettings(): AppSettings {
        val (easeC, pauseC) = clampThermalThresholds(
            prefs.getFloat("thermal_ease_at_c", 40f),
            prefs.getFloat("thermal_pause_at_c", 45f)
        )
        return AppSettings(
            uiVariant = UiVariant.fromPref(prefs.getString("ui_variant", null)),
            scanButtonStyle = ScanButtonStyle.fromPref(prefs.getString("scan_button_style", null)),
            watchEnabled = prefs.getBoolean("watch_enabled", true),
            dryRunMode = prefs.getBoolean("dry_run", true),
            confThreshold = prefs.getFloat("conf_threshold", 0.45f),
            marginThreshold = prefs.getFloat("margin_threshold", 0.10f),
            ecchiGuardThreshold = prefs.getFloat("ecchi_guard", 0.22f),
            lockEcchi = prefs.getBoolean("lock_ecchi", true),
            thermalEaseAtC = easeC,
            thermalPauseAtC = pauseC,
            scanPeakTempC = loadTodayPeakTemp()
        )
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = synchronized(settingsLock) {
            ensureSettingsLoaded()
            val raw = transform(_settings.value)
            val (easeC, pauseC) = clampThermalThresholds(raw.thermalEaseAtC, raw.thermalPauseAtC)
            val updated = raw.copy(thermalEaseAtC = easeC, thermalPauseAtC = pauseC)
            _settings.value = updated
            updated
        }
        prefs.edit()
            .putString("ui_variant", next.uiVariant.name.lowercase())
            .putString("scan_button_style", next.scanButtonStyle.name.lowercase())
            .putBoolean("watch_enabled", next.watchEnabled)
            .putBoolean("dry_run", next.dryRunMode)
            .putFloat("conf_threshold", next.confThreshold)
            .putFloat("margin_threshold", next.marginThreshold)
            .putFloat("ecchi_guard", next.ecchiGuardThreshold)
            .putBoolean("lock_ecchi", next.lockEcchi)
            .putFloat("thermal_ease_at_c", next.thermalEaseAtC)
            .putFloat("thermal_pause_at_c", next.thermalPauseAtC)
            .apply()
    }

    fun setScanning(
        scanning: Boolean,
        text: String,
        done: Int = 0,
        total: Int = 0,
        msPerImage: Long = 0L,
        timeLeft: String = "",
        baseMsPerImage: Long = 0L,
        batteryTempC: Float = Float.NaN,
        thermalStatus: Int = 0,
        thermalPaused: Boolean = false
    ) {
        val peak = updateTodayPeakTemp(batteryTempC)
        synchronized(settingsLock) {
            _settings.value = _settings.value.copy(
                isScanning = scanning,
                scanStatusText = text,
                scanDone = done,
                scanTotal = total,
                scanMsPerImage = msPerImage,
                scanBaseMsPerImage = baseMsPerImage,
                scanTimeLeft = timeLeft,
                scanBatteryTempC = batteryTempC,
                scanThermalStatus = thermalStatus,
                scanThermalPaused = thermalPaused,
                scanPeakTempC = peak
            )
        }
    }

    fun addWatchedFolder(path: String, displayName: String, includeSubfolders: Boolean = false) {
        val cv = ContentValues().apply {
            put("path", path)
            put("display_name", displayName)
            put("enabled", 1)
            put("include_subfolders", if (includeSubfolders) 1 else 0)
            put("last_scanned_at", 0L)
        }
        writableDatabase.insertWithOnConflict("watched_folders", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        reloadAll()
    }

    fun toggleWatchedFolder(id: Long, enabled: Boolean) {
        val cv = ContentValues().apply { put("enabled", if (enabled) 1 else 0) }
        writableDatabase.update("watched_folders", cv, "id = ?", arrayOf(id.toString()))
        reloadAll()
    }

    fun toggleWatchedSubfolders(id: Long, include: Boolean) {
        val cv = ContentValues().apply { put("include_subfolders", if (include) 1 else 0) }
        writableDatabase.update("watched_folders", cv, "id = ?", arrayOf(id.toString()))
        reloadAll()
    }

    fun removeWatchedFolder(id: Long) {
        writableDatabase.delete("watched_folders", "id = ?", arrayOf(id.toString()))
        reloadAll()
    }

    fun updateWatchedScanTime(id: Long, timeMs: Long, reload: Boolean = true) {
        val cv = ContentValues().apply { put("last_scanned_at", timeMs) }
        writableDatabase.update("watched_folders", cv, "id = ?", arrayOf(id.toString()))
        if (reload) reloadAll()
    }

    fun addCustomBucket(displayName: String, lock: Boolean = false, useNoMedia: Boolean = false): TargetBucket {
        val cleanKey = displayName.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "custom_${System.currentTimeMillis()}" }
        val targetPath = File(kuraRootDir(), displayName.trim()).absolutePath
        val nextOrder = (_targetBuckets.value.maxOfOrNull { it.sortOrder } ?: 3) + 1
        val cv = ContentValues().apply {
            put("bucket_key", cleanKey)
            put("display_name", displayName.trim())
            put("target_path", targetPath)
            put("is_locked", if (lock) 1 else 0)
            put("use_nomedia", if (useNoMedia) 1 else 0)
            put("is_system", 0)
            put("sort_order", nextOrder)
        }
        writableDatabase.insertWithOnConflict("target_buckets", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        reloadAll()
        return _targetBuckets.value.first { it.key == cleanKey }
    }

    fun updateBucketPrivacy(bucketKey: String, isLocked: Boolean, useNoMedia: Boolean) {
        val cv = ContentValues().apply {
            put("is_locked", if (isLocked) 1 else 0)
            put("use_nomedia", if (useNoMedia) 1 else 0)
        }
        writableDatabase.update("target_buckets", cv, "bucket_key = ?", arrayOf(bucketKey))
        reloadAll()
    }

    fun upsertImage(img: IndexedImage, publish: Boolean = true) {
        val cv = ContentValues().apply {
            put("path", img.path)
            put("file_key", img.fileKey)
            put("source_folder", img.sourceFolder)
            put("bucket_key", img.bucketKey)
            put("proposed_bucket", img.proposedBucket)
            put("pred_class", img.predClass)
            put("confidence", img.confidence)
            put("margin", img.margin)
            put("ecchi_prob", img.ecchiProb)
            put("gate_reason", img.gateReason)
            put("width", img.width)
            put("height", img.height)
            put("top_tags", img.topTags)
            put("status", img.status.name)
            put("embedding_fp16", img.embeddingFp16)
            put("updated_at", img.updatedAt)
        }
        writableDatabase.insertWithOnConflict("indexed_images", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        synchronized(this) {
            pendingImages[img.path] = if (img.embeddingFp16 != null) img.copy(embeddingFp16 = null) else img
        }
        if (publish) publishPendingImages()
    }

    @Synchronized
    fun publishPendingImages() {
        if (pendingImages.isEmpty()) return
        val updated = _images.value.map { pendingImages.remove(it.path) ?: it }
        _images.value = pendingImages.values.reversed() + updated
        pendingImages.clear()
    }

    fun getImageEmbedding(path: String): ByteArray? =
        readableDatabase.rawQuery("SELECT embedding_fp16 FROM indexed_images WHERE path = ?", arrayOf(path)).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getBlob(0) else null
        }

    fun loadImageEmbeddings(): Map<String, ByteArray> = buildMap {
        readableDatabase.rawQuery("SELECT path, embedding_fp16 FROM indexed_images WHERE status != 'TRASHED' AND embedding_fp16 IS NOT NULL", null).use { c ->
            while (c.moveToNext()) put(c.getString(0), c.getBlob(1))
        }
    }

    fun loadUserLabelsWithEmbeddings(): List<UserLabel> = buildList {
        readableDatabase.rawQuery("SELECT id, file_path, source_folder, predicted_bucket, true_label, embedding_fp16, created_at, exported FROM user_labels ORDER BY created_at DESC", null).use { c ->
            while (c.moveToNext()) {
                add(UserLabel(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getBlob(5), c.getLong(6), c.getInt(7) == 1))
            }
        }
    }

    fun updateImageProposedBucket(path: String, bucketKey: String) {
        val cv = ContentValues().apply {
            put("bucket_key", bucketKey)
            put("proposed_bucket", bucketKey)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update("indexed_images", cv, "path = ?", arrayOf(path))
    }

    fun updateImageStagedState(
        path: String,
        bucketKey: String,
        proposedBucket: String,
        status: ImageStatus
    ) {
        val cv = ContentValues().apply {
            put("bucket_key", bucketKey)
            put("proposed_bucket", proposedBucket)
            put("status", status.name)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update("indexed_images", cv, "path = ?", arrayOf(path))
    }

    fun settleStagedImage(path: String, bucketKey: String, gateReason: String) {
        val cv = ContentValues().apply {
            put("bucket_key", bucketKey)
            put("proposed_bucket", bucketKey)
            put("gate_reason", gateReason)
            put("status", ImageStatus.STAGED.name)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update("indexed_images", cv, "path = ?", arrayOf(path))
    }

    fun updateImagePathAndStatus(oldPath: String, newPath: String, bucketKey: String, status: ImageStatus, fileKey: String? = null) {
        val cv = ContentValues().apply {
            put("path", newPath)
            put("bucket_key", bucketKey)
            put("proposed_bucket", bucketKey)
            put("status", status.name)
            put("updated_at", System.currentTimeMillis())
            if (fileKey != null) put("file_key", fileKey)
        }
        writableDatabase.update("indexed_images", cv, "path = ?", arrayOf(oldPath))
    }

    fun deleteUserLabelByPath(path: String) {
        writableDatabase.delete("user_labels", "file_path = ?", arrayOf(path))
    }

    fun deleteIndexedImageByPath(path: String) {
        writableDatabase.delete("indexed_images", "path = ?", arrayOf(path))
    }

    fun upsertUserLabel(label: UserLabel) {
        val cv = ContentValues().apply {
            put("file_path", label.filePath)
            put("source_folder", label.sourceFolder)
            put("predicted_bucket", label.predictedBucket)
            put("true_label", label.trueLabel)
            put("embedding_fp16", label.embeddingFp16)
            put("created_at", label.createdAt)
            put("exported", if (label.exported) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("user_labels", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun markLabelsExported() {
        val cv = ContentValues().apply { put("exported", 1) }
        writableDatabase.update("user_labels", cv, null, null)
        reloadAll()
    }

    fun insertMoveHistory(entry: MoveHistory) {
        val cv = ContentValues().apply {
            put("batch_id", entry.batchId)
            put("from_path", entry.fromPath)
            put("to_path", entry.toPath)
            put("bucket_key", entry.bucketKey)
            put("moved_at", entry.movedAt)
            put("undone", if (entry.undone) 1 else 0)
        }
        writableDatabase.insert("move_history", null, cv)
    }

    fun markHistoryUndone(id: Long) {
        val cv = ContentValues().apply { put("undone", 1) }
        writableDatabase.update("move_history", cv, "id = ?", arrayOf(id.toString()))
    }

    fun markStagedHistoryUndoneForPath(path: String) {
        val cv = ContentValues().apply { put("undone", 1) }
        writableDatabase.update(
            "move_history",
            cv,
            "undone = 0 AND to_path = ? AND from_path LIKE ?",
            arrayOf(path, "$STAGED_UNDO_PREFIX%")
        )
    }
}
