package com.kura.sorter.worker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.kura.sorter.KuraApplication
import com.kura.sorter.data.db.ImageStatus
import com.kura.sorter.data.db.IndexedImage
import com.kura.sorter.data.db.MoveHistory
import com.kura.sorter.data.db.formatTopTags
import com.kura.sorter.ml.OnnxImageClassifier
import com.kura.sorter.ml.PreprocessedImage
import com.kura.sorter.storage.FileMover
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class FolderWatchWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val SCAN_NOTIF_ID = 1001
        private val scanMutex = kotlinx.coroutines.sync.Mutex()
        private val stopRequested = AtomicBoolean(false)

        fun requestStop() {
            stopRequested.set(true)
        }
    }

    private fun shouldStop(): Boolean = isStopped || stopRequested.get()

    override suspend fun getForegroundInfo(): ForegroundInfo {
        ensureChannels()
        return createForegroundInfo("Preparing image scan...", 0, 0)
    }

    override suspend fun doWork(): Result {
        if (!scanMutex.tryLock()) return Result.success()
        stopRequested.set(false)
        return try {
            scan()
        } finally {
            stopRequested.set(false)
            scanMutex.unlock()
        }
    }

    private suspend fun scan(): Result {
        val app = applicationContext as KuraApplication
        val store = app.store
        store.ensureInitialized()
        val settings = store.settings.value

        if (!settings.watchEnabled && !inputData.getBoolean("manual", false)) {
            return Result.success()
        }
        if (!Environment.isExternalStorageManager()) {
            return Result.success()
        }

        val watched = store.watchedFolders.value.filter { it.enabled }
        val buckets = store.targetBuckets.value
        val bucketMap = buckets.associateBy { it.key }
        val kuraRoot = FileMover.kuraRoot().canonicalPath
        val existingMap = store.images.value.associateBy { it.path }
        val classifier = OnnxImageClassifier(applicationContext)
        val prefs = applicationContext.getSharedPreferences("kura_worker", Context.MODE_PRIVATE)
        val modelSig = classifier.modelSignature()
        val rescan = prefs.getString("model_signature", null) != modelSig
        val touched: Set<String> = if (rescan) {
            store.userLabels.value.mapTo(HashSet()) { it.filePath }.apply { store.moveHistory.value.mapTo(this) { it.toPath } }
        } else emptySet()
        val rescanPaths = HashSet<String>()

        val candidates = mutableListOf<Pair<String, File>>()
        val now = System.currentTimeMillis()

        for (wf in watched) {
            val dir = File(wf.path)
            if (!dir.exists() || !dir.isDirectory) continue
            if (dir.canonicalPath.let { it == kuraRoot || it.startsWith(kuraRoot + File.separator) }) continue
            val files = FileMover.collectImages(dir, wf.includeSubfolders, kuraRoot)
            for (f in files) {
                // Guard against half-written downloads
                if (now - f.lastModified() < 2_000L) continue
                val key = "${f.length()}:${f.lastModified()}"
                val prev = existingMap[f.absolutePath]
                if (prev != null && prev.fileKey == key && prev.status != ImageStatus.TRASHED) {
                    if (!rescan || prev.status != ImageStatus.STAGED || prev.path in touched) continue
                    rescanPaths.add(f.absolutePath)
                }
                candidates.add(wf.displayName to f)
            }
        }

        if (candidates.isEmpty()) {
            if (rescan) prefs.edit().putString("model_signature", modelSig).apply()
            if (settings.watchEnabled) WatchScheduler.scheduleContentTrigger(applicationContext)
            return Result.success()
        }

        if (!classifier.isVisionModelReady() || !classifier.isHeadModelReady()) {
            store.setScanning(false, "Drop vision_model.onnx into Pictures/Kura/models")
            if (settings.watchEnabled) WatchScheduler.scheduleContentTrigger(applicationContext)
            return Result.success()
        }

        if (shouldStop()) return Result.success()
        val batch = candidates

        ensureChannels()
        if (batch.size > 5) {
            runCatching { setForeground(createForegroundInfo("Scanning ${batch.size} images...", 0, batch.size)) }
        }

        store.setScanning(true, "Loading vision model...", 0, batch.size, 0L)
        val batchId = UUID.randomUUID().toString().take(8)
        var stagedCount = 0
        var movedCount = 0
        var baseSumMs = 0L
        var baseCount = 0
        var fallbackBaseSumMs = 0L
        var fallbackBaseCount = 0
        val recentCycleMs = ArrayDeque<Long>()
        val scanPaths = mutableListOf<String>()
        val powerManager = applicationContext.getSystemService(PowerManager::class.java)
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        val initialThermal = runCatching { powerManager?.currentThermalStatus }.getOrNull() ?: PowerManager.THERMAL_STATUS_NONE
        val thermalStatus = AtomicInteger(initialThermal)
        val thermalListener = PowerManager.OnThermalStatusChangedListener { status -> thermalStatus.set(status) }
        runCatching { powerManager?.addThermalStatusListener(Executor { it.run() }, thermalListener) }
        val initBattC = readBatteryTempC()
        store.setScanning(
            scanning = true,
            text = "Loading vision model...",
            done = 0,
            total = batch.size,
            msPerImage = 0L,
            batteryTempC = initBattC,
            thermalStatus = thermalStatus.get(),
            thermalPaused = false
        )

        try {
            classifier.open()
            val seeds = classifier.loadSeeds(store.loadUserLabelsWithEmbeddings())
            coroutineScope {
                val inputQueue = Channel<Pair<String, File>>(Channel.UNLIMITED)
                batch.forEach { inputQueue.trySend(it) }
                inputQueue.close()

                val decodedQueue = Channel<Pair<String, PreprocessedImage>>(capacity = 8)
                val activeDecoders = AtomicInteger(2)
                repeat(2) {
                    launch(Dispatchers.Default) {
                        try {
                            for ((srcLabel, file) in inputQueue) {
                                if (shouldStop()) break
                                val pre = runCatching { classifier.preprocess(file) }.getOrNull() ?: continue
                                decodedQueue.send(srcLabel to pre)
                            }
                        } finally {
                            if (activeDecoders.decrementAndGet() == 0) {
                                decodedQueue.close()
                            }
                        }
                    }
                }

                var idx = 0
                val loopStart = System.currentTimeMillis()
                var totalPausedMs = 0L
                var lastPublish = loopStart
                for ((srcLabel, pre) in decodedQueue) {
                    if (shouldStop()) {
                        inputQueue.cancel()
                        decodedQueue.cancel()
                        break
                    }
                    val file = pre.file
                    val liveSettings = store.settings.value
                    val (easeC, pauseC) = clampThermalThresholds(liveSettings.thermalEaseAtC, liveSettings.thermalPauseAtC)
                    val policy = ThermalPolicy(
                        easeAtC = easeC,
                        pauseAtC = pauseC
                    )
                    var battC = readBatteryTempC()
                    var tStatus = thermalStatus.get()
                    var pacing = decideThermalPacing(battC, tStatus, wasPaused = false, policy = policy)

                    if (pacing.shouldPause) {
                        val pauseStarted = System.currentTimeMillis()
                        var paused = true
                        while (paused && !shouldStop()) {
                            val curAvg = if (recentCycleMs.isNotEmpty()) recentCycleMs.sum() / recentCycleMs.size else 0L
                            val baseAvg = if (baseCount > 0) baseSumMs / baseCount else if (fallbackBaseCount > 0) fallbackBaseSumMs / fallbackBaseCount else 0L
                            val battLabel = if (battC.isNaN()) "--" else String.format(Locale.US, "%.1f", battC)
                            store.setScanning(
                                scanning = true,
                                text = "Paused to cool · ${battLabel}°C",
                                done = idx,
                                total = batch.size,
                                msPerImage = curAvg,
                                baseMsPerImage = baseAvg,
                                timeLeft = "paused",
                                batteryTempC = battC,
                                thermalStatus = tStatus,
                                thermalPaused = true
                            )
                            if (batch.size > 5) {
                                nm?.notify(SCAN_NOTIF_ID, buildScanNotification("Paused to cool (${battLabel}°C)", idx, batch.size))
                            }
                            var slept = 0L
                            while (slept < policy.pausePollMs && !shouldStop()) {
                                val step = minOf(1_000L, policy.pausePollMs - slept)
                                delay(step)
                                slept += step
                            }
                            if (shouldStop()) break
                            battC = readBatteryTempC()
                            tStatus = thermalStatus.get()
                            val refreshed = store.settings.value
                            val (refreshedEaseC, refreshedPauseC) = clampThermalThresholds(refreshed.thermalEaseAtC, refreshed.thermalPauseAtC)
                            val refreshedPolicy = ThermalPolicy(
                                easeAtC = refreshedEaseC,
                                pauseAtC = refreshedPauseC
                            )
                            pacing = decideThermalPacing(battC, tStatus, wasPaused = true, policy = refreshedPolicy)
                            paused = pacing.shouldPause
                        }
                        totalPausedMs += System.currentTimeMillis() - pauseStarted
                        if (shouldStop()) {
                            inputQueue.cancel()
                            decodedQueue.cancel()
                            break
                        }
                    }

                    val coolDown = thermalStatusBackoffMs(tStatus) + pacing.extraDelayMs
                    if (coolDown > 0L) delay(coolDown)
                    if (shouldStop()) {
                        inputQueue.cancel()
                        decodedQueue.cancel()
                        break
                    }

                    val tImg = System.currentTimeMillis()
                    val res = runCatching {
                        classifier.classifyPreprocessed(
                            pre = pre,
                            seeds = seeds,
                            confThreshold = liveSettings.confThreshold,
                            marginThreshold = liveSettings.marginThreshold,
                            ecchiGuardThreshold = liveSettings.ecchiGuardThreshold
                        )
                    }.getOrNull() ?: continue
                    if (shouldStop()) {
                        inputQueue.cancel()
                        decodedQueue.cancel()
                        break
                    }
                    val elapsed = System.currentTimeMillis() - tImg
                    idx++
                    if (coolDown == 0L && baseCount < 5) {
                        baseSumMs += elapsed
                        baseCount++
                    }
                    if (fallbackBaseCount < 3) {
                        fallbackBaseSumMs += elapsed
                        fallbackBaseCount++
                    }
                    val cycleMs = elapsed + coolDown
                    recentCycleMs.addLast(cycleMs)
                    if (recentCycleMs.size > 6) recentCycleMs.removeFirst()
                    val currentMsPerImg = recentCycleMs.sum() / recentCycleMs.size
                    val baseMsPerImg = if (baseCount > 0) baseSumMs / baseCount else if (fallbackBaseCount > 0) fallbackBaseSumMs / fallbackBaseCount else elapsed

                    val dec = res.decision
                    val battLog = if (battC.isNaN()) "n/a" else String.format(Locale.US, "%.1f", battC)
                    Log.i("KuraWorker", "Classified $idx/${batch.size} (${file.name}) -> ${dec.bucketKey} ${(dec.confidence * 100).toInt()}% in ${elapsed}ms · thermal=$tStatus batt=$battLog")
                    val activeWallMs = (System.currentTimeMillis() - loopStart - totalPausedMs).coerceAtLeast(1L)
                    val wallMsPerImage = activeWallMs / idx
                    val timeLeft = if (idx >= 3) timeLeftLabel((batch.size - idx) * wallMsPerImage) else ""
                    store.setScanning(
                        scanning = true,
                        text = "$idx/${batch.size} · ${currentMsPerImg}ms/img · ${classifier.activeBackend}",
                        done = idx,
                        total = batch.size,
                        msPerImage = currentMsPerImg,
                        baseMsPerImage = baseMsPerImg,
                        timeLeft = timeLeft,
                        batteryTempC = battC,
                        thermalStatus = tStatus,
                        thermalPaused = false
                    )
                    if (batch.size > 5 && (idx == 1 || idx % 3 == 0 || idx == batch.size)) {
                        val notifText = if (timeLeft.isEmpty()) "Classifying $idx/${batch.size}" else "Classifying $idx/${batch.size} · $timeLeft"
                        nm?.notify(SCAN_NOTIF_ID, buildScanNotification(notifText, idx, batch.size))
                    }
                    val key = "${file.length()}:${file.lastModified()}"
                    if (store.settings.value.dryRunMode || file.absolutePath in rescanPaths) {
                        store.upsertImage(
                            IndexedImage(
                                path = file.absolutePath,
                                fileKey = key,
                                sourceFolder = srcLabel,
                                bucketKey = dec.bucketKey,
                                proposedBucket = dec.bucketKey,
                                predClass = dec.predictedClass,
                                confidence = dec.confidence,
                                margin = dec.margin,
                                ecchiProb = dec.guardProb,
                                gateReason = dec.reason,
                                width = res.width,
                                height = res.height,
                                topTags = formatTopTags(dec.predictedClass, dec.confidence, dec.runnerUpClass, dec.runnerUpConfidence),
                                status = ImageStatus.STAGED,
                                embeddingFp16 = res.embeddingFp16
                            ),
                            publish = false
                        )
                        stagedCount++
                    } else {
                        val targetBucket = bucketMap[dec.bucketKey] ?: bucketMap["needs_review"]!!
                        val destDir = File(targetBucket.targetPath)
                        FileMover.ensureNoMedia(destDir, targetBucket.useNoMedia)
                        val movedFile = runCatching { FileMover.moveFile(file, destDir, context = null) }.getOrNull() ?: continue
                        scanPaths.add(file.absolutePath)
                        if (!targetBucket.useNoMedia) scanPaths.add(movedFile.absolutePath)
                        val newStatus = if (targetBucket.key == "needs_review") ImageStatus.REVIEW else ImageStatus.MOVED
                        if (existingMap.containsKey(file.absolutePath) && file.absolutePath != movedFile.absolutePath) {
                            store.deleteIndexedImageByPath(file.absolutePath)
                        }
                        store.upsertImage(
                            IndexedImage(
                                path = movedFile.absolutePath,
                                fileKey = "${movedFile.length()}:${movedFile.lastModified()}",
                                sourceFolder = srcLabel,
                                bucketKey = targetBucket.key,
                                proposedBucket = targetBucket.key,
                                predClass = dec.predictedClass,
                                confidence = dec.confidence,
                                margin = dec.margin,
                                ecchiProb = dec.guardProb,
                                gateReason = dec.reason,
                                width = res.width,
                                height = res.height,
                                topTags = formatTopTags(dec.predictedClass, dec.confidence, dec.runnerUpClass, dec.runnerUpConfidence),
                                status = newStatus,
                                embeddingFp16 = res.embeddingFp16
                            ),
                            publish = false
                        )
                        store.insertMoveHistory(
                            MoveHistory(
                                batchId = batchId,
                                fromPath = file.absolutePath,
                                toPath = movedFile.absolutePath,
                                bucketKey = targetBucket.key
                            )
                        )
                        movedCount++
                    }
                    val tick = System.currentTimeMillis()
                    if (tick - lastPublish >= 1_000L) {
                        store.publishPendingImages()
                        lastPublish = tick
                    }
                }
            }
            if (rescan && !shouldStop()) prefs.edit().putString("model_signature", modelSig).apply()
        } finally {
            classifier.close()
            FileMover.scanMediaBatch(applicationContext, scanPaths)
            val scanEndMs = System.currentTimeMillis()
            for (wf in watched) store.updateWatchedScanTime(wf.id, scanEndMs, reload = false)
            store.reloadAll()
            runCatching { powerManager?.removeThermalStatusListener(thermalListener) }
            runCatching { nm?.cancel(SCAN_NOTIF_ID) }
            store.setScanning(false, "Idle", 0, 0, 0L)
            if (store.settings.value.watchEnabled) {
                WatchScheduler.scheduleContentTrigger(applicationContext)
            }
        }
        return Result.success()
    }

    private fun readBatteryTempC(): Float {
        val intent = runCatching {
            applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        return if (tenths == Int.MIN_VALUE) Float.NaN else tenths / 10f
    }

    private fun timeLeftLabel(ms: Long): String {
        if (ms < 60_000L) return "<1 min left"
        val totalMin = (ms + 59_999L) / 60_000L
        val h = totalMin / 60
        val m = totalMin % 60
        return if (h == 0L) "~$m min left" else "~${h} h ${m} min left"
    }

    private fun ensureChannels() {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("kura_scan", "Background Scanning", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel("kura_summary", "Sort Summary", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun buildScanNotification(text: String, done: Int, total: Int): Notification {
        if (Build.VERSION.SDK_INT >= 36 && total > 0) {
            val style = Notification.ProgressStyle()
                .setProgress(done.coerceIn(0, total))
                .addProgressSegment(Notification.ProgressStyle.Segment(total))
            val builder = Notification.Builder(applicationContext, "kura_scan")
                .setContentTitle("Kura Auto-Watch")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setOngoing(true)
                .setStyle(style)
            if (Build.VERSION.SDK_INT >= 37) builder.setRequestPromotedOngoing(true)
            return builder.build()
        }
        return NotificationCompat.Builder(applicationContext, "kura_scan")
            .setContentTitle("Kura Auto-Watch")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .setProgress(total, done, total <= 0)
            .build()
    }

    private fun createForegroundInfo(text: String, done: Int, total: Int): ForegroundInfo =
        ForegroundInfo(SCAN_NOTIF_ID, buildScanNotification(text, done, total), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    private fun postSummaryNotification(staged: Int, moved: Int) {
        val msg = if (staged > 0) "$staged new images staged for approval" else "Sorted $moved images automatically"
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        val notif = NotificationCompat.Builder(applicationContext, "kura_summary")
            .setContentTitle("Kura")
            .setContentText(msg)
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setAutoCancel(true)
            .build()
        nm.notify(1002, notif)
    }
}
