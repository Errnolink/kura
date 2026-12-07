package com.kura.sorter.ui.variants

import com.kura.sorter.data.db.ImageStatus
import com.kura.sorter.data.db.IndexedImage
import com.kura.sorter.data.db.MoveHistory
import com.kura.sorter.data.db.hideThumbnail
import com.kura.sorter.data.db.isStagedHistory
import com.kura.sorter.data.db.parsedTopTags
import com.kura.sorter.ui.review.reasonKey
import com.kura.sorter.ui.theme.kuraBucketShort
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

data class TopTwoScores(
    val firstKey: String,
    val firstProb: Float,
    val secondKey: String?,
    val secondProb: Float
)

data class ReviewReasonSplit(
    val closeCalls: Int,
    val memes: Int,
    val ecchiGuard: Int,
    val other: Int
) {
    val total: Int
        get() = closeCalls + memes + ecchiGuard + other
}

sealed interface TriageAction {
    data class Move(val bucketKey: String) : TriageAction
    data object Trash : TriageAction
}

data class SourceQuestionGroup(
    val sourceFolder: String,
    val items: List<IndexedImage>,
    val latestAt: Long,
    val closeCallsOnly: Boolean = true
)

data class BulkReviewGroup(
    val classKey: String,
    val labelPlural: String,
    val items: List<IndexedImage>,
    val avgConfidence: Float
)

data class LastBatchReceiptText(
    val title: String,
    val subtitle: String
)

fun formatLastBatchReceipt(
    entries: List<MoveHistory>,
    bucketNames: Map<String, String>,
    learnedCount: Int,
    totalUserLabels: Int
): LastBatchReceiptText {
    val count = entries.size
    val uniqueBuckets = entries.map { it.bucketKey }.distinct()
    val isTrash = uniqueBuckets.size == 1 && uniqueBuckets[0] == "trash"
    val isStaged = entries.isNotEmpty() && entries.all { it.isStagedHistory }
    val destName = if (uniqueBuckets.size == 1) {
        val k = uniqueBuckets[0]
        if (k == "trash") "Trash" else bucketNames[k] ?: k.replaceFirstChar { it.uppercase() }
    } else null
    val title = when {
        isTrash && count == 1 -> "Moved to Trash"
        isTrash -> "Moved $count to Trash"
        isStaged && count == 1 && destName != null -> "Staged for $destName"
        isStaged && destName != null -> "Staged $count for $destName"
        isStaged -> "Staged $count images"
        count == 1 && destName != null -> "Filed in $destName"
        destName != null -> "Filed $count in $destName"
        else -> "Sorted $count images"
    }
    val subtitle = when {
        isTrash && count > 1 -> "Batch action · Undo reverts all $count"
        isTrash -> "Tap Undo to put it back"
        learnedCount > 0 && count == 1 -> "You said · Kura learned +1 ($totalUserLabels)"
        learnedCount > 0 -> "You said · Kura learned +$learnedCount ($totalUserLabels)"
        count > 1 -> "Batch action · Undo reverts all $count"
        else -> "Tap Undo to put it back"
    }
    return LastBatchReceiptText(title = title, subtitle = subtitle)
}

fun buildSparklineBuckets(
    timestampsMs: List<Long>,
    nowMs: Long,
    days: Int = 14,
    zone: ZoneId = ZoneId.systemDefault()
): List<Int> {
    if (days <= 0) return emptyList()
    val counts = IntArray(days)
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    val startDay = today.minusDays((days - 1).toLong())
    val dayStarts = LongArray(days + 1) { i ->
        startDay.plusDays(i.toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
    }
    val startMs = dayStarts[0]
    val endMs = dayStarts[days]
    for (ts in timestampsMs) {
        if (ts <= 0L || ts < startMs || ts >= endMs) continue
        var idx = ((ts - startMs) / 86_400_000L).toInt().coerceIn(0, days - 1)
        while (idx > 0 && ts < dayStarts[idx]) idx--
        while (idx + 1 < days && ts >= dayStarts[idx + 1]) idx++
        counts[idx]++
    }
    return counts.toList()
}

fun extractTopTwo(item: IndexedImage): TopTwoScores {
    val parsed = item.parsedTopTags
    if (parsed.size >= 2) {
        return TopTwoScores(
            firstKey = parsed[0].label,
            firstProb = parsed[0].prob.coerceIn(0f, 1f),
            secondKey = parsed[1].label,
            secondProb = parsed[1].prob.coerceIn(0f, 1f)
        )
    }
    if (parsed.size == 1) {
        return TopTwoScores(
            firstKey = parsed[0].label,
            firstProb = parsed[0].prob.coerceIn(0f, 1f),
            secondKey = null,
            secondProb = 0f
        )
    }
    val fallbackKey = item.predClass.ifBlank { item.proposedBucket.ifBlank { "wallpapers" } }
    return TopTwoScores(
        firstKey = fallbackKey,
        firstProb = item.confidence.coerceIn(0f, 1f),
        secondKey = null,
        secondProb = 0f
    )
}

fun formatTopTwoShort(
    scores: TopTwoScores,
    bucketNames: Map<String, String> = emptyMap()
): String {
    val second = scores.secondKey
    val p1 = (scores.firstProb * 100f).roundToInt()
    if (!second.isNullOrBlank() && scores.secondProb > 0f) {
        val s1 = if (scores.firstKey == "others") "Other" else kuraBucketShort(scores.firstKey, bucketNames[scores.firstKey])
        val s2 = if (second == "others") "Other" else kuraBucketShort(second, bucketNames[second])
        val p2 = (scores.secondProb * 100f).roundToInt()
        return "$s1 $p1 · $s2 $p2"
    }
    return "${readableClassLabel(scores.firstKey, bucketNames)} $p1%"
}

fun readableClassLabel(key: String, bucketNames: Map<String, String> = emptyMap()): String =
    bucketNames[key] ?: when (key) {
        "wallpapers" -> "Wallpapers"
        "artworks" -> "Artworks"
        "ecchi" -> "Private"
        "memes" -> "Memes"
        "others" -> "Other"
        "needs_review" -> "Review"
        "trash" -> "Trash"
        else -> key.replaceFirstChar { it.uppercase() }
    }

fun pickShelfHeroItem(reviewItems: List<IndexedImage>): IndexedImage? {
    val visible = reviewItems.filterNot { it.hideThumbnail }
    val pool = visible.ifEmpty { reviewItems }
    return pool.firstOrNull {
        val top = extractTopTwo(it)
        !top.secondKey.isNullOrBlank() && top.secondProb > 0f
    } ?: pool.firstOrNull()
}

fun resolveTriageActions(
    item: IndexedImage,
    validBucketKeys: Set<String>
): Pair<TriageAction, TriageAction> {
    val top = extractTopTwo(item)
    val firstAction = toTriageAction(top.firstKey, validBucketKeys, allowNewCollection = true)
        ?: TriageAction.Move(validBucketKeys.firstOrNull { it == "wallpapers" } ?: validBucketKeys.firstOrNull() ?: "wallpapers")

    val rawSecond = top.secondKey?.let { toTriageAction(it, validBucketKeys) }
    val secondAction = if (rawSecond != null && rawSecond != firstAction) {
        rawSecond
    } else {
        val fallbackKey = when (firstAction) {
            is TriageAction.Move -> when (firstAction.bucketKey) {
                "wallpapers" -> validBucketKeys.firstOrNull { it == "artworks" }
                "artworks" -> validBucketKeys.firstOrNull { it == "wallpapers" }
                else -> validBucketKeys.firstOrNull { it != firstAction.bucketKey && it != "ecchi" }
            }
            TriageAction.Trash -> validBucketKeys.firstOrNull { it == "wallpapers" } ?: validBucketKeys.firstOrNull { it == "artworks" }
        }
        if (fallbackKey != null) TriageAction.Move(fallbackKey) else TriageAction.Trash
    }
    return firstAction to secondAction
}

fun newCollectionName(classKey: String): String? = when (classKey) {
    "memes" -> "Memes"
    "others" -> "Others"
    else -> null
}

private fun toTriageAction(key: String, validBucketKeys: Set<String>, allowNewCollection: Boolean = false): TriageAction? = when {
    key in validBucketKeys -> TriageAction.Move(key)
    allowNewCollection && newCollectionName(key) != null -> TriageAction.Move(key)
    key == "memes" || key == "others" || key == "trash" -> TriageAction.Trash
    else -> null
}

fun computeReviewReasonSplit(reviewItems: List<IndexedImage>): ReviewReasonSplit {
    var close = 0
    var memes = 0
    var guard = 0
    var other = 0
    for (item in reviewItems) {
        when (reasonKey(item.gateReason)) {
            "close" -> close++
            "meme" -> memes++
            "guard" -> guard++
            else -> other++
        }
    }
    return ReviewReasonSplit(closeCalls = close, memes = memes, ecchiGuard = guard, other = other)
}

fun countBucketThisRun(
    images: List<IndexedImage>,
    bucketKey: String,
    nowMs: Long,
    windowMs: Long = 24L * 60 * 60 * 1000L
): Int {
    val active = images.filter { it.status != ImageStatus.TRASHED && it.bucketKey == bucketKey }
    val staged = active.count { it.status == ImageStatus.STAGED }
    if (staged > 0) return staged
    val cutoff = nowMs - windowMs
    return active.count { it.updatedAt >= cutoff }
}

fun normalizeSourceFolder(sourceFolder: String): String =
    sourceFolder.ifBlank { "Inbox" }

fun filterQuestionsBySource(
    reviewItems: List<IndexedImage>,
    sourceFilter: String?
): List<IndexedImage> =
    if (sourceFilter == null) reviewItems
    else reviewItems.filter { normalizeSourceFolder(it.sourceFolder) == sourceFilter }

fun formatQuestionGroupTitle(group: SourceQuestionGroup): String {
    val count = group.items.size
    return if (group.closeCallsOnly) {
        if (count == 1) "1 close call from ${group.sourceFolder}"
        else "$count close calls from ${group.sourceFolder}"
    } else {
        if (count == 1) "1 question from ${group.sourceFolder}"
        else "$count questions from ${group.sourceFolder}"
    }
}

fun groupQuestionsBySource(reviewItems: List<IndexedImage>): List<SourceQuestionGroup> {
    val closeCalls = reviewItems.filter { reasonKey(it.gateReason) == "close" }
    val isCloseOnly = closeCalls.isNotEmpty()
    val source = if (isCloseOnly) closeCalls else reviewItems
    return source
        .groupBy { normalizeSourceFolder(it.sourceFolder) }
        .map { (folder, items) ->
            val sorted = items.sortedBy { it.margin }
            SourceQuestionGroup(
                sourceFolder = folder,
                items = sorted,
                latestAt = items.maxOfOrNull { it.updatedAt } ?: 0L,
                closeCallsOnly = isCloseOnly
            )
        }
        .sortedWith(compareByDescending<SourceQuestionGroup> { it.items.size }.thenByDescending { it.latestAt })
}

fun findConfidentBulkGroups(
    reviewItems: List<IndexedImage>,
    minCount: Int = 2,
    minConfidence: Float = 0.65f
): List<BulkReviewGroup> {
    val result = mutableListOf<BulkReviewGroup>()
    val memeItems = reviewItems.filter {
        (it.gateReason.startsWith("review_class:memes") || it.predClass == "memes") &&
            !it.gateReason.startsWith("ecchi_guard") &&
            it.confidence >= minConfidence
    }
    if (memeItems.size >= minCount) {
        val avg = memeItems.map { it.confidence }.average().toFloat()
        result.add(BulkReviewGroup("memes", "memes", memeItems, avg))
    }
    val otherItems = reviewItems.filter {
        (it.gateReason.startsWith("review_class:others") || it.predClass == "others") &&
            !it.gateReason.startsWith("ecchi_guard") &&
            it.confidence >= minConfidence
    }
    if (otherItems.size >= minCount) {
        val avg = otherItems.map { it.confidence }.average().toFloat()
        result.add(BulkReviewGroup("others", "other non-gallery images", otherItems, avg))
    }
    return result
}

fun formatQuestionHeadline(
    firstKey: String,
    secondKey: String?,
    bucketNames: Map<String, String>
): String {
    val a = singularLabel(firstKey, bucketNames)
    val b = secondKey?.let { singularLabel(it, bucketNames) }
    return if (!b.isNullOrBlank() && !a.equals(b, ignoreCase = true)) {
        "${a.replaceFirstChar { it.uppercase() }} or ${b.lowercase()}?"
    } else {
        "File in ${bucketNames[firstKey] ?: firstKey.replaceFirstChar { it.uppercase() }}?"
    }
}

private fun singularLabel(key: String, bucketNames: Map<String, String>): String = when (key) {
    "wallpapers" -> "wallpaper"
    "artworks" -> "artwork"
    "ecchi" -> bucketNames[key] ?: "private"
    "memes" -> "meme"
    "others" -> "other"
    else -> (bucketNames[key] ?: key).trim()
}
