package com.personal.garminglance.data

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Serializable
enum class DataSourceKind(val label: String) {
    WATCH_BRIDGE("Watch Bridge (Connect IQ)"),
    PERSONAL_API("Garmin Personal API"),
    HEALTH_CONNECT("Health Connect (Garmin)"),
    COMPUTED("Computed on device"),
}

@Serializable
data class UserGoals(
    val dailyStepsGoal: Int = 10_000,
    val dailyDistanceMetersGoal: Double = 8_000.0,
    val dailyActiveCaloriesGoal: Double = 500.0,
    val dailyFloorsGoal: Int = 10,
    val dailyActiveMinutesGoal: Int = 30,
    val sleepDurationSecondsGoal: Long = 8L * 3600L,
)

@Serializable
data class AlertSettings(
    val lowWatchBatteryEnabled: Boolean = false,
    val lowWatchBatteryThreshold: Int = 20,
    val staleSyncEnabled: Boolean = false,
    val staleSyncHours: Int = 6,
    val recoveryReadyEnabled: Boolean = false,
    val recoveryReadyThreshold: Int = 80,
    val morningBriefEnabled: Boolean = false,
    val morningBriefHour: Int = 7,
    // Dedup stamps so notifications never spam on every 30-min sync
    val lastLowBatteryAlertEpochMillis: Long = 0L,
    val lastStaleAlertEpochMillis: Long = 0L,
    val lastRecoveryAlertDateIso: String? = null,
    val lastMorningBriefDateIso: String? = null,
)

@Serializable
enum class DataSourceMode(val label: String, val description: String) {
    HYBRID("Hybrid", "Watch Bridge + Personal API + Health Connect"),
    WATCH_ONLY("Watch Only", "Connect IQ watch app (no API key required)"),
    API_ONLY("API Only", "Garmin Personal API only"),
}

@Serializable
data class DataSourceSettings(
    val mode: DataSourceMode = DataSourceMode.HYBRID,
    val personalApiEnabled: Boolean = true,
    val healthConnectEnabled: Boolean = true,
    val watchBridgeEnabled: Boolean = true,
) {
    fun effectiveApiEnabled(): Boolean = when (mode) {
        DataSourceMode.WATCH_ONLY -> false
        DataSourceMode.API_ONLY -> true
        DataSourceMode.HYBRID -> personalApiEnabled
    }

    fun effectiveWatchEnabled(): Boolean = when (mode) {
        DataSourceMode.API_ONLY -> false
        DataSourceMode.WATCH_ONLY -> true
        DataSourceMode.HYBRID -> watchBridgeEnabled
    }

    fun effectiveHcEnabled(): Boolean = when (mode) {
        DataSourceMode.API_ONLY -> false
        DataSourceMode.WATCH_ONLY -> healthConnectEnabled
        DataSourceMode.HYBRID -> healthConnectEnabled
    }
}

@Serializable
data class TimeSeriesPoint(
    val epochMillis: Long,
    val value: Double,
)

@Serializable
data class SleepStageSegment(
    /** 0 = deep, 1 = light, 2 = rem, 3 = awake */
    val stage: Int,
    val startEpochMillis: Long,
    val endEpochMillis: Long,
)

@Serializable
data class WorkoutSummary(
    val id: String,
    val title: String,
    val typeKey: String,
    val dateIso: String,
    val distanceMeters: Double? = null,
    val durationSeconds: Double? = null,
    val calories: Double? = null,
    val elevationMeters: Double? = null,
    val source: DataSourceKind = DataSourceKind.PERSONAL_API,
)

/**
 * Snapshot sent by the Connect IQ companion watch app (Phase 2 populates live from fenix847mm).
 */
@Serializable
data class WatchLiveSnapshot(
    val watchModel: String? = null,
    val batteryPercent: Int? = null,
    val isCharging: Boolean = false,
    val timeToRecoveryHours: Int? = null,
    val moveBarLevel: Int? = null,
    val floorsClimbed: Int? = null,
    val floorsGoal: Int? = null,
    val activeMinutesDay: Int? = null,
    val activeMinutesWeek: Int? = null,
    val respirationRate: Double? = null,
    val spo2Percent: Double? = null,
    val bodyBatteryCurrent: Int? = null,
    val bodyBatteryHistory: List<TimeSeriesPoint> = emptyList(),
    val stressCurrent: Int? = null,
    val stressHistory: List<TimeSeriesPoint> = emptyList(),
    val heartRateCurrent: Int? = null,
    val heartRateHistory: List<TimeSeriesPoint> = emptyList(),
    val stepsToday: Int? = null,
    val distanceMetersToday: Double? = null,
    val caloriesToday: Double? = null,
    val receivedAtEpochMillis: Long? = null,
)

/**
 * Daily record stored in the unified multi-source history powering Home, Health, and all 14 visual widgets.
 */
@Serializable
data class UnifiedDayMetrics(
    val dateIso: String,
    // Sleep
    val sleepScore: Int? = null,
    val sleepDurationSeconds: Long? = null,
    val sleepDeepSeconds: Long? = null,
    val sleepLightSeconds: Long? = null,
    val sleepRemSeconds: Long? = null,
    val sleepAwakeSeconds: Long? = null,
    val sleepStartEpochMillis: Long? = null,
    val sleepEndEpochMillis: Long? = null,
    val sleepStages: List<SleepStageSegment> = emptyList(),
    // Energy & Recovery
    val bodyBatteryLatest: Int? = null,
    val bodyBatteryMin: Int? = null,
    val bodyBatteryMax: Int? = null,
    val bodyBatteryCharged: Int? = null,
    val bodyBatteryDrained: Int? = null,
    val bodyBatteryHistory: List<TimeSeriesPoint> = emptyList(),
    val stressAvg: Double? = null,
    val stressMin: Double? = null,
    val stressMax: Double? = null,
    val stressHistory: List<TimeSeriesPoint> = emptyList(),
    val restingHr: Int? = null,
    val minHr: Int? = null,
    val maxHr: Int? = null,
    val spo2Avg: Double? = null,
    val respirationRate: Double? = null,
    val hrvAvg: Double? = null,
    val hrvStatus: String? = null,
    val vo2Max: Double? = null,
    val fitnessAge: Double? = null,
    val timeToRecoveryHours: Int? = null,
    // Motion & Activity
    val steps: Int? = null,
    val stepGoal: Int? = null,
    val distanceMeters: Double? = null,
    val totalCalories: Double? = null,
    val activeCalories: Double? = null,
    val floorsClimbed: Int? = null,
    val activeMinutes: Int? = null,
    val moveBarLevel: Int? = null,
    val hydrationMl: Double? = null,
    // Watch
    val watchBatteryPercent: Int? = null,
    val watchCharging: Boolean = false,
    // Computed scores (0–100)
    val computedRecoveryScore: Int? = null,
    val computedActivityScore: Int? = null,
    // Source attribution per domain for "Where data comes from"
    val sourceBySignal: Map<String, DataSourceKind> = emptyMap(),
) {
    fun sleepGoalProgress(goalSeconds: Long): Float =
        if (sleepDurationSeconds != null && goalSeconds > 0) {
            (sleepDurationSeconds.toFloat() / goalSeconds.toFloat()).coerceIn(0f, 1f)
        } else 0f

    fun sleepRingScore(): Int? = sleepScore
}

@Serializable
data class HealthConnectDayData(
    val dateIso: String,
    val steps: Int? = null,
    val distanceMeters: Double? = null,
    val totalCalories: Double? = null,
    val activeCalories: Double? = null,
    val floorsClimbed: Int? = null,
    val minHr: Int? = null,
    val maxHr: Int? = null,
    val restingHr: Int? = null,
    val sleepDurationSeconds: Long? = null,
    val sleepDeepSeconds: Long? = null,
    val sleepLightSeconds: Long? = null,
    val sleepRemSeconds: Long? = null,
    val sleepAwakeSeconds: Long? = null,
    val sleepStartEpochMillis: Long? = null,
    val sleepEndEpochMillis: Long? = null,
    val sleepStages: List<SleepStageSegment> = emptyList(),
)

@Serializable
data class RichHealthCache(
    val daysByIso: Map<String, UnifiedDayMetrics> = emptyMap(),
    val recentWorkouts: List<WorkoutSummary> = emptyList(),
    val lastWatchSnapshot: WatchLiveSnapshot? = null,
    val healthConnectGranted: Boolean = false,
    val healthConnectAvailable: Boolean = false,
    val lastUpdatedEpochMillis: Long? = null,
    val lastApiUpdatedEpochMillis: Long? = null,
    val lastError: String? = null,
    val isStale: Boolean = false,
) {
    fun latestSourceBadge(): String? {
        val watchAt = lastWatchSnapshot?.receivedAtEpochMillis
        val apiAt = lastApiUpdatedEpochMillis
        return when {
            watchAt == null && apiAt == null -> null
            SourcePriorityMerger.shouldPreferWatch(watchAt, apiAt) -> "⌚"
            else -> "☁"
        }
    }
    fun today(zoneId: ZoneId = ZoneId.systemDefault()): UnifiedDayMetrics? =
        daysByIso[LocalDate.now(zoneId).format(DateTimeFormatter.ISO_LOCAL_DATE)]

    fun forDate(date: LocalDate): UnifiedDayMetrics? =
        daysByIso[date.format(DateTimeFormatter.ISO_LOCAL_DATE)]

    fun recentDays(limit: Int, today: LocalDate = LocalDate.now()): List<UnifiedDayMetrics> {
        val out = mutableListOf<UnifiedDayMetrics>()
        for (i in 0 until limit.coerceIn(1, 30)) {
            val d = today.minusDays(i.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
            out += daysByIso[d] ?: UnifiedDayMetrics(dateIso = d)
        }
        return out
    }

    fun sleepDebtMinutes(goalSeconds: Long, today: LocalDate = LocalDate.now()): Long? {
        val last7 = (0L until 7L).mapNotNull { daysByIso[today.minusDays(it).format(DateTimeFormatter.ISO_LOCAL_DATE)]?.sleepDurationSeconds }
        if (last7.isEmpty()) return null
        val deficitSeconds = last7.sumOf { (goalSeconds - it).coerceAtLeast(0L) }
        return deficitSeconds / 60L
    }

    fun formattedUpdated(zoneId: ZoneId = ZoneId.systemDefault()): String {
        val millis = lastUpdatedEpochMillis ?: return "Never updated"
        val t = Instant.ofEpochMilli(millis).atZone(zoneId).format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))
        return if (isStale) "Old • $t" else "Updated $t"
    }
}
