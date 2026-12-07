package com.kura.sorter.data.db

import java.util.Locale

enum class ImageStatus {
    STAGED,
    MOVED,
    REVIEW,
    TRASHED
}

enum class UiVariant {
    BLEND,
    MIX,
    PULSE,
    SHELF,
    JOURNAL;

    fun next(): UiVariant = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromPref(raw: String?): UiVariant =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BLEND
    }
}

enum class ScanButtonStyle {
    TIDE,
    RIBBON,
    ORBIT;

    companion object {
        fun fromPref(raw: String?): ScanButtonStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: TIDE
    }
}

data class WatchedFolder(
    val id: Long = 0,
    val path: String,
    val displayName: String,
    val enabled: Boolean = true,
    val includeSubfolders: Boolean = false,
    val lastScannedAt: Long = 0L
)

data class TargetBucket(
    val id: Long = 0,
    val key: String,
    val displayName: String,
    val targetPath: String,
    val isLocked: Boolean = false,
    val useNoMedia: Boolean = false,
    val isSystem: Boolean = true,
    val sortOrder: Int = 0
)

data class IndexedImage(
    val id: Long = 0,
    val path: String,
    val fileKey: String,
    val sourceFolder: String,
    val bucketKey: String,
    val proposedBucket: String,
    val predClass: String,
    val confidence: Float,
    val margin: Float,
    val ecchiProb: Float,
    val gateReason: String,
    val width: Int,
    val height: Int,
    val topTags: String,
    val status: ImageStatus,
    val embeddingFp16: ByteArray? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

val IndexedImage.hideThumbnail: Boolean
    get() = bucketKey == "ecchi" || proposedBucket == "ecchi" || predClass == "ecchi" || gateReason.startsWith("ecchi_guard")

fun IndexedImage.isHiddenThumb(lockedBucketKeys: Set<String>): Boolean =
    hideThumbnail || bucketKey in lockedBucketKeys || proposedBucket in lockedBucketKeys || predClass in lockedBucketKeys

data class ClassScore(
    val label: String,
    val prob: Float
)

fun formatTopTags(
    topClass: String,
    topProb: Float,
    secondClass: String?,
    secondProb: Float
): String {
    val p1 = String.format(Locale.US, "%.4f", topProb.coerceIn(0f, 1f))
    if (secondClass.isNullOrBlank()) return "$topClass:$p1"
    val p2 = String.format(Locale.US, "%.4f", secondProb.coerceIn(0f, 1f))
    return "$topClass:$p1,$secondClass:$p2"
}

fun parseTopTags(topTags: String): List<ClassScore> {
    if (topTags.isBlank()) return emptyList()
    return topTags.split(",").mapNotNull { entry ->
        val trimmed = entry.trim()
        val sep = trimmed.lastIndexOf(':')
        if (sep <= 0) return@mapNotNull null
        val label = trimmed.substring(0, sep).trim()
        val prob = trimmed.substring(sep + 1).trim().toFloatOrNull() ?: return@mapNotNull null
        if (label.isEmpty()) null else ClassScore(label, prob)
    }
}

val IndexedImage.parsedTopTags: List<ClassScore>
    get() = parseTopTags(topTags)

val IndexedImage.secondGuess: String?
    get() = parseTopTags(topTags).getOrNull(1)?.label

val IndexedImage.secondGuessConfidence: Float?
    get() = parseTopTags(topTags).getOrNull(1)?.prob

data class UserLabel(
    val id: Long = 0,
    val filePath: String,
    val sourceFolder: String,
    val predictedBucket: String,
    val trueLabel: String,
    val embeddingFp16: ByteArray? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val exported: Boolean = false
)

const val STAGED_UNDO_PREFIX = "staged:"

data class MoveHistory(
    val id: Long = 0,
    val batchId: String,
    val fromPath: String,
    val toPath: String,
    val bucketKey: String,
    val movedAt: Long = System.currentTimeMillis(),
    val undone: Boolean = false
)

val MoveHistory.isStagedHistory: Boolean
    get() = fromPath.startsWith(STAGED_UNDO_PREFIX)

data class AppSettings(
    val uiVariant: UiVariant = UiVariant.BLEND,
    val scanButtonStyle: ScanButtonStyle = ScanButtonStyle.TIDE,
    val watchEnabled: Boolean = true,
    val dryRunMode: Boolean = true,
    val confThreshold: Float = 0.45f,
    val marginThreshold: Float = 0.10f,
    val ecchiGuardThreshold: Float = 0.22f,
    val lockEcchi: Boolean = true,
    val thermalEaseAtC: Float = 40f,
    val thermalPauseAtC: Float = 45f,
    val isScanning: Boolean = false,
    val scanStatusText: String = "Idle",
    val scanDone: Int = 0,
    val scanTotal: Int = 0,
    val scanMsPerImage: Long = 0L,
    val scanBaseMsPerImage: Long = 0L,
    val scanTimeLeft: String = "",
    val scanBatteryTempC: Float = Float.NaN,
    val scanThermalStatus: Int = 0,
    val scanThermalPaused: Boolean = false,
    val scanPeakTempC: Float = Float.NaN
)
