package com.personal.garminglance.data

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.FloorsClimbedRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class HealthConnectReadResult(
    val available: Boolean,
    val granted: Boolean,
    val days: Map<String, HealthConnectDayData> = emptyMap(),
    val workouts: List<WorkoutSummary> = emptyList(),
)

/**
 * Reads Garmin Connect–origin records from Android Health Connect.
 * Strictly filters by `com.garmin.android.apps.connectmobile` so non-Garmin apps
 * (e.g. Samsung Health or phone step counter) never pollute Garmin metrics.
 */
class HealthConnectSource(private val context: Context) {

    fun isAvailable(): Boolean = runCatching {
        HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
    }.getOrDefault(false)

    suspend fun hasPermissions(): Boolean {
        if (!isAvailable()) return false
        return runCatching {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            REQUIRED_READ_PERMISSIONS.any { it in granted }
        }.getOrDefault(false)
    }

    suspend fun readRecent(
        daysBack: Int = 7,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): HealthConnectReadResult {
        if (!isAvailable()) return HealthConnectReadResult(available = false, granted = false)

        return runCatching {
            val client = HealthConnectClient.getOrCreate(context)
            val grantedPerms = client.permissionController.getGrantedPermissions()
            if (REQUIRED_READ_PERMISSIONS.none { it in grantedPerms }) {
                return HealthConnectReadResult(available = true, granted = false)
            }

            val startDate = today.minusDays((daysBack - 1).coerceAtLeast(0).toLong())
            val startInstant = startDate.atStartOfDay(zoneId).toInstant()
            val endInstant = today.plusDays(1).atStartOfDay(zoneId).toInstant()
            val filter = TimeRangeFilter.between(startInstant, endInstant)

            val daysMap = mutableMapOf<String, HealthConnectDayData>()
            fun mutate(date: LocalDate, block: (HealthConnectDayData) -> HealthConnectDayData) {
                val iso = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
                val cur = daysMap[iso] ?: HealthConnectDayData(dateIso = iso)
                daysMap[iso] = block(cur)
            }

            if (HealthPermission.getReadPermission(StepsRecord::class) in grantedPerms) {
                runCatching {
                    val recs = client.readRecords(ReadRecordsRequest(StepsRecord::class, filter)).records
                        .filter { isGarminOrigin(it.metadata.dataOrigin.packageName) }
                    recs.groupBy { it.endTime.atZone(zoneId).toLocalDate() }.forEach { (d, items) ->
                        val total = items.sumOf { it.count }.toInt()
                        if (total > 0) mutate(d) { it.copy(steps = total) }
                    }
                }
            }

            if (HealthPermission.getReadPermission(DistanceRecord::class) in grantedPerms) {
                runCatching {
                    val recs = client.readRecords(ReadRecordsRequest(DistanceRecord::class, filter)).records
                        .filter { isGarminOrigin(it.metadata.dataOrigin.packageName) }
                    recs.groupBy { it.endTime.atZone(zoneId).toLocalDate() }.forEach { (d, items) ->
                        val meters = items.sumOf { it.distance.inMeters }
                        if (meters > 0.0) mutate(d) { it.copy(distanceMeters = meters) }
                    }
                }
            }

            if (HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class) in grantedPerms) {
                runCatching {
                    val recs = client.readRecords(ReadRecordsRequest(ActiveCaloriesBurnedRecord::class, filter)).records
                        .filter { isGarminOrigin(it.metadata.dataOrigin.packageName) }
                    recs.groupBy { it.endTime.atZone(zoneId).toLocalDate() }.forEach { (d, items) ->
                        val kcal = items.sumOf { it.energy.inKilocalories }
                        if (kcal > 0.0) mutate(d) { it.copy(activeCalories = kcal) }
                    }
                }
            }

            if (HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class) in grantedPerms) {
                runCatching {
                    val recs = client.readRecords(ReadRecordsRequest(TotalCaloriesBurnedRecord::class, filter)).records
                        .filter { isGarminOrigin(it.metadata.dataOrigin.packageName) }
                    recs.groupBy { it.endTime.atZone(zoneId).toLocalDate() }.forEach { (d, items) ->
                        val kcal = items.sumOf { it.energy.inKilocalories }
                        if (kcal > 0.0) mutate(d) { it.copy(totalCalories = kcal) }
                    }
                }
            }

            if (HealthPermission.getReadPermission(FloorsClimbedRecord::class) in grantedPerms) {
                runCatching {
                    val recs = client.readRecords(ReadRecordsRequest(FloorsClimbedRecord::class, filter)).records
                        .filter { isGarminOrigin(it.metadata.dataOrigin.packageName) }
                    recs.groupBy { it.endTime.atZone(zoneId).toLocalDate() }.forEach { (d, items) ->
                        val floors = items.sumOf { it.floors }.toInt()
                        if (floors > 0) mutate(d) { it.copy(floorsClimbed = floors) }
                    }
                }
            }

            if (HealthPermission.getReadPermission(HeartRateRecord::class) in grantedPerms) {
                runCatching {
                    val recs = client.readRecords(ReadRecordsRequest(HeartRateRecord::class, filter)).records
                        .filter { isGarminOrigin(it.metadata.dataOrigin.packageName) }
                    recs.groupBy { it.endTime.atZone(zoneId).toLocalDate() }.forEach { (d, items) ->
                        val bpm = items.flatMap { it.samples }.map { it.beatsPerMinute.toInt() }.filter { it in 25..240 }
                        if (bpm.isNotEmpty()) {
                            mutate(d) { it.copy(minHr = bpm.minOrNull(), maxHr = bpm.maxOrNull()) }
                        }
                    }
                }
            }

            if (HealthPermission.getReadPermission(SleepSessionRecord::class) in grantedPerms) {
                runCatching {
                    val recs = client.readRecords(ReadRecordsRequest(SleepSessionRecord::class, filter)).records
                        .filter { isGarminOrigin(it.metadata.dataOrigin.packageName) }
                    recs.groupBy { it.endTime.atZone(zoneId).toLocalDate() }.forEach { (d, sessions) ->
                        val longest = sessions.maxByOrNull {
                            java.time.Duration.between(it.startTime, it.endTime).seconds
                        } ?: return@forEach
                        var deep = 0L
                        var light = 0L
                        var rem = 0L
                        var awake = 0L
                        val segments = longest.stages.mapNotNull { st ->
                            val dur = java.time.Duration.between(st.startTime, st.endTime).seconds.coerceAtLeast(0L)
                            val code = when (st.stage) {
                                SleepSessionRecord.STAGE_TYPE_DEEP -> { deep += dur; 0 }
                                SleepSessionRecord.STAGE_TYPE_LIGHT,
                                SleepSessionRecord.STAGE_TYPE_SLEEPING -> { light += dur; 1 }
                                SleepSessionRecord.STAGE_TYPE_REM -> { rem += dur; 2 }
                                SleepSessionRecord.STAGE_TYPE_AWAKE,
                                SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
                                SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> { awake += dur; 3 }
                                else -> return@mapNotNull null
                            }
                            SleepStageSegment(
                                stage = code,
                                startEpochMillis = st.startTime.toEpochMilli(),
                                endEpochMillis = st.endTime.toEpochMilli(),
                            )
                        }
                        val totalDur = (deep + light + rem).takeIf { it > 0L }
                            ?: java.time.Duration.between(longest.startTime, longest.endTime).seconds.coerceAtLeast(0L)
                        mutate(d) {
                            it.copy(
                                sleepDurationSeconds = totalDur,
                                sleepDeepSeconds = deep.takeIf { v -> v > 0L },
                                sleepLightSeconds = light.takeIf { v -> v > 0L },
                                sleepRemSeconds = rem.takeIf { v -> v > 0L },
                                sleepAwakeSeconds = awake.takeIf { v -> v > 0L },
                                sleepStartEpochMillis = longest.startTime.toEpochMilli(),
                                sleepEndEpochMillis = longest.endTime.toEpochMilli(),
                                sleepStages = segments,
                            )
                        }
                    }
                }
            }

            val workouts = mutableListOf<WorkoutSummary>()
            if (HealthPermission.getReadPermission(ExerciseSessionRecord::class) in grantedPerms) {
                runCatching {
                    val recs = client.readRecords(ReadRecordsRequest(ExerciseSessionRecord::class, filter)).records
                        .filter { isGarminOrigin(it.metadata.dataOrigin.packageName) }
                    recs.sortedByDescending { it.startTime }.take(20).forEach { ex ->
                        val durSec = java.time.Duration.between(ex.startTime, ex.endTime).seconds.toDouble().coerceAtLeast(0.0)
                        val dateIso = ex.startTime.atZone(zoneId).toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE)
                        val typeLabel = exerciseTypeLabel(ex.exerciseType)
                        workouts += WorkoutSummary(
                            id = ex.metadata.id,
                            title = ex.title?.takeIf { it.isNotBlank() } ?: typeLabel,
                            typeKey = typeLabel.lowercase().replace(" ", "_"),
                            dateIso = dateIso,
                            durationSeconds = durSec,
                            source = DataSourceKind.HEALTH_CONNECT,
                        )
                    }
                }
            }

            HealthConnectReadResult(
                available = true,
                granted = true,
                days = daysMap,
                workouts = workouts,
            )
        }.getOrElse {
            HealthConnectReadResult(available = true, granted = false)
        }
    }

    private fun isGarminOrigin(packageName: String): Boolean =
        packageName.equals(GARMIN_CONNECT_PACKAGE, ignoreCase = true) ||
            packageName.contains("garmin", ignoreCase = true)

    private fun exerciseTypeLabel(type: Int): String = when (type) {
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "Running"
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING,
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "Cycling"
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walking"
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "Hiking"
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL,
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> "Swimming"
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "Strength"
        ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "Yoga"
        ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "HIIT"
        else -> "Workout"
    }

    companion object {
        const val GARMIN_CONNECT_PACKAGE = "com.garmin.android.apps.connectmobile"

        val REQUIRED_READ_PERMISSIONS: Set<String> = setOf(
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getReadPermission(DistanceRecord::class),
            HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
            HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
            HealthPermission.getReadPermission(FloorsClimbedRecord::class),
            HealthPermission.getReadPermission(HeartRateRecord::class),
            HealthPermission.getReadPermission(SleepSessionRecord::class),
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        )
    }
}
