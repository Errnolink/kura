package com.kura.sorter

import com.kura.sorter.data.db.ImageStatus
import com.kura.sorter.data.db.IndexedImage
import com.kura.sorter.data.db.MoveHistory
import com.kura.sorter.data.db.ScanButtonStyle
import com.kura.sorter.data.db.UiVariant
import com.kura.sorter.ui.variants.TriageAction
import com.kura.sorter.ui.variants.buildSparklineBuckets
import com.kura.sorter.ui.variants.computeReviewReasonSplit
import com.kura.sorter.ui.variants.countBucketThisRun
import com.kura.sorter.ui.variants.extractTopTwo
import com.kura.sorter.ui.variants.filterQuestionsBySource
import com.kura.sorter.ui.variants.findConfidentBulkGroups
import com.kura.sorter.ui.variants.formatLastBatchReceipt
import com.kura.sorter.ui.variants.formatQuestionGroupTitle
import com.kura.sorter.ui.variants.formatQuestionHeadline
import com.kura.sorter.ui.variants.formatTopTwoShort
import com.kura.sorter.ui.variants.groupQuestionsBySource
import com.kura.sorter.ui.variants.pickShelfHeroItem
import com.kura.sorter.ui.variants.resolveTriageActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class VariantLogicTest {

    @Test
    fun uiVariant_prefParsingAndCycleOrder() {
        assertEquals(UiVariant.BLEND, UiVariant.fromPref(null))
        assertEquals(UiVariant.BLEND, UiVariant.fromPref(""))
        assertEquals(UiVariant.BLEND, UiVariant.fromPref("unknown"))
        assertEquals(UiVariant.BLEND, UiVariant.fromPref("blend"))
        assertEquals(UiVariant.MIX, UiVariant.fromPref("mix"))
        assertEquals(UiVariant.PULSE, UiVariant.fromPref("pulse"))
        assertEquals(UiVariant.SHELF, UiVariant.fromPref("SHELF"))
        assertEquals(UiVariant.JOURNAL, UiVariant.fromPref("Journal"))

        assertEquals(UiVariant.MIX, UiVariant.BLEND.next())
        assertEquals(UiVariant.PULSE, UiVariant.MIX.next())
        assertEquals(UiVariant.SHELF, UiVariant.PULSE.next())
        assertEquals(UiVariant.JOURNAL, UiVariant.SHELF.next())
        assertEquals(UiVariant.BLEND, UiVariant.JOURNAL.next())

        assertEquals(ScanButtonStyle.TIDE, ScanButtonStyle.fromPref(null))
        assertEquals(ScanButtonStyle.TIDE, ScanButtonStyle.fromPref("invalid"))
        assertEquals(ScanButtonStyle.RIBBON, ScanButtonStyle.fromPref("ribbon"))
        assertEquals(ScanButtonStyle.ORBIT, ScanButtonStyle.fromPref("ORBIT"))
    }

    @Test
    fun sparklineBuckets_binsLast14DaysAndIgnoresOutOfRange() {
        val zone = ZoneOffset.UTC
        val nowMs = Instant.parse("2026-12-07T12:00:00Z").toEpochMilli()
        val dayMs = 86_400_000L
        val timestamps = listOf(
            nowMs,
            nowMs - 3_600_000L,
            nowMs - 2 * dayMs,
            nowMs - 13 * dayMs,
            nowMs - 14 * dayMs,
            nowMs + dayMs,
            0L,
            -1000L
        )

        val buckets = buildSparklineBuckets(timestamps, nowMs = nowMs, days = 14, zone = zone)
        assertEquals(14, buckets.size)
        assertEquals(1, buckets[0])
        assertEquals(1, buckets[11])
        assertEquals(2, buckets[13])
        assertEquals(4, buckets.sum())

        val empty = buildSparklineBuckets(emptyList(), nowMs = nowMs, days = 14, zone = zone)
        assertEquals(List(14) { 0 }, empty)

        val dstZone = java.time.ZoneId.of("America/New_York")
        val dstNowMs = Instant.parse("2026-03-10T16:00:00Z").toEpochMilli()
        val preDst = Instant.parse("2026-03-08T04:30:00Z").toEpochMilli()
        val postDst = Instant.parse("2026-03-08T05:30:00Z").toEpochMilli()
        val dstBuckets = buildSparklineBuckets(listOf(preDst, postDst, dstNowMs), nowMs = dstNowMs, days = 4, zone = dstZone)
        assertEquals(listOf(1, 1, 0, 1), dstBuckets)
    }

    @Test
    fun extractTopTwo_parsesTwoOneAndFallback() {
        val both = makeImage(
            predClass = "wallpapers",
            confidence = 0.41f,
            topTags = "wallpapers:0.4100,artworks:0.3600"
        )
        val topBoth = extractTopTwo(both)
        assertEquals("wallpapers", topBoth.firstKey)
        assertEquals(0.41f, topBoth.firstProb, 1e-4f)
        assertEquals("artworks", topBoth.secondKey)
        assertEquals(0.36f, topBoth.secondProb, 1e-4f)
        assertEquals("W 41 · A 36", formatTopTwoShort(topBoth))

        val single = makeImage(
            predClass = "artworks",
            confidence = 0.88f,
            topTags = "artworks:0.8800"
        )
        val topSingle = extractTopTwo(single)
        assertEquals("artworks", topSingle.firstKey)
        assertEquals(0.88f, topSingle.firstProb, 1e-4f)
        assertNull(topSingle.secondKey)
        assertEquals("Artworks 88%", formatTopTwoShort(topSingle))

        val legacy = makeImage(
            predClass = "ecchi",
            confidence = 1.25f,
            topTags = "ecchi"
        )
        val topLegacy = extractTopTwo(legacy)
        assertEquals("ecchi", topLegacy.firstKey)
        assertEquals(1.0f, topLegacy.firstProb, 1e-4f)
        assertNull(topLegacy.secondKey)
    }

    @Test
    fun resolveTriageActions_handlesBucketsAndNewCollectionSuggestion() {
        val valid = setOf("wallpapers", "artworks", "ecchi")

        val close = makeImage(topTags = "artworks:0.44,wallpapers:0.38")
        val (a1, a2) = resolveTriageActions(close, valid)
        assertEquals(TriageAction.Move("artworks"), a1)
        assertEquals(TriageAction.Move("wallpapers"), a2)

        val meme = makeImage(predClass = "memes", topTags = "memes:0.91,others:0.05")
        val (m1, m2) = resolveTriageActions(meme, valid)
        assertEquals(TriageAction.Move("memes"), m1)
        assertEquals(TriageAction.Trash, m2)

        val memeWithCollection = resolveTriageActions(meme, valid + "memes")
        assertEquals(TriageAction.Move("memes"), memeWithCollection.first)

        val memeVsArt = makeImage(predClass = "memes", topTags = "memes:0.45,artworks:0.38")
        assertEquals(TriageAction.Move("memes") to TriageAction.Move("artworks"), resolveTriageActions(memeVsArt, valid))

        val artVsMeme = makeImage(predClass = "artworks", topTags = "artworks:0.45,memes:0.38")
        assertEquals(TriageAction.Move("artworks") to TriageAction.Trash, resolveTriageActions(artVsMeme, valid))

        val noSecond = makeImage(predClass = "wallpapers", topTags = "wallpapers:0.55")
        val (s1, s2) = resolveTriageActions(noSecond, valid)
        assertEquals(TriageAction.Move("wallpapers"), s1)
        assertEquals(TriageAction.Move("artworks"), s2)
    }

    @Test
    fun questionGroupingBySource_groupsCloseCallsAndSortsBySizeAndMargin() {
        val items = listOf(
            makeImage(path = "/p1.jpg", sourceFolder = "Inbox", margin = 0.08f, gateReason = "low_margin(p=0.45,m=0.08)", updatedAt = 100L),
            makeImage(path = "/p2.jpg", sourceFolder = "Inbox", margin = 0.02f, gateReason = "low_margin(p=0.42,m=0.02)", updatedAt = 300L),
            makeImage(path = "/t1.jpg", sourceFolder = "Saved", margin = 0.05f, gateReason = "low_margin(p=0.44,m=0.05)", updatedAt = 500L),
            makeImage(path = "/m1.jpg", sourceFolder = "Download", margin = 0.60f, gateReason = "review_class:memes", updatedAt = 900L)
        )

        val groups = groupQuestionsBySource(items)
        assertEquals(2, groups.size)
        assertEquals("Inbox", groups[0].sourceFolder)
        assertTrue(groups[0].closeCallsOnly)
        assertEquals("2 close calls from Inbox", formatQuestionGroupTitle(groups[0]))
        assertEquals(listOf("/p2.jpg", "/p1.jpg"), groups[0].items.map { it.path })
        assertEquals("Saved", groups[1].sourceFolder)
        assertEquals("1 close call from Saved", formatQuestionGroupTitle(groups[1]))
        assertEquals(listOf("/t1.jpg"), groups[1].items.map { it.path })

        val nonCloseOnly = listOf(
            makeImage(path = "/m1.jpg", sourceFolder = "Download", margin = 0.60f, gateReason = "review_class:memes"),
            makeImage(path = "/m2.jpg", sourceFolder = "", margin = 0.55f, gateReason = "review_class:others")
        )
        val fallbackGroups = groupQuestionsBySource(nonCloseOnly)
        assertEquals(2, fallbackGroups.size)
        assertFalse(fallbackGroups[0].closeCallsOnly)
        assertEquals("1 question from Download", formatQuestionGroupTitle(fallbackGroups.first { it.sourceFolder == "Download" }))
        val inboxGroup = fallbackGroups.first { it.sourceFolder == "Inbox" }
        assertEquals("1 question from Inbox", formatQuestionGroupTitle(inboxGroup))
        assertEquals(listOf("/m2.jpg"), filterQuestionsBySource(nonCloseOnly, "Inbox").map { it.path })
    }

    @Test
    fun bulkGroupsAndReasonSplitAndThisRunDelta() {
        val now = 10_000_000L
        val review = listOf(
            makeImage(path = "/c1.jpg", gateReason = "low_margin(p=0.4,m=0.04)"),
            makeImage(path = "/m1.jpg", predClass = "memes", confidence = 0.90f, gateReason = "review_class:memes"),
            makeImage(path = "/m2.jpg", predClass = "memes", confidence = 0.80f, gateReason = "review_class:memes"),
            makeImage(path = "/m3.jpg", predClass = "memes", confidence = 0.40f, gateReason = "review_class:memes"),
            makeImage(path = "/g1.jpg", predClass = "memes", confidence = 0.92f, gateReason = "ecchi_guard(0.30)"),
            makeImage(path = "/o1.jpg", predClass = "others", confidence = 0.85f, gateReason = "review_class:others")
        )

        val split = computeReviewReasonSplit(review)
        assertEquals(1, split.closeCalls)
        assertEquals(3, split.memes)
        assertEquals(1, split.ecchiGuard)
        assertEquals(1, split.other)
        assertEquals(6, split.total)

        val bulk = findConfidentBulkGroups(review, minCount = 2, minConfidence = 0.65f)
        assertEquals(1, bulk.size)
        assertEquals("memes", bulk[0].classKey)
        assertEquals(2, bulk[0].items.size)
        assertEquals(0.85f, bulk[0].avgConfidence, 1e-4f)

        val bucketImgs = listOf(
            makeImage(path = "/w1.jpg", bucketKey = "wallpapers", status = ImageStatus.MOVED, updatedAt = now - 1000L),
            makeImage(path = "/w2.jpg", bucketKey = "wallpapers", status = ImageStatus.MOVED, updatedAt = now - 200_000_000L),
            makeImage(path = "/w3.jpg", bucketKey = "wallpapers", status = ImageStatus.TRASHED, updatedAt = now - 1000L)
        )
        assertEquals(1, countBucketThisRun(bucketImgs, "wallpapers", nowMs = now))

        val withStaged = bucketImgs + listOf(
            makeImage(path = "/w4.jpg", bucketKey = "wallpapers", status = ImageStatus.STAGED, updatedAt = now - 1000L),
            makeImage(path = "/w5.jpg", bucketKey = "wallpapers", status = ImageStatus.STAGED, updatedAt = now - 1000L)
        )
        assertEquals(2, countBucketThisRun(withStaged, "wallpapers", nowMs = now))

        assertEquals(
            "Wallpaper or artwork?",
            formatQuestionHeadline("wallpapers", "artworks", mapOf("wallpapers" to "Wallpapers", "artworks" to "Artworks"))
        )
        assertTrue(
            formatQuestionHeadline("wallpapers", null, mapOf("wallpapers" to "Wallpapers")).contains("Wallpapers")
        )
    }

    @Test
    fun lastBatchReceipt_distinguishesSingleAnswerTrashAndBatches() {
        val names = mapOf("wallpapers" to "Wallpapers", "artworks" to "Artworks")
        val singleLearned = formatLastBatchReceipt(
            entries = listOf(MoveHistory(batchId = "b1", fromPath = "/in/a.jpg", toPath = "/w/a.jpg", bucketKey = "wallpapers")),
            bucketNames = names,
            learnedCount = 1,
            totalUserLabels = 12
        )
        assertEquals("Filed in Wallpapers", singleLearned.title)
        assertEquals("You said · Kura learned +1 (12)", singleLearned.subtitle)

        val trashBatch = formatLastBatchReceipt(
            entries = listOf(
                MoveHistory(batchId = "b2", fromPath = "/in/1.jpg", toPath = "/t/1.jpg", bucketKey = "trash"),
                MoveHistory(batchId = "b2", fromPath = "/in/2.jpg", toPath = "/t/2.jpg", bucketKey = "trash")
            ),
            bucketNames = names,
            learnedCount = 0,
            totalUserLabels = 12
        )
        assertEquals("Moved 2 to Trash", trashBatch.title)
        assertEquals("Batch action · Undo reverts all 2", trashBatch.subtitle)

        val mixedBatch = formatLastBatchReceipt(
            entries = listOf(
                MoveHistory(batchId = "b3", fromPath = "/in/1.jpg", toPath = "/w/1.jpg", bucketKey = "wallpapers"),
                MoveHistory(batchId = "b3", fromPath = "/in/2.jpg", toPath = "/a/2.jpg", bucketKey = "artworks")
            ),
            bucketNames = names,
            learnedCount = 0,
            totalUserLabels = 12
        )
        assertEquals("Sorted 2 images", mixedBatch.title)
        assertEquals("Batch action · Undo reverts all 2", mixedBatch.subtitle)
    }

    @Test
    fun shelfHeroTag_showsTopTwoSplitOrReadableSingleClassNeverO40() {
        val split = makeImage(
            path = "/a.jpg",
            predClass = "wallpapers",
            confidence = 0.41f,
            topTags = "wallpapers:0.4100,artworks:0.3600"
        )
        assertEquals("W 41 · A 36", formatTopTwoShort(extractTopTwo(split)))

        val legacyOther = makeImage(
            path = "/b.jpg",
            predClass = "others",
            confidence = 0.40f,
            topTags = "others"
        )
        val otherTag = formatTopTwoShort(extractTopTwo(legacyOther))
        assertEquals("Other 40%", otherTag)
        assertFalse(otherTag == "O 40")

        val singleArtwork = makeImage(
            path = "/c.jpg",
            predClass = "artworks",
            confidence = 0.82f,
            topTags = "artworks:0.8200"
        )
        assertEquals("Artworks 82%", formatTopTwoShort(extractTopTwo(singleArtwork)))

        val otherWithRunnerUp = makeImage(
            path = "/d.jpg",
            predClass = "others",
            confidence = 0.40f,
            topTags = "others:0.4000,artworks:0.3500"
        )
        assertEquals("Other 40 · A 35", formatTopTwoShort(extractTopTwo(otherWithRunnerUp)))

        assertEquals("/a.jpg", pickShelfHeroItem(listOf(legacyOther, split))?.path)
        assertEquals("/b.jpg", pickShelfHeroItem(listOf(legacyOther))?.path)
    }

    private fun makeImage(
        path: String = "/sdcard/Pictures/Inbox/sample.jpg",
        sourceFolder: String = "Inbox",
        bucketKey: String = "needs_review",
        predClass: String = "wallpapers",
        confidence: Float = 0.50f,
        margin: Float = 0.05f,
        gateReason: String = "low_margin(p=0.50,m=0.05)",
        topTags: String = "",
        status: ImageStatus = ImageStatus.REVIEW,
        updatedAt: Long = 1_000_000L
    ) = IndexedImage(
        path = path,
        fileKey = "1:1",
        sourceFolder = sourceFolder,
        bucketKey = bucketKey,
        proposedBucket = bucketKey,
        predClass = predClass,
        confidence = confidence,
        margin = margin,
        ecchiProb = 0.02f,
        gateReason = gateReason,
        width = 720,
        height = 960,
        topTags = topTags,
        status = status,
        updatedAt = updatedAt
    )
}
