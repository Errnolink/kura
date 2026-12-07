package com.kura.sorter.ml

data class RoutingDecision(
    val bucketKey: String,
    val predictedClass: String,
    val confidence: Float,
    val margin: Float,
    val guardProb: Float,
    val reason: String,
    val runnerUpClass: String? = null,
    val runnerUpConfidence: Float = 0f
)

object AmbiguityGate {

    fun route(
        probs: FloatArray,
        classes: List<String>,
        reviewClasses: Set<String> = setOf("memes", "others"),
        guardClass: String = "ecchi",
        guardThreshold: Float = 0.22f,
        confThreshold: Float = 0.45f,
        marginThreshold: Float = 0.10f
    ): RoutingDecision {
        require(probs.isNotEmpty() && probs.size == classes.size) {
            "Probability vector size (${probs.size}) must match classes (${classes.size})"
        }

        var topIdx = -1
        var secondIdx = -1
        var top1 = Float.NEGATIVE_INFINITY
        var top2 = Float.NEGATIVE_INFINITY
        for (i in probs.indices) {
            val p = probs[i]
            if (p > top1) {
                top2 = top1
                secondIdx = topIdx
                top1 = p
                topIdx = i
            } else if (p > top2) {
                top2 = p
                secondIdx = i
            }
        }
        if (secondIdx < 0 || top2 == Float.NEGATIVE_INFINITY) {
            top2 = 0f
        }

        val margin = (top1 - top2).coerceAtLeast(0f)
        val topClass = classes[topIdx]
        val runnerUpClass = if (secondIdx >= 0) classes[secondIdx] else null
        val runnerUpConfidence = if (secondIdx >= 0) top2 else 0f
        val guardIdx = classes.indexOf(guardClass)
        val guardProb = if (guardIdx >= 0) probs[guardIdx] else 0f

        if (topClass in reviewClasses) {
            return RoutingDecision(
                bucketKey = "needs_review",
                predictedClass = topClass,
                confidence = top1,
                margin = margin,
                guardProb = guardProb,
                reason = "review_class:$topClass",
                runnerUpClass = runnerUpClass,
                runnerUpConfidence = runnerUpConfidence
            )
        }

        if (topClass != guardClass && guardProb >= guardThreshold) {
            return RoutingDecision(
                bucketKey = "needs_review",
                predictedClass = topClass,
                confidence = top1,
                margin = margin,
                guardProb = guardProb,
                reason = "ecchi_guard(${"%.2f".format(guardProb)})",
                runnerUpClass = runnerUpClass,
                runnerUpConfidence = runnerUpConfidence
            )
        }

        if (top1 < confThreshold || margin < marginThreshold) {
            return RoutingDecision(
                bucketKey = "needs_review",
                predictedClass = topClass,
                confidence = top1,
                margin = margin,
                guardProb = guardProb,
                reason = "low_margin(p=${"%.2f".format(top1)},m=${"%.2f".format(margin)})",
                runnerUpClass = runnerUpClass,
                runnerUpConfidence = runnerUpConfidence
            )
        }

        return RoutingDecision(
            bucketKey = topClass,
            predictedClass = topClass,
            confidence = top1,
            margin = margin,
            guardProb = guardProb,
            reason = "calibrated:$topClass(${"%.2f".format(top1)})",
            runnerUpClass = runnerUpClass,
            runnerUpConfidence = runnerUpConfidence
        )
    }
}
