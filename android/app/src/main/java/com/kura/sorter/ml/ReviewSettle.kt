package com.kura.sorter.ml

import com.kura.sorter.data.db.IndexedImage

data class SettlePreview(
    val sliderMargin: Float,
    val totalCloseCalls: Int,
    val settleable: List<IndexedImage>,
    val splitByBucket: Map<String, Int>,
    val stayingCount: Int
)

fun computeSettlePreview(
    reviewItems: List<IndexedImage>,
    sliderMargin: Float,
    confThreshold: Float,
    validBucketKeys: Set<String> = setOf("wallpapers", "artworks", "ecchi")
): SettlePreview {
    val closeCalls = reviewItems.filter {
        it.gateReason.startsWith("low_margin") && !it.gateReason.startsWith("ecchi_guard")
    }
    val settleable = closeCalls.filter {
        it.margin >= sliderMargin - 1e-5f &&
            it.confidence >= confThreshold - 1e-5f &&
            it.predClass in validBucketKeys
    }
    val split = LinkedHashMap<String, Int>()
    val preferredOrder = listOf("wallpapers", "artworks", "ecchi")
    for (k in preferredOrder) {
        val c = settleable.count { it.predClass == k }
        if (c > 0) split[k] = c
    }
    for (img in settleable) {
        if (img.predClass !in preferredOrder) {
            split[img.predClass] = (split[img.predClass] ?: 0) + 1
        }
    }
    return SettlePreview(
        sliderMargin = sliderMargin,
        totalCloseCalls = closeCalls.size,
        settleable = settleable,
        splitByBucket = split,
        stayingCount = closeCalls.size - settleable.size
    )
}

fun formatSettleSplit(
    split: Map<String, Int>,
    bucketNames: Map<String, String> = emptyMap()
): String = split.entries.joinToString(" · ") { (key, count) ->
    val short = when (key) {
        "wallpapers" -> "W"
        "artworks" -> "A"
        "ecchi" -> "E"
        else -> (bucketNames[key] ?: key).take(1).uppercase()
    }
    "$short $count"
}
