package com.personal.garminglance.data

import kotlinx.serialization.Serializable
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Redacted per-endpoint diagnostic entry shown in the app's Connection Check panel.
 * Never contains API keys, bearer tokens, or personal raw payloads.
 */
@Serializable
data class EndpointDiagnostic(
    val name: String,
    val statusCode: Int? = null,
    val ok: Boolean = false,
    val detail: String = "",
)

/**
 * Persisted snapshot powering both the home screen widget and the app's preview card.
 * Every metric is nullable so missing/unsynced Garmin data always displays "--", never 0.
 */
@Serializable
data class DashboardSnapshot(
    val sleepScore: Int? = null,
    val sleepDurationSeconds: Long? = null,
    val weeklyDistanceMeters: Double? = null,
    val stepsToday: Int? = null,
    val stepGoalToday: Int? = null,
    val bodyBatteryCurrent: Int? = null,
    val bodyBatteryMin: Int? = null,
    val bodyBatteryMax: Int? = null,
    val lastUpdatedEpochMillis: Long? = null,
    val isStale: Boolean = false,
    val isRefreshing: Boolean = false,
    val needsNewKey: Boolean = false,
    val hasKeyConfigured: Boolean = false,
    val errorMessage: String? = null,
    val tokenExpiresAtEpochSeconds: Long? = null,
    val diagnostics: List<EndpointDiagnostic> = emptyList(),
) {
    val hasAnyMetric: Boolean
        get() = sleepScore != null ||
            sleepDurationSeconds != null ||
            weeklyDistanceMeters != null ||
            stepsToday != null ||
            bodyBatteryCurrent != null

    val stepProgress: Float
        get() {
            val steps = stepsToday ?: return 0f
            val goal = stepGoalToday ?: return 0f
            if (goal <= 0) return 0f
            return (steps.toFloat() / goal.toFloat()).coerceIn(0f, 1f)
        }

    fun formattedSleepScore(): String = sleepScore?.toString() ?: MISSING

    fun formattedSleepDuration(): String {
        val seconds = sleepDurationSeconds ?: return MISSING
        if (seconds < 0L) return MISSING
        val totalMinutes = (seconds / 60L)
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (minutes == 0L) "${hours}h" else "${hours}h ${minutes}m"
    }

    fun formattedWeeklyDistanceKm(): String {
        val meters = weeklyDistanceMeters ?: return MISSING
        val km = meters / 1000.0
        return String.format(Locale.US, "%.1f", km)
    }

    fun formattedSteps(): String {
        val steps = stepsToday ?: return MISSING
        return NumberFormat.getIntegerInstance(Locale.US).format(steps)
    }

    fun formattedStepGoal(): String {
        val goal = stepGoalToday ?: return "Goal $MISSING"
        val pct = if (stepsToday != null && goal > 0) {
            ((stepsToday.toDouble() / goal.toDouble()) * 100.0).roundToInt()
        } else {
            null
        }
        val formattedGoal = NumberFormat.getIntegerInstance(Locale.US).format(goal)
        return if (pct != null) "$pct% of $formattedGoal" else "Goal $formattedGoal"
    }

    fun formattedBodyBattery(): String = bodyBatteryCurrent?.toString() ?: MISSING

    fun formattedBodyBatterySubtitle(): String {
        return when {
            bodyBatteryCurrent == null -> "No reading"
            bodyBatteryMin != null && bodyBatteryMax != null -> "Low $bodyBatteryMin • High $bodyBatteryMax"
            else -> "of 100"
        }
    }

    fun formattedLastUpdated(zoneId: ZoneId = ZoneId.systemDefault()): String {
        val millis = lastUpdatedEpochMillis ?: return "Never updated"
        val localTime = Instant.ofEpochMilli(millis).atZone(zoneId)
        val timeText = localTime.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))
        return if (isStale) "Old • $timeText" else "Updated $timeText"
    }

    companion object {
        const val MISSING = "--"
    }
}

sealed interface FetchResult {
    data class Success(
        val sleepScore: Int?,
        val sleepDurationSeconds: Long?,
        val weeklyDistanceMeters: Double?,
        val stepsToday: Int?,
        val stepGoalToday: Int?,
        val bodyBatteryCurrent: Int?,
        val bodyBatteryMin: Int?,
        val bodyBatteryMax: Int?,
        val tokenExpiresAtEpochSeconds: Long,
        val diagnostics: List<EndpointDiagnostic>,
    ) : FetchResult

    data class AuthError(
        val message: String,
        val diagnostics: List<EndpointDiagnostic>,
    ) : FetchResult

    data class TemporaryError(
        val message: String,
        val retryAfterSeconds: Long? = null,
        val diagnostics: List<EndpointDiagnostic> = emptyList(),
    ) : FetchResult
}
