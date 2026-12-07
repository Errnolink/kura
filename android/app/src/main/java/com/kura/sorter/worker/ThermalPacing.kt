package com.kura.sorter.worker

const val THERMAL_STATUS_SEVERE = 3
const val THERMAL_EASE_MIN_C = 35f
const val THERMAL_EASE_MAX_C = 45f
const val THERMAL_PAUSE_MIN_C = 40f
const val THERMAL_PAUSE_MAX_C = 50f
const val THERMAL_MIN_GAP_C = 2f

fun clampThermalThresholds(easeAtC: Float, pauseAtC: Float): Pair<Float, Float> {
    val ease = easeAtC.coerceIn(THERMAL_EASE_MIN_C, THERMAL_EASE_MAX_C)
    val pause = pauseAtC.coerceIn(maxOf(THERMAL_PAUSE_MIN_C, ease + THERMAL_MIN_GAP_C), THERMAL_PAUSE_MAX_C)
    return ease to pause
}

fun adjustEaseThreshold(newEaseAtC: Float, currentPauseAtC: Float): Pair<Float, Float> {
    val ease = newEaseAtC.coerceIn(THERMAL_EASE_MIN_C, THERMAL_EASE_MAX_C)
    val pause = currentPauseAtC.coerceIn(maxOf(THERMAL_PAUSE_MIN_C, ease + THERMAL_MIN_GAP_C), THERMAL_PAUSE_MAX_C)
    return ease to pause
}

fun adjustPauseThreshold(currentEaseAtC: Float, newPauseAtC: Float): Pair<Float, Float> {
    val pause = newPauseAtC.coerceIn(THERMAL_PAUSE_MIN_C, THERMAL_PAUSE_MAX_C)
    val ease = currentEaseAtC.coerceIn(THERMAL_EASE_MIN_C, minOf(THERMAL_EASE_MAX_C, pause - THERMAL_MIN_GAP_C))
    return ease to pause
}

enum class ThermalMode {
    COOL,
    EASE,
    PAUSE
}

data class ThermalPolicy(
    val easeAtC: Float = 40f,
    val pauseAtC: Float = 45f,
    val resumeDropC: Float = 2f,
    val easeBaseDelayMs: Long = 400L,
    val easePerDegDelayMs: Long = 200L,
    val pausePollMs: Long = 10_000L
)

data class ThermalDecision(
    val mode: ThermalMode,
    val extraDelayMs: Long,
    val shouldPause: Boolean
)

fun thermalStatusBackoffMs(thermalStatus: Int): Long = when {
    thermalStatus <= 0 -> 0L
    thermalStatus == 1 -> 400L
    thermalStatus == 2 -> 1200L
    else -> 3000L
}

fun decideThermalPacing(
    batteryTempC: Float,
    thermalStatus: Int,
    wasPaused: Boolean,
    policy: ThermalPolicy = ThermalPolicy()
): ThermalDecision {
    if (thermalStatus >= THERMAL_STATUS_SEVERE) {
        return ThermalDecision(ThermalMode.PAUSE, policy.pausePollMs, true)
    }
    if (batteryTempC.isNaN() || batteryTempC <= 0f) {
        return if (thermalStatus >= 1) {
            ThermalDecision(ThermalMode.EASE, 0L, false)
        } else {
            ThermalDecision(ThermalMode.COOL, 0L, false)
        }
    }

    val resumeAtC = policy.pauseAtC - policy.resumeDropC
    if (wasPaused && batteryTempC > resumeAtC) {
        return ThermalDecision(ThermalMode.PAUSE, policy.pausePollMs, true)
    }
    if (!wasPaused && batteryTempC >= policy.pauseAtC) {
        return ThermalDecision(ThermalMode.PAUSE, policy.pausePollMs, true)
    }
    if (batteryTempC >= policy.easeAtC) {
        val over = (batteryTempC - policy.easeAtC).coerceAtLeast(0f)
        val extra = policy.easeBaseDelayMs + (over * policy.easePerDegDelayMs).toLong()
        return ThermalDecision(ThermalMode.EASE, extra, false)
    }
    if (thermalStatus >= 1) {
        return ThermalDecision(ThermalMode.EASE, 0L, false)
    }
    return ThermalDecision(ThermalMode.COOL, 0L, false)
}

fun thermalGaugeFraction(tempC: Float, minC: Float, maxC: Float): Float =
    ((tempC - minC) / (maxC - minC).coerceAtLeast(1f)).coerceIn(0f, 1f)
