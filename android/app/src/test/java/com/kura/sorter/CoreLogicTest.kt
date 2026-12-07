package com.kura.sorter

import com.kura.sorter.data.db.ImageStatus
import com.kura.sorter.data.db.IndexedImage
import com.kura.sorter.data.db.MoveHistory
import com.kura.sorter.data.db.TargetBucket
import com.kura.sorter.data.db.UserLabel
import com.kura.sorter.data.db.formatTopTags
import com.kura.sorter.data.db.isHiddenThumb
import com.kura.sorter.data.db.parseTopTags
import com.kura.sorter.data.db.secondGuess
import com.kura.sorter.data.db.secondGuessConfidence
import com.kura.sorter.ml.AmbiguityGate
import com.kura.sorter.ml.KnnMemory
import com.kura.sorter.ml.KnnSeed
import com.kura.sorter.ml.ModelManifest
import com.kura.sorter.ml.computeSettlePreview
import com.kura.sorter.ml.formatSettleSplit
import com.kura.sorter.storage.FileMover
import com.kura.sorter.storage.LabelExporter
import com.kura.sorter.ui.MoveExecutionMode
import com.kura.sorter.ui.UndoPlan
import com.kura.sorter.ui.UndoRestoreTarget
import com.kura.sorter.ui.decideMoveExecutionMode
import com.kura.sorter.ui.encodeStagedUndoFrom
import com.kura.sorter.ui.resolveUndoPlan
import com.kura.sorter.ui.resolveUndoRestoreTarget
import com.kura.sorter.ui.selectMissingPathsToPrune
import com.kura.sorter.ui.activity.groupBatchesByDate
import com.kura.sorter.ui.activity.orderedStagedKeys
import com.kura.sorter.ui.library.SourceCounts
import com.kura.sorter.ui.library.countBySource
import com.kura.sorter.ui.library.sourceProgress
import com.kura.sorter.ui.review.DeckReleaseAction
import com.kura.sorter.ui.review.decideDeckRelease
import com.kura.sorter.ui.review.settleActionLabel
import com.kura.sorter.worker.THERMAL_STATUS_SEVERE
import com.kura.sorter.worker.ThermalMode
import com.kura.sorter.worker.ThermalPolicy
import com.kura.sorter.worker.adjustEaseThreshold
import com.kura.sorter.worker.adjustPauseThreshold
import com.kura.sorter.worker.clampThermalThresholds
import com.kura.sorter.worker.decideThermalPacing
import com.kura.sorter.worker.thermalStatusBackoffMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.io.path.createTempDirectory

class CoreLogicTest {

    @Test
    fun ambiguityGate_blocksPotentialEcchiLeak() {
        val classes = listOf("wallpapers", "artworks", "ecchi", "memes", "others")
        val probs = floatArrayOf(0.54f, 0.16f, 0.24f, 0.04f, 0.02f)
        val decision = AmbiguityGate.route(probs, classes, guardThreshold = 0.22f)
        assertEquals("needs_review", decision.bucketKey)
        assertTrue(decision.reason.startsWith("ecchi_guard"))
    }

    @Test
    fun ambiguityGate_routesCleanWallpaperAndMemesCorrectly() {
        val classes = listOf("wallpapers", "artworks", "ecchi", "memes", "others")
        val wallProbs = floatArrayOf(0.82f, 0.12f, 0.03f, 0.02f, 0.01f)
        assertEquals("wallpapers", AmbiguityGate.route(wallProbs, classes).bucketKey)

        val memeProbs = floatArrayOf(0.05f, 0.10f, 0.02f, 0.78f, 0.05f)
        assertEquals("needs_review", AmbiguityGate.route(memeProbs, classes).bucketKey)
    }

    @Test
    fun knnMemory_fp16AndBinarySeedsAndCustomBucketBlend() {
        val vec = KnnMemory.normalizeL2(FloatArray(8) { if (it == 0) 1f else 0f })
        val encoded = KnnMemory.encodeFp16(vec)
        val decoded = KnnMemory.decodeFp16(encoded, 8)
        assertEquals(1.0f, decoded[0], 1e-3f)

        // Binary KURA seed format
        val buf = ByteBuffer.allocate(16 + 1 + 8 * 2).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("KURA".toByteArray())
        buf.putInt(1)
        buf.putInt(1)
        buf.putInt(8)
        buf.put(2.toByte())
        buf.put(encoded)
        val parsed = KnnMemory.parseSeedsBinary(ByteArrayInputStream(buf.array()), listOf("wallpapers", "artworks", "ecchi"))
        assertEquals(1, parsed.size)
        assertEquals("ecchi", parsed[0].label)

        // Custom user bucket dynamically added via k-NN
        val customSeed = KnnSeed("cosplay", vec)
        val (outClasses, outProbs) = KnnMemory.blend(
            headProbs = floatArrayOf(0.2f, 0.6f, 0.1f, 0.05f, 0.05f),
            headClasses = listOf("wallpapers", "artworks", "ecchi", "memes", "others"),
            queryEmbedding = vec,
            seeds = listOf(customSeed, customSeed, customSeed),
            lambda = 0.5f
        )
        assertTrue("cosplay" in outClasses)
        assertTrue(outProbs[outClasses.indexOf("cosplay")] > 0.4f)
    }

    @Test
    fun fileMover_collisionSuffixing() {
        val dir = createTempDirectory("kura_test").toFile()
        try {
            File(dir, "art.jpg").writeText("1")
            val next = FileMover.uniqueTargetFile(dir, "art.jpg")
            assertEquals("art_1.jpg", next.name)
            next.writeText("2")
            val next2 = FileMover.uniqueTargetFile(dir, "art.jpg")
            assertEquals("art_2.jpg", next2.name)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun undoBatch_restoresOriginalBucketStatusAndFilename() {
        val root = createTempDirectory("kura_undo_test").toFile()
        try {
            val wallDir = File(root, "Wallpapers").apply { mkdirs() }
            val ecchiDir = File(root, "Ecchi").apply { mkdirs() }
            val reviewDir = File(root, "Needs Review").apply { mkdirs() }
            val inboxDir = File(root, "Inbox").apply { mkdirs() }
            val buckets = listOf(
                TargetBucket(key = "wallpapers", displayName = "Wallpapers", targetPath = wallDir.absolutePath, isLocked = false, useNoMedia = false),
                TargetBucket(key = "ecchi", displayName = "Ecchi", targetPath = ecchiDir.absolutePath, isLocked = true, useNoMedia = true),
                TargetBucket(key = "needs_review", displayName = "Needs Review", targetPath = reviewDir.absolutePath, isLocked = false, useNoMedia = false)
            )

            assertEquals(
                UndoRestoreTarget("wallpapers", ImageStatus.MOVED, false),
                resolveUndoRestoreTarget(File(wallDir, "a.jpg").absolutePath, buckets)
            )
            assertEquals(
                UndoRestoreTarget("ecchi", ImageStatus.MOVED, true),
                resolveUndoRestoreTarget(File(ecchiDir, "b.jpg").absolutePath, buckets)
            )
            assertEquals(
                UndoRestoreTarget("needs_review", ImageStatus.REVIEW, false),
                resolveUndoRestoreTarget(File(reviewDir, "c.jpg").absolutePath, buckets)
            )
            assertEquals(
                UndoRestoreTarget("needs_review", ImageStatus.REVIEW, false),
                resolveUndoRestoreTarget(File(inboxDir, "d.jpg").absolutePath, buckets)
            )

            val trashDir = File(root, ".Trash").apply { mkdirs() }
            val renamedInTrash = File(trashDir, "art_1.jpg").apply { writeText("img") }
            val restored = FileMover.moveFile(renamedInTrash, wallDir, null, targetName = "art.jpg")
            assertEquals("art.jpg", restored.name)
            assertTrue(restored.exists())
            assertFalse(renamedInTrash.exists())

            val collidingInTrash = File(trashDir, "art_2.jpg").apply { writeText("img2") }
            val restoredCollision = FileMover.moveFile(collidingInTrash, wallDir, null, targetName = "art.jpg")
            assertEquals("art_1.jpg", restoredCollision.name)
            assertTrue(restoredCollision.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun manifestAndLabelExporter_roundtrip() {
        val raw = """{"schema_version":1,"name":"Custom","classes":["a","b","ecchi"]}"""
        val parsed = ModelManifest.parse(raw)
        assertEquals("Custom", parsed.name)
        assertEquals(3, parsed.classes.size)

        val json = LabelExporter.serializeLabelsJson(
            listOf(UserLabel(filePath = "/sdcard/a.jpg", sourceFolder = "Inbox", predictedBucket = "artworks", trueLabel = "wallpapers"))
        )
        assertTrue(json.contains("\"true_label\": \"wallpapers\""))
    }

    @Test
    fun watchingPills_sourceCountingAndProgressAcrossDryRunAndLive() {
        fun sample(path: String, source: String, status: ImageStatus) = IndexedImage(
            path = path,
            fileKey = "1:1",
            sourceFolder = source,
            bucketKey = "artworks",
            proposedBucket = "artworks",
            predClass = "artworks",
            confidence = 0.9f,
            margin = 0.5f,
            ecchiProb = 0.01f,
            gateReason = "calibrated",
            width = 100,
            height = 100,
            topTags = "artworks",
            status = status
        )

        val images = listOf(
            sample("/a/1.jpg", "Inbox", ImageStatus.STAGED),
            sample("/a/2.jpg", "Inbox", ImageStatus.STAGED),
            sample("/b/1.jpg", "Saved", ImageStatus.MOVED),
            sample("/b/2.jpg", "Saved", ImageStatus.REVIEW),
            sample("/b/3.jpg", "Saved", ImageStatus.TRASHED),
            sample("/c/1.jpg", "Mixed", ImageStatus.MOVED),
            sample("/c/2.jpg", "Mixed", ImageStatus.STAGED)
        )

        val counts = countBySource(images)
        assertEquals(SourceCounts(moved = 0, staged = 2), counts["Inbox"])
        assertEquals(SourceCounts(moved = 2, staged = 0), counts["Saved"])
        assertEquals(SourceCounts(moved = 1, staged = 1), counts["Mixed"])

        val dryRun = sourceProgress(counts.getValue("Inbox"), remainingOnDisk = 5)
        assertEquals(2, dryRun.done)
        assertEquals(5, dryRun.seen)
        assertEquals(0.4f, dryRun.fraction, 1e-4f)

        val livePartial = sourceProgress(counts.getValue("Saved"), remainingOnDisk = 3)
        assertEquals(2, livePartial.done)
        assertEquals(5, livePartial.seen)
        assertEquals(0.4f, livePartial.fraction, 1e-4f)

        val liveComplete = sourceProgress(counts.getValue("Saved"), remainingOnDisk = 0)
        assertEquals(2, liveComplete.done)
        assertEquals(2, liveComplete.seen)
        assertEquals(1.0f, liveComplete.fraction, 1e-4f)

        val mixed = sourceProgress(counts.getValue("Mixed"), remainingOnDisk = 3)
        assertEquals(2, mixed.done)
        assertEquals(4, mixed.seen)
        assertEquals(0.5f, mixed.fraction, 1e-4f)

        val deletedStaged = sourceProgress(counts.getValue("Inbox"), remainingOnDisk = 0)
        assertEquals(2, deletedStaged.done)
        assertEquals(2, deletedStaged.seen)
        assertEquals(1.0f, deletedStaged.fraction, 1e-4f)
    }

    @Test
    fun stagedCard_ordersKnownBucketsFirstThenCustomSorted() {
        val ordered = orderedStagedKeys(setOf("reference", "ecchi", "cosplay", "wallpapers", "anime_sketches"))
        assertEquals(
            listOf("wallpapers", "ecchi", "anime_sketches", "cosplay", "reference"),
            ordered
        )
    }

    @Test
    fun activityScreen_groupsBatchesByDateSections() {
        val zone = java.time.ZoneOffset.UTC
        val nowMs = java.time.Instant.parse("2026-12-07T12:00:00Z").toEpochMilli()
        val history = listOf(
            MoveHistory(batchId = "b_today", fromPath = "/a", toPath = "/w/a", bucketKey = "wallpapers", movedAt = java.time.Instant.parse("2026-12-07T09:00:00Z").toEpochMilli()),
            MoveHistory(batchId = "b_yest", fromPath = "/b", toPath = "/w/b", bucketKey = "wallpapers", movedAt = java.time.Instant.parse("2026-12-06T22:00:00Z").toEpochMilli()),
            MoveHistory(batchId = "b_dec3", fromPath = "/c", toPath = "/a/c", bucketKey = "artworks", movedAt = java.time.Instant.parse("2026-12-03T10:00:00Z").toEpochMilli()),
            MoveHistory(batchId = "b_old", fromPath = "/d", toPath = "/a/d", bucketKey = "artworks", movedAt = java.time.Instant.parse("2025-11-15T10:00:00Z").toEpochMilli()),
            MoveHistory(batchId = "b_undone", fromPath = "/e", toPath = "/a/e", bucketKey = "artworks", movedAt = nowMs, undone = true)
        )
        val sections = groupBatchesByDate(history, nowMs = nowMs, zone = zone, locale = java.util.Locale.US)
        assertEquals(listOf("Today", "Yesterday", "3 Dec", "15 Nov 2025"), sections.map { it.label })
        assertEquals(listOf("b_today", "b_yest", "b_dec3", "b_old"), sections.flatMap { s -> s.batches.map { it.id } })
    }

    @Test
    fun topTags_formatAndParseWithAndWithoutRunnerUp() {
        val classes = listOf("wallpapers", "artworks", "ecchi", "memes", "others")
        val dec = AmbiguityGate.route(floatArrayOf(0.41f, 0.36f, 0.05f, 0.10f, 0.08f), classes)
        assertEquals("wallpapers", dec.predictedClass)
        assertEquals("artworks", dec.runnerUpClass)
        assertEquals(0.36f, dec.runnerUpConfidence, 1e-4f)

        val encoded = formatTopTags(dec.predictedClass, dec.confidence, dec.runnerUpClass, dec.runnerUpConfidence)
        assertEquals("wallpapers:0.4100,artworks:0.3600", encoded)
        assertTrue(encoded.lowercase().contains("wallpapers"))
        assertTrue(encoded.lowercase().contains("artworks"))

        val parsed = parseTopTags(encoded)
        assertEquals(2, parsed.size)
        assertEquals("wallpapers", parsed[0].label)
        assertEquals(0.41f, parsed[0].prob, 1e-4f)
        assertEquals("artworks", parsed[1].label)
        assertEquals(0.36f, parsed[1].prob, 1e-4f)

        val withRunnerUp = sampleImage(topTags = encoded)
        assertEquals("artworks", withRunnerUp.secondGuess)
        assertEquals(0.36f, withRunnerUp.secondGuessConfidence ?: 0f, 1e-4f)

        val singleOnly = sampleImage(topTags = formatTopTags("wallpapers", 0.88f, null, 0f))
        assertNull(singleOnly.secondGuess)
        assertNull(singleOnly.secondGuessConfidence)

        val legacyRow = sampleImage(topTags = "wallpapers")
        assertNull(legacyRow.secondGuess)

        val emptyRow = sampleImage(topTags = "")
        assertNull(emptyRow.secondGuess)
    }

    @Test
    fun isHiddenThumb_coversCustomLockedBucketsAndEcchiGuard() {
        val locked = setOf("ecchi", "private_refs")
        assertTrue(sampleImage(predClass = "artworks").copy(bucketKey = "private_refs").isHiddenThumb(locked))
        assertTrue(sampleImage(predClass = "artworks").copy(proposedBucket = "private_refs").isHiddenThumb(locked))
        assertTrue(sampleImage(predClass = "private_refs").isHiddenThumb(locked))
        assertTrue(sampleImage(gateReason = "ecchi_guard(0.25)").isHiddenThumb(emptySet()))
        assertFalse(sampleImage(predClass = "wallpapers").copy(bucketKey = "wallpapers", proposedBucket = "wallpapers").isHiddenThumb(locked))
    }

    @Test
    fun thermalPacing_normalEasePauseAndResumeHysteresis() {
        val policy = ThermalPolicy(easeAtC = 40f, pauseAtC = 45f, resumeDropC = 2f)

        val cool = decideThermalPacing(37.5f, thermalStatus = 0, wasPaused = false, policy = policy)
        assertEquals(ThermalMode.COOL, cool.mode)
        assertEquals(0L, cool.extraDelayMs)
        assertFalse(cool.shouldPause)

        val easeAtThreshold = decideThermalPacing(40.0f, thermalStatus = 0, wasPaused = false, policy = policy)
        assertEquals(ThermalMode.EASE, easeAtThreshold.mode)
        assertTrue(easeAtThreshold.extraDelayMs > 0L)
        assertFalse(easeAtThreshold.shouldPause)

        val easeHotter = decideThermalPacing(43.0f, thermalStatus = 1, wasPaused = false, policy = policy)
        assertEquals(ThermalMode.EASE, easeHotter.mode)
        assertTrue(easeHotter.extraDelayMs > easeAtThreshold.extraDelayMs)
        assertEquals(400L, thermalStatusBackoffMs(1))

        val pauseAtThreshold = decideThermalPacing(45.0f, thermalStatus = 2, wasPaused = false, policy = policy)
        assertEquals(ThermalMode.PAUSE, pauseAtThreshold.mode)
        assertTrue(pauseAtThreshold.shouldPause)

        val stillPaused = decideThermalPacing(43.5f, thermalStatus = 1, wasPaused = true, policy = policy)
        assertEquals(ThermalMode.PAUSE, stillPaused.mode)
        assertTrue(stillPaused.shouldPause)

        val resumedToEase = decideThermalPacing(43.0f, thermalStatus = 0, wasPaused = true, policy = policy)
        assertEquals(ThermalMode.EASE, resumedToEase.mode)
        assertFalse(resumedToEase.shouldPause)
        assertTrue(resumedToEase.extraDelayMs > 0L)

        val resumedToCool = decideThermalPacing(39.0f, thermalStatus = 0, wasPaused = true, policy = policy)
        assertEquals(ThermalMode.COOL, resumedToCool.mode)
        assertFalse(resumedToCool.shouldPause)

        val missingSensorCool = decideThermalPacing(Float.NaN, thermalStatus = 0, wasPaused = false, policy = policy)
        assertEquals(ThermalMode.COOL, missingSensorCool.mode)

        val missingSensorStatusThrottle = decideThermalPacing(Float.NaN, thermalStatus = 2, wasPaused = false, policy = policy)
        assertEquals(ThermalMode.EASE, missingSensorStatusThrottle.mode)

        val severeLaggingBattery = decideThermalPacing(37.5f, thermalStatus = THERMAL_STATUS_SEVERE, wasPaused = false, policy = policy)
        assertEquals(ThermalMode.PAUSE, severeLaggingBattery.mode)
        assertTrue(severeLaggingBattery.shouldPause)

        val severeMissingBattery = decideThermalPacing(Float.NaN, thermalStatus = THERMAL_STATUS_SEVERE + 1, wasPaused = false, policy = policy)
        assertEquals(ThermalMode.PAUSE, severeMissingBattery.mode)
        assertTrue(severeMissingBattery.shouldPause)

        val severeDroppedToModerate = decideThermalPacing(38.0f, thermalStatus = 2, wasPaused = true, policy = policy)
        assertEquals(ThermalMode.EASE, severeDroppedToModerate.mode)
        assertFalse(severeDroppedToModerate.shouldPause)
    }

    @Test
    fun reviewSettle_countsSplitsAndExcludesEcchiGuardAndLowConfidence() {
        val items = listOf(
            sampleImage(path = "/a.jpg", predClass = "wallpapers", confidence = 0.52f, margin = 0.08f, gateReason = "low_margin(p=0.52,m=0.08)"),
            sampleImage(path = "/b.jpg", predClass = "wallpapers", confidence = 0.48f, margin = 0.06f, gateReason = "low_margin(p=0.48,m=0.06)"),
            sampleImage(path = "/c.jpg", predClass = "artworks", confidence = 0.50f, margin = 0.07f, gateReason = "low_margin(p=0.50,m=0.07)"),
            sampleImage(path = "/d.jpg", predClass = "artworks", confidence = 0.46f, margin = 0.03f, gateReason = "low_margin(p=0.46,m=0.03)"),
            sampleImage(path = "/e.jpg", predClass = "wallpapers", confidence = 0.35f, margin = 0.09f, gateReason = "low_margin(p=0.35,m=0.09)"),
            sampleImage(path = "/f.jpg", predClass = "wallpapers", confidence = 0.60f, margin = 0.09f, ecchiProb = 0.25f, gateReason = "ecchi_guard(0.25)"),
            sampleImage(path = "/g.jpg", predClass = "memes", confidence = 0.80f, margin = 0.50f, gateReason = "review_class:memes")
        )

        val at006 = computeSettlePreview(items, sliderMargin = 0.06f, confThreshold = 0.45f)
        assertEquals(5, at006.totalCloseCalls)
        assertEquals(3, at006.settleable.size)
        assertEquals(2, at006.stayingCount)
        assertEquals(mapOf("wallpapers" to 2, "artworks" to 1), at006.splitByBucket)
        assertEquals("W 2 · A 1", formatSettleSplit(at006.splitByBucket))
        assertTrue(at006.settleable.none { it.gateReason.startsWith("ecchi_guard") })
        assertTrue(at006.settleable.none { it.confidence < 0.45f })

        val at010 = computeSettlePreview(items, sliderMargin = 0.10f, confThreshold = 0.45f)
        assertEquals(0, at010.settleable.size)
        assertEquals(5, at010.stayingCount)
        assertEquals("", formatSettleSplit(at010.splitByBucket))

        val at002 = computeSettlePreview(items, sliderMargin = 0.02f, confThreshold = 0.45f)
        assertEquals(4, at002.settleable.size)
        assertEquals(1, at002.stayingCount)
        assertEquals("W 2 · A 2", formatSettleSplit(at002.splitByBucket))

        assertEquals("Save gate", settleActionLabel(0, dryRunMode = true))
        assertEquals("Save gate", settleActionLabel(0, dryRunMode = false))
        assertEquals("Stage 3 & save gate", settleActionLabel(3, dryRunMode = true))
        assertEquals("Move 3 & save gate", settleActionLabel(3, dryRunMode = false))
    }

    @Test
    fun deckRelease_distanceVelocityAndBlurGuard() {
        assertEquals(
            DeckReleaseAction.ACCEPT,
            decideDeckRelease(150f, 10f, 0f, 0f, 100f, 120f, 800f, 900f, allowHorizontalCommit = true)
        )
        assertEquals(
            DeckReleaseAction.ACCEPT,
            decideDeckRelease(30f, 0f, 1100f, 0f, 100f, 120f, 800f, 900f, allowHorizontalCommit = true)
        )
        assertEquals(
            DeckReleaseAction.SECOND_GUESS,
            decideDeckRelease(-140f, 5f, 0f, 0f, 100f, 120f, 800f, 900f, allowHorizontalCommit = true)
        )
        assertEquals(
            DeckReleaseAction.SECOND_GUESS,
            decideDeckRelease(-25f, 0f, -1200f, 0f, 100f, 120f, 800f, 900f, allowHorizontalCommit = true)
        )
        assertEquals(
            DeckReleaseAction.SKIP,
            decideDeckRelease(10f, -160f, 0f, 0f, 100f, 120f, 800f, 900f, allowHorizontalCommit = true)
        )
        assertEquals(
            DeckReleaseAction.SKIP,
            decideDeckRelease(0f, -20f, 0f, -1200f, 100f, 120f, 800f, 900f, allowHorizontalCommit = true)
        )
        assertEquals(
            DeckReleaseAction.NONE,
            decideDeckRelease(40f, -20f, 200f, -100f, 100f, 120f, 800f, 900f, allowHorizontalCommit = true)
        )
        assertEquals(
            DeckReleaseAction.NONE,
            decideDeckRelease(180f, 0f, 1500f, 0f, 100f, 120f, 800f, 900f, allowHorizontalCommit = false)
        )
        assertEquals(
            DeckReleaseAction.SKIP,
            decideDeckRelease(0f, -160f, 0f, -1000f, 100f, 120f, 800f, 900f, allowHorizontalCommit = false)
        )
    }

    @Test
    fun dryRunReviewDecision_stagesInDryRunMovesInLiveAndRevertsStagedUndo() {
        assertEquals(MoveExecutionMode.STAGE, decideMoveExecutionMode(dryRunMode = true))
        assertEquals(MoveExecutionMode.MOVE, decideMoveExecutionMode(dryRunMode = false))

        val encodedFromReview = encodeStagedUndoFrom(
            previousStatus = ImageStatus.STAGED,
            previousBucket = "needs_review",
            previousProposed = "needs_review",
            path = "/sdcard/Pictures/Inbox/x.jpg"
        )
        val stagedEntry = MoveHistory(
            batchId = "st1",
            fromPath = encodedFromReview,
            toPath = "/sdcard/Pictures/Inbox/x.jpg",
            bucketKey = "wallpapers"
        )
        val stagedPlan = resolveUndoPlan(stagedEntry, emptyList())
        assertTrue(stagedPlan is UndoPlan.RevertStaged)
        val revert = stagedPlan as UndoPlan.RevertStaged
        assertEquals("/sdcard/Pictures/Inbox/x.jpg", revert.path)
        assertEquals("needs_review", revert.bucketKey)
        assertEquals("needs_review", revert.proposedBucket)
        assertEquals(ImageStatus.STAGED, revert.status)

        val encodedFromLiveReview = encodeStagedUndoFrom(
            previousStatus = ImageStatus.REVIEW,
            previousBucket = "needs_review",
            previousProposed = "needs_review",
            path = "/sdcard/Pictures/Kura/Needs Review/y.jpg"
        )
        val reviewRevert = resolveUndoPlan(
            MoveHistory(batchId = "st2", fromPath = encodedFromLiveReview, toPath = "/sdcard/Pictures/Kura/Needs Review/y.jpg", bucketKey = "artworks"),
            emptyList()
        ) as UndoPlan.RevertStaged
        assertEquals(ImageStatus.REVIEW, reviewRevert.status)
        assertEquals("needs_review", reviewRevert.bucketKey)

        val realMoveEntry = MoveHistory(
            batchId = "mv1",
            fromPath = "/sdcard/Pictures/Inbox/z.jpg",
            toPath = "/sdcard/Pictures/Kura/Wallpapers/z.jpg",
            bucketKey = "wallpapers"
        )
        val movePlan = resolveUndoPlan(realMoveEntry, emptyList())
        assertTrue(movePlan is UndoPlan.MoveFileBack)
        assertEquals("/sdcard/Pictures/Inbox/z.jpg", (movePlan as UndoPlan.MoveFileBack).originalPath)
    }

    @Test
    fun pruneMissingFiles_dropsDeletedExceptTrashedInTrashAndTrainingCopyHelpers() {
        val trashDir = "/sdcard/Pictures/Kura/.Trash"
        val presentFiles = setOf(
            "/sdcard/Pictures/Kura/Wallpapers/keep.jpg",
            "/sdcard/Pictures/Inbox/staged_ok.jpg",
            "/sdcard/Pictures/Kura/.Trash/trashed_direct.jpg",
            "/sdcard/Pictures/Kura/.Trash/trashed_legacy.jpg"
        )
        val rows = listOf(
            sampleImage(path = "/sdcard/Pictures/Kura/Wallpapers/keep.jpg").copy(status = ImageStatus.MOVED, bucketKey = "wallpapers"),
            sampleImage(path = "/sdcard/Pictures/Kura/Wallpapers/gone_moved.jpg").copy(status = ImageStatus.MOVED, bucketKey = "wallpapers"),
            sampleImage(path = "/sdcard/Pictures/Inbox/staged_ok.jpg").copy(status = ImageStatus.STAGED, bucketKey = "artworks"),
            sampleImage(path = "/sdcard/Pictures/Inbox/gone_staged.jpg").copy(status = ImageStatus.STAGED, bucketKey = "needs_review"),
            sampleImage(path = "/sdcard/Pictures/Kura/Needs Review/gone_review.jpg").copy(status = ImageStatus.REVIEW),
            sampleImage(path = "/sdcard/Pictures/Kura/.Trash/trashed_direct.jpg").copy(status = ImageStatus.TRASHED),
            sampleImage(path = "/sdcard/Pictures/Inbox/trashed_legacy.jpg").copy(status = ImageStatus.TRASHED),
            sampleImage(path = "/sdcard/Pictures/Kura/.Trash/trashed_purged.jpg").copy(status = ImageStatus.TRASHED)
        )

        val toPrune = selectMissingPathsToPrune(rows, trashDir) { it in presentFiles }
        assertEquals(
            listOf(
                "/sdcard/Pictures/Kura/Wallpapers/gone_moved.jpg",
                "/sdcard/Pictures/Inbox/gone_staged.jpg",
                "/sdcard/Pictures/Kura/Needs Review/gone_review.jpg",
                "/sdcard/Pictures/Kura/.Trash/trashed_purged.jpg"
            ),
            toPrune
        )

        assertEquals(768 to 384, LabelExporter.computeScaledDimensions(1536, 768, 768))
        assertEquals(576 to 768, LabelExporter.computeScaledDimensions(1200, 1600, 768))
        assertEquals(400 to 300, LabelExporter.computeScaledDimensions(400, 300, 768))

        val hash = LabelExporter.sha1Hex("/sdcard/a.jpg")
        assertEquals(40, hash.length)
        val exportedJson = LabelExporter.serializeLabelsJson(
            listOf(UserLabel(filePath = "/sdcard/a.jpg", sourceFolder = "Inbox", predictedBucket = "artworks", trueLabel = "wallpapers"))
        ) { "/sdcard/Pictures/Kura/exports/training/wallpapers/$hash.jpg" }
        assertTrue(exportedJson.contains("\"training_copy_path\": \"/sdcard/Pictures/Kura/exports/training/wallpapers/$hash.jpg\""))
    }

    @Test
    fun thermalThresholdBounds_clampsRangesAndMaintainsTwoDegreeGap() {
        assertEquals(35f to 40f, clampThermalThresholds(30f, 36f))
        assertEquals(45f to 50f, clampThermalThresholds(49f, 55f))
        assertEquals(43f to 45f, clampThermalThresholds(43f, 44f))
        assertEquals(40f to 45f, clampThermalThresholds(40f, 45f))

        assertEquals(44f to 46f, adjustEaseThreshold(newEaseAtC = 44f, currentPauseAtC = 45f))
        assertEquals(45f to 47f, adjustEaseThreshold(newEaseAtC = 48f, currentPauseAtC = 45f))
        assertEquals(35f to 42f, adjustEaseThreshold(newEaseAtC = 32f, currentPauseAtC = 42f))

        assertEquals(38f to 40f, adjustPauseThreshold(currentEaseAtC = 40f, newPauseAtC = 40f))
        assertEquals(38f to 40f, adjustPauseThreshold(currentEaseAtC = 42f, newPauseAtC = 37f))
        assertEquals(40f to 50f, adjustPauseThreshold(currentEaseAtC = 40f, newPauseAtC = 54f))
        assertEquals(41f to 43f, adjustPauseThreshold(currentEaseAtC = 43f, newPauseAtC = 43f))
    }

    private fun sampleImage(
        path: String = "/sdcard/Pictures/Inbox/a.jpg",
        predClass: String = "wallpapers",
        confidence: Float = 0.41f,
        margin: Float = 0.05f,
        ecchiProb: Float = 0.02f,
        gateReason: String = "low_margin(p=0.41,m=0.05)",
        topTags: String = ""
    ) = IndexedImage(
        path = path,
        fileKey = "1:1",
        sourceFolder = "Inbox",
        bucketKey = "needs_review",
        proposedBucket = "needs_review",
        predClass = predClass,
        confidence = confidence,
        margin = margin,
        ecchiProb = ecchiProb,
        gateReason = gateReason,
        width = 720,
        height = 960,
        topTags = topTags,
        status = ImageStatus.REVIEW
    )
}
