package com.personal.garminglance.data

import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Normalized, unit-consistent records parsed from Garmin Personal API responses.
 * Separating parsing from aggregation lets us deduplicate HTTP calls across widgets
 * and unit-test every calculation cleanly.
 */
data class DailySummaryRecord(
    val date: LocalDate,
    val steps: Int? = null,
    val distanceMeters: Double? = null,
    val totalCalories: Double? = null,
    val activeCalories: Double? = null,
    val stressAvg: Double? = null,
    val stressMax: Double? = null,
    val bodyBatteryLatest: Int? = null,
    val bodyBatteryMin: Int? = null,
    val bodyBatteryMax: Int? = null,
    val bodyBatteryCharged: Int? = null,
    val bodyBatteryDrained: Int? = null,
    val restingHr: Int? = null,
    val minHr: Int? = null,
    val maxHr: Int? = null,
)

data class StepStatsRecord(
    val date: LocalDate,
    val totalSteps: Int? = null,
    val totalDistanceMeters: Double? = null,
    val stepGoal: Int? = null,
)

data class StressRecord(
    val date: LocalDate,
    val avgStress: Double? = null,
    val maxStress: Double? = null,
)

data class HydrationRecord(
    val date: LocalDate,
    val valueMl: Double? = null,
    val goalMl: Double? = null,
)

data class BodyBatteryReportRecord(
    val date: LocalDate,
    val latestValue: Int? = null,
    val minValue: Int? = null,
    val maxValue: Int? = null,
    val charged: Int? = null,
    val drained: Int? = null,
)

data class HeartRateDailyRecord(
    val date: LocalDate,
    val restingHr: Int? = null,
    val minHr: Int? = null,
    val maxHr: Int? = null,
)

data class Spo2Record(
    val date: LocalDate,
    val avgSpo2: Double? = null,
    val lowestSpo2: Double? = null,
)

data class SleepRecord(
    val date: LocalDate,
    val score: Int? = null,
    val durationSeconds: Long? = null,
    val deepSeconds: Long? = null,
    val lightSeconds: Long? = null,
    val remSeconds: Long? = null,
    val awakeSeconds: Long? = null,
)

data class HrvRecord(
    val date: LocalDate,
    val lastNightAvg: Double? = null,
    val weeklyAvg: Double? = null,
    val status: String? = null,
)

data class Vo2Record(
    val date: LocalDate,
    val vo2Max: Double? = null,
)

data class FitnessAgeRecord(
    val date: LocalDate,
    val fitnessAge: Double? = null,
    val chronologicalAge: Double? = null,
)

data class ActivityRecord(
    val id: Long? = null,
    val date: LocalDate,
    val typeKey: String,
    val distanceMeters: Double? = null,
    val durationSeconds: Double? = null,
    val elevationGainMeters: Double? = null,
    val calories: Double? = null,
)

data class WeightRecord(
    val date: LocalDate,
    val weightGrams: Double? = null,
    val bodyFatPct: Double? = null,
    val bmi: Double? = null,
)

data class WeightGoalRecord(
    val goalWeightGrams: Double? = null,
)

data class NutritionRecord(
    val date: LocalDate,
    val calories: Double? = null,
    val proteinGrams: Double? = null,
    val carbsGrams: Double? = null,
    val fatGrams: Double? = null,
    val entryCount: Int? = null,
)

data class CycleRecord(
    val date: LocalDate,
    val cycleDay: Int? = null,
    val phase: String? = null,
    val cycleLengthDays: Int? = null,
    val daysUntilNextPeriod: Int? = null,
)

class ParsedGarminDataBundle {
    val dailySummaries = mutableMapOf<LocalDate, DailySummaryRecord>()
    val stepStats = mutableMapOf<LocalDate, StepStatsRecord>()
    val stressStats = mutableMapOf<LocalDate, StressRecord>()
    val hydrationStats = mutableMapOf<LocalDate, HydrationRecord>()
    val bodyBatteryReports = mutableMapOf<LocalDate, BodyBatteryReportRecord>()
    val heartRateDaily = mutableMapOf<LocalDate, HeartRateDailyRecord>()
    val spo2Daily = mutableMapOf<LocalDate, Spo2Record>()
    val sleepDaily = mutableMapOf<LocalDate, SleepRecord>()
    val sleepSummaries = mutableMapOf<LocalDate, SleepRecord>()
    val hrvDaily = mutableMapOf<LocalDate, HrvRecord>()
    val vo2Daily = mutableMapOf<LocalDate, Vo2Record>()
    val fitnessAgeDaily = mutableMapOf<LocalDate, FitnessAgeRecord>()
    val activities = mutableListOf<ActivityRecord>()
    val weights = mutableListOf<WeightRecord>()
    var weightGoal: WeightGoalRecord? = null
    val nutritionDaily = mutableMapOf<LocalDate, NutritionRecord>()
    val cycleDaily = mutableMapOf<LocalDate, CycleRecord>()
}

/**
 * Pure aggregation engine turning normalized API records into formatted [TileValue]s
 * respecting each tile's time frame, aggregation override, and activity type filter.
 */
object MetricAggregator {

    fun computeTileValue(
        tile: WidgetTileConfig,
        widgetDefaultTimeFrame: TimeFrameSpec,
        bundle: ParsedGarminDataBundle,
        unitSystem: UnitSystem,
        today: LocalDate = LocalDate.now(),
        richHealth: RichHealthCache? = null,
        goals: UserGoals = UserGoals(),
        dataSources: DataSourceSettings = DataSourceSettings(),
    ): TileValue {
        val tf = tile.effectiveTimeFrame(widgetDefaultTimeFrame)
        val range = tf.resolve(today)
        val start = range.startDate
        val end = range.endDate
        val agg = tile.effectiveAggregation()
        val rangeLabel = tf.shortLabel()
        val watchToday = if (dataSources.effectiveWatchEnabled()) richHealth?.lastWatchSnapshot else null
        val richDay = richHealth?.forDate(end)
        val preferWatch = SourcePriorityMerger.shouldPreferWatch(
            watchReceivedAtMillis = watchToday?.receivedAtEpochMillis,
            apiUpdatedAtMillis = richHealth?.lastApiUpdatedEpochMillis,
        )
        val useWatchForEnd = watchToday != null && end == today && preferWatch
        val watchHint = if (!dataSources.effectiveWatchEnabled()) "Enable Watch Bridge" else "Open Glance Bridge"

        return when (tile.metric) {
            MetricType.STEPS -> computeSteps(tile, bundle, start, end, agg, rangeLabel, if (useWatchForEnd) watchToday else null, today)
            MetricType.DISTANCE -> {
                val perDay = mergeDays(start, end) { d ->
                    if (d == today && useWatchForEnd && watchToday?.distanceMetersToday != null) {
                        watchToday.distanceMetersToday
                    } else {
                        bundle.dailySummaries[d]?.distanceMeters ?: bundle.stepStats[d]?.totalDistanceMeters
                    }
                }
                numericTile(tile, perDay, agg, rangeLabel)
            }
            MetricType.TOTAL_CALORIES -> {
                val perDay = mergeDays(start, end) { d ->
                    if (d == today && useWatchForEnd && watchToday?.caloriesToday != null) {
                        watchToday.caloriesToday
                    } else {
                        bundle.dailySummaries[d]?.totalCalories
                    }
                }
                numericTile(tile, perDay, agg, rangeLabel)
            }
            MetricType.ACTIVE_CALORIES -> {
                val perDay = mergeDays(start, end) { bundle.dailySummaries[it]?.activeCalories }
                numericTile(tile, perDay, agg, rangeLabel)
            }
            MetricType.STRESS_AVG -> {
                val perDay = mergeDays(start, end) { d ->
                    if (d == today && useWatchForEnd && watchToday?.stressCurrent != null) {
                        watchToday.stressCurrent.toDouble()
                    } else {
                        bundle.stressStats[d]?.avgStress ?: bundle.dailySummaries[d]?.stressAvg
                    }
                }
                numericTile(tile, perDay, agg, rangeLabel)
            }
            MetricType.STRESS_MAX -> {
                val perDay = mergeDays(start, end) { d ->
                    val watchMax = if (d == today && useWatchForEnd) watchToday?.stressHistory?.maxOfOrNull { it.value } else null
                    bundle.stressStats[d]?.maxStress ?: bundle.dailySummaries[d]?.stressMax ?: watchMax
                }
                numericTile(tile, perDay, agg, rangeLabel)
            }
            MetricType.BODY_BATTERY_LATEST -> computeBodyBattery(tile, bundle, start, end, agg, rangeLabel, if (useWatchForEnd) watchToday else null, today)
            MetricType.BODY_BATTERY_CHARGED -> {
                val perDay = mergeDays(start, end) { d ->
                    (bundle.bodyBatteryReports[d]?.charged ?: bundle.dailySummaries[d]?.bodyBatteryCharged)?.toDouble()
                }
                numericTile(tile, perDay, agg, rangeLabel)
            }
            MetricType.BODY_BATTERY_DRAINED -> {
                val perDay = mergeDays(start, end) { d ->
                    (bundle.bodyBatteryReports[d]?.drained ?: bundle.dailySummaries[d]?.bodyBatteryDrained)?.toDouble()
                }
                numericTile(tile, perDay, agg, rangeLabel)
            }
            MetricType.RESTING_HR -> {
                val perDay = mergeDays(start, end) { d ->
                    (bundle.dailySummaries[d]?.restingHr ?: bundle.heartRateDaily[d]?.restingHr)?.toDouble()
                }
                numericTile(tile, perDay, agg, rangeLabel)
            }
            MetricType.MIN_HR -> {
                val rec = bundle.heartRateDaily[end] ?: bundle.dailySummaries[end]?.let {
                    HeartRateDailyRecord(end, it.restingHr, it.minHr, it.maxHr)
                }
                val v = rec?.minHr?.toDouble()
                TileValue(tile.id, numericValue = v, subtitle = rangeLabel, resolvedRangeLabel = rangeLabel, sampleCount = if (v != null) 1 else 0)
            }
            MetricType.MAX_HR -> {
                val rec = bundle.heartRateDaily[end] ?: bundle.dailySummaries[end]?.let {
                    HeartRateDailyRecord(end, it.restingHr, it.minHr, it.maxHr)
                }
                val v = rec?.maxHr?.toDouble()
                TileValue(tile.id, numericValue = v, subtitle = rangeLabel, resolvedRangeLabel = rangeLabel, sampleCount = if (v != null) 1 else 0)
            }
            MetricType.SPO2_AVG -> {
                val rec = bundle.spo2Daily[end]
                val watchSpo2 = if (useWatchForEnd) watchToday?.spo2Percent else null
                val valSpo2 = watchSpo2 ?: rec?.avgSpo2
                val subtitle = when {
                    watchSpo2 != null -> "Watch • $rangeLabel"
                    rec?.lowestSpo2 != null -> "Low ${rec.lowestSpo2.roundToInt()}% • $rangeLabel"
                    else -> rangeLabel
                }
                TileValue(
                    tileId = tile.id,
                    numericValue = valSpo2,
                    subtitle = subtitle,
                    resolvedRangeLabel = rangeLabel,
                    sampleCount = if (valSpo2 != null) 1 else 0,
                )
            }
            MetricType.HYDRATION -> {
                val perDay = mergeDays(start, end) { bundle.hydrationStats[it]?.valueMl }
                val value = aggregate(perDay, agg)
                val goal = if (range.isSingleDay) bundle.hydrationStats[end]?.goalMl else null
                val progress = if (value != null && goal != null && goal > 0) (value / goal).toFloat().coerceIn(0f, 1f) else null
                val subtitle = when {
                    goal != null && value != null -> "${((value / goal) * 100.0).roundToInt()}% of ${MetricFormatter.format(tile.metric, goal, null, unitSystem).let { it.value + it.unit }}"
                    else -> buildRangeSubtitle(rangeLabel, agg, perDay.size, range.isSingleDay)
                }
                TileValue(tile.id, numericValue = value, secondaryNumericValue = goal, progress = progress, subtitle = subtitle, resolvedRangeLabel = rangeLabel, sampleCount = perDay.size)
            }
            MetricType.SLEEP_SCORE -> computeSleepScore(tile, bundle, start, end, agg, range.isSingleDay, rangeLabel)
            MetricType.SLEEP_DURATION -> computeSleepField(tile, bundle, start, end, agg, range.isSingleDay, rangeLabel) { it.durationSeconds?.toDouble() }
            MetricType.SLEEP_DEEP -> computeSleepField(tile, bundle, start, end, agg, range.isSingleDay, rangeLabel) { it.deepSeconds?.toDouble() }
            MetricType.SLEEP_LIGHT -> computeSleepField(tile, bundle, start, end, agg, range.isSingleDay, rangeLabel) { it.lightSeconds?.toDouble() }
            MetricType.SLEEP_REM -> computeSleepField(tile, bundle, start, end, agg, range.isSingleDay, rangeLabel) { it.remSeconds?.toDouble() }
            MetricType.SLEEP_AWAKE -> computeSleepField(tile, bundle, start, end, agg, range.isSingleDay, rangeLabel) { it.awakeSeconds?.toDouble() }
            MetricType.HRV_AVG -> {
                val perDay = mergeDays(start, end) { bundle.hrvDaily[it]?.lastNightAvg }
                val latestStatus = bundle.hrvDaily.entries
                    .filter { !it.key.isBefore(start) && !it.key.isAfter(end) }
                    .maxByOrNull { it.key }
                    ?.value?.status
                val value = aggregate(perDay, agg)
                val sub = latestStatus?.takeIf { it.isNotBlank() }?.replace("_", " ")?.lowercase(Locale.US)
                    ?.replaceFirstChar { it.titlecase(Locale.US) }
                    ?.let { if (range.isSingleDay) it else "$it • $rangeLabel" }
                    ?: buildRangeSubtitle(rangeLabel, agg, perDay.size, range.isSingleDay)
                TileValue(tile.id, numericValue = value, subtitle = sub, resolvedRangeLabel = rangeLabel, sampleCount = perDay.size)
            }
            MetricType.HRV_STATUS -> {
                val status = bundle.hrvDaily.entries
                    .filter { !it.key.isBefore(start) && !it.key.isAfter(end) }
                    .maxByOrNull { it.key }
                    ?.value?.status
                TileValue(tile.id, textValue = status, subtitle = rangeLabel, resolvedRangeLabel = rangeLabel, sampleCount = if (status != null) 1 else 0)
            }
            MetricType.VO2_MAX -> {
                val perDay = mergeDays(start, end) { bundle.vo2Daily[it]?.vo2Max }
                numericTile(tile, perDay, agg, rangeLabel, showSingleDayDefault = true)
            }
            MetricType.FITNESS_AGE -> {
                val rec = bundle.fitnessAgeDaily[end]
                val sub = rec?.chronologicalAge?.let { "Age ${it.roundToInt()} • $rangeLabel" } ?: rangeLabel
                TileValue(tile.id, numericValue = rec?.fitnessAge, subtitle = sub, resolvedRangeLabel = rangeLabel, sampleCount = if (rec?.fitnessAge != null) 1 else 0)
            }
            MetricType.ACTIVITY_COUNT,
            MetricType.ACTIVITY_DISTANCE,
            MetricType.ACTIVITY_DURATION,
            MetricType.ACTIVITY_ELEVATION,
            MetricType.ACTIVITY_CALORIES -> computeActivity(tile, bundle, start, end, agg, rangeLabel)
            MetricType.WEIGHT -> {
                val vals = bundle.weights
                    .filter { !it.date.isBefore(start) && !it.date.isAfter(end) }
                    .sortedBy { it.date }
                    .mapNotNull { it.weightGrams }
                numericTile(tile, vals, agg, rangeLabel, showSingleDayDefault = true)
            }
            MetricType.BODY_FAT -> {
                val vals = bundle.weights
                    .filter { !it.date.isBefore(start) && !it.date.isAfter(end) }
                    .sortedBy { it.date }
                    .mapNotNull { it.bodyFatPct }
                numericTile(tile, vals, agg, rangeLabel, showSingleDayDefault = true)
            }
            MetricType.BMI -> {
                val vals = bundle.weights
                    .filter { !it.date.isBefore(start) && !it.date.isAfter(end) }
                    .sortedBy { it.date }
                    .mapNotNull { it.bmi }
                numericTile(tile, vals, agg, rangeLabel, showSingleDayDefault = true)
            }
            MetricType.WEIGHT_GOAL_DIFF -> {
                val latestWeight = bundle.weights
                    .filter { !it.date.isBefore(start) && !it.date.isAfter(end) }
                    .sortedBy { it.date }
                    .mapNotNull { it.weightGrams }
                    .lastOrNull()
                val goal = bundle.weightGoal?.goalWeightGrams
                val diff = if (latestWeight != null && goal != null) latestWeight - goal else null
                val sub = goal?.let {
                    val gFmt = MetricFormatter.format(MetricType.WEIGHT, it, null, unitSystem)
                    "Goal ${gFmt.value}${gFmt.unit}"
                } ?: rangeLabel
                TileValue(tile.id, numericValue = diff, secondaryNumericValue = goal, subtitle = sub, resolvedRangeLabel = rangeLabel, sampleCount = if (diff != null) 1 else 0)
            }
            MetricType.NUTRITION_CALORIES -> nutritionTile(tile, bundle.nutritionDaily[end], rangeLabel) { it.calories }
            MetricType.NUTRITION_PROTEIN -> nutritionTile(tile, bundle.nutritionDaily[end], rangeLabel) { it.proteinGrams }
            MetricType.NUTRITION_CARBS -> nutritionTile(tile, bundle.nutritionDaily[end], rangeLabel) { it.carbsGrams }
            MetricType.NUTRITION_FAT -> nutritionTile(tile, bundle.nutritionDaily[end], rangeLabel) { it.fatGrams }
            MetricType.NUTRITION_ENTRIES -> nutritionTile(tile, bundle.nutritionDaily[end], rangeLabel) { it.entryCount?.toDouble() }
            MetricType.CYCLE_DAY -> {
                val rec = bundle.cycleDaily[end]
                val sub = rec?.phase?.replace("_", " ")?.lowercase(Locale.US)?.replaceFirstChar { it.titlecase(Locale.US) } ?: rangeLabel
                TileValue(tile.id, numericValue = rec?.cycleDay?.toDouble(), subtitle = sub, resolvedRangeLabel = rangeLabel, sampleCount = if (rec?.cycleDay != null) 1 else 0)
            }
            MetricType.CYCLE_PHASE -> {
                val rec = bundle.cycleDaily[end]
                val sub = rec?.cycleDay?.let { "Day $it" } ?: rangeLabel
                TileValue(tile.id, textValue = rec?.phase, subtitle = sub, resolvedRangeLabel = rangeLabel, sampleCount = if (rec?.phase != null) 1 else 0)
            }
            MetricType.CYCLE_LENGTH -> {
                val rec = bundle.cycleDaily[end]
                TileValue(tile.id, numericValue = rec?.cycleLengthDays?.toDouble(), subtitle = rangeLabel, resolvedRangeLabel = rangeLabel, sampleCount = if (rec?.cycleLengthDays != null) 1 else 0)
            }
            MetricType.DAYS_UNTIL_PERIOD -> {
                val rec = bundle.cycleDaily[end]
                TileValue(tile.id, numericValue = rec?.daysUntilNextPeriod?.toDouble(), subtitle = rangeLabel, resolvedRangeLabel = rangeLabel, sampleCount = if (rec?.daysUntilNextPeriod != null) 1 else 0)
            }
            MetricType.WATCH_BATTERY -> {
                val batt = watchToday?.batteryPercent ?: richDay?.watchBatteryPercent
                val sub = when {
                    batt == null -> watchHint
                    watchToday?.isCharging == true || richDay?.watchCharging == true -> "Charging"
                    else -> watchToday?.watchModel ?: "Watch"
                }
                TileValue(tile.id, numericValue = batt?.toDouble(), subtitle = sub, resolvedRangeLabel = rangeLabel, sampleCount = if (batt != null) 1 else 0)
            }
            MetricType.TIME_TO_RECOVERY -> {
                val hrs = watchToday?.timeToRecoveryHours ?: richDay?.timeToRecoveryHours
                val sub = if (hrs == null) watchHint else if (hrs == 0) "Fully recovered" else "Hours left"
                TileValue(tile.id, numericValue = hrs?.toDouble(), subtitle = sub, resolvedRangeLabel = rangeLabel, sampleCount = if (hrs != null) 1 else 0)
            }
            MetricType.MOVE_BAR -> {
                val lv = watchToday?.moveBarLevel ?: richDay?.moveBarLevel
                val sub = if (lv == null) watchHint else ReadinessCalculator.moveBarLabel(lv)
                TileValue(tile.id, numericValue = lv?.toDouble(), subtitle = sub, resolvedRangeLabel = rangeLabel, sampleCount = if (lv != null) 1 else 0)
            }
            MetricType.FLOORS_CLIMBED -> {
                val fl = watchToday?.floorsClimbed ?: richDay?.floorsClimbed
                val goal = watchToday?.floorsGoal ?: goals.dailyFloorsGoal
                val prog = if (fl != null && goal > 0) (fl.toFloat() / goal.toFloat()).coerceIn(0f, 1f) else null
                val sub = if (fl == null) watchHint else "Goal $goal"
                TileValue(tile.id, numericValue = fl?.toDouble(), secondaryNumericValue = goal.toDouble(), progress = prog, subtitle = sub, resolvedRangeLabel = rangeLabel, sampleCount = if (fl != null) 1 else 0)
            }
            MetricType.ACTIVE_MINUTES_DAY -> {
                val min = watchToday?.activeMinutesDay ?: richDay?.activeMinutes
                TileValue(tile.id, numericValue = min?.toDouble(), subtitle = if (min == null) watchHint else rangeLabel, resolvedRangeLabel = rangeLabel, sampleCount = if (min != null) 1 else 0)
            }
            MetricType.ACTIVE_MINUTES_WEEK -> {
                val min = watchToday?.activeMinutesWeek
                TileValue(tile.id, numericValue = min?.toDouble(), subtitle = if (min == null) watchHint else "This week", resolvedRangeLabel = rangeLabel, sampleCount = if (min != null) 1 else 0)
            }
            MetricType.RESPIRATION_RATE -> {
                val resp = watchToday?.respirationRate ?: richDay?.respirationRate
                TileValue(tile.id, numericValue = resp, subtitle = if (resp == null) watchHint else "Breaths/min", resolvedRangeLabel = rangeLabel, sampleCount = if (resp != null) 1 else 0)
            }
            MetricType.BODY_BATTERY_MIN -> {
                val v = bundle.dailySummaries[end]?.bodyBatteryMin ?: bundle.bodyBatteryReports[end]?.minValue ?: richDay?.bodyBatteryMin
                TileValue(tile.id, numericValue = v?.toDouble(), subtitle = if (v == null) "No reading" else rangeLabel, resolvedRangeLabel = rangeLabel, sampleCount = if (v != null) 1 else 0)
            }
            MetricType.BODY_BATTERY_MAX -> {
                val v = bundle.dailySummaries[end]?.bodyBatteryMax ?: bundle.bodyBatteryReports[end]?.maxValue ?: richDay?.bodyBatteryMax
                TileValue(tile.id, numericValue = v?.toDouble(), subtitle = if (v == null) "No reading" else rangeLabel, resolvedRangeLabel = rangeLabel, sampleCount = if (v != null) 1 else 0)
            }
            MetricType.COMPUTED_RECOVERY_SCORE -> {
                val v = richDay?.computedRecoveryScore
                TileValue(tile.id, numericValue = v?.toDouble(), subtitle = ReadinessCalculator.readinessLabel(v), resolvedRangeLabel = rangeLabel, sampleCount = if (v != null) 1 else 0)
            }
            MetricType.COMPUTED_ACTIVITY_SCORE -> {
                val v = richDay?.computedActivityScore
                TileValue(tile.id, numericValue = v?.toDouble(), subtitle = if (v == null) "No data" else "Goal progress", resolvedRangeLabel = rangeLabel, sampleCount = if (v != null) 1 else 0)
            }
            MetricType.SLEEP_DEBT -> {
                val goal = goals.sleepDurationSecondsGoal
                val debtMin = richHealth?.sleepDebtMinutes(goal, today) ?: run {
                    val last7 = (0L until 7L).mapNotNull {
                        val d = today.minusDays(it)
                        bundle.sleepSummaries[d]?.durationSeconds ?: bundle.sleepDaily[d]?.durationSeconds
                    }
                    if (last7.isEmpty()) null else last7.sumOf { (goal - it).coerceAtLeast(0L) } / 60L
                }
                TileValue(tile.id, numericValue = debtMin?.times(60.0), subtitle = if (debtMin == null) "No sleep history" else "7-day deficit", resolvedRangeLabel = "7d", sampleCount = if (debtMin != null) 1 else 0)
            }
        }
    }

    /**
     * Evaluates a tile strictly from locally cached [RichHealthCache] / [WatchLiveSnapshot]
     * (used in Watch Only mode and whenever a live Connect IQ packet arrives!).
     */
    fun computeFromRichCache(
        tile: WidgetTileConfig,
        widgetDefaultTimeFrame: TimeFrameSpec,
        richHealth: RichHealthCache,
        goals: UserGoals,
        dataSources: DataSourceSettings,
        today: LocalDate = LocalDate.now(),
    ): TileValue {
        val syntheticBundle = ParsedGarminDataBundle()
        richHealth.daysByIso.values.forEach { d ->
            val date = runCatching { LocalDate.parse(d.dateIso) }.getOrNull() ?: return@forEach
            syntheticBundle.dailySummaries[date] = DailySummaryRecord(
                date = date,
                steps = d.steps,
                distanceMeters = d.distanceMeters,
                totalCalories = d.totalCalories,
                activeCalories = d.activeCalories,
                stressAvg = d.stressAvg,
                stressMax = d.stressMax,
                bodyBatteryLatest = d.bodyBatteryLatest,
                bodyBatteryMin = d.bodyBatteryMin,
                bodyBatteryMax = d.bodyBatteryMax,
                bodyBatteryCharged = d.bodyBatteryCharged,
                bodyBatteryDrained = d.bodyBatteryDrained,
                restingHr = d.restingHr,
                minHr = d.minHr,
                maxHr = d.maxHr,
            )
            if (d.stepGoal != null || d.steps != null || d.distanceMeters != null) {
                syntheticBundle.stepStats[date] = StepStatsRecord(date, d.steps, d.distanceMeters, d.stepGoal)
            }
            if (d.spo2Avg != null) syntheticBundle.spo2Daily[date] = Spo2Record(date, d.spo2Avg)
            if (d.sleepScore != null || d.sleepDurationSeconds != null) {
                syntheticBundle.sleepDaily[date] = SleepRecord(
                    date, d.sleepScore, d.sleepDurationSeconds, d.sleepDeepSeconds, d.sleepLightSeconds, d.sleepRemSeconds, d.sleepAwakeSeconds
                )
            }
            if (d.hrvAvg != null || d.hrvStatus != null) {
                syntheticBundle.hrvDaily[date] = HrvRecord(date, d.hrvAvg, status = d.hrvStatus)
            }
            if (d.vo2Max != null) syntheticBundle.vo2Daily[date] = Vo2Record(date, d.vo2Max)
            if (d.fitnessAge != null) syntheticBundle.fitnessAgeDaily[date] = FitnessAgeRecord(date, d.fitnessAge)
            if (d.hydrationMl != null) syntheticBundle.hydrationStats[date] = HydrationRecord(date, d.hydrationMl)
        }
        return computeTileValue(
            tile = tile,
            widgetDefaultTimeFrame = widgetDefaultTimeFrame,
            bundle = syntheticBundle,
            unitSystem = UnitSystem.METRIC,
            today = today,
            richHealth = richHealth,
            goals = goals,
            dataSources = dataSources,
        )
    }

    private fun computeSteps(
        tile: WidgetTileConfig,
        bundle: ParsedGarminDataBundle,
        start: LocalDate,
        end: LocalDate,
        agg: AggregationType,
        rangeLabel: String,
        watchToday: WatchLiveSnapshot?,
        today: LocalDate,
    ): TileValue {
        val perDay = mergeDays(start, end) { d ->
            if (d == today && watchToday?.stepsToday != null) {
                watchToday.stepsToday.toDouble()
            } else {
                (bundle.dailySummaries[d]?.steps ?: bundle.stepStats[d]?.totalSteps)?.toDouble()
            }
        }
        val value = aggregate(perDay, agg)
        val isSingle = start == end
        val goal = if (isSingle) bundle.stepStats[end]?.stepGoal else null
        val progress = if (value != null && goal != null && goal > 0) (value / goal).toFloat().coerceIn(0f, 1f) else null
        val subtitle = if (isSingle && goal != null && value != null) {
            val pct = ((value / goal) * 100.0).roundToInt()
            "$pct% of ${NumberFormat.getIntegerInstance(Locale.US).format(goal)}"
        } else {
            buildRangeSubtitle(rangeLabel, agg, perDay.size, isSingle)
        }
        return TileValue(
            tileId = tile.id,
            numericValue = value,
            secondaryNumericValue = goal?.toDouble(),
            subtitle = subtitle,
            progress = progress,
            resolvedRangeLabel = rangeLabel,
            sampleCount = perDay.size,
        )
    }

    private fun computeBodyBattery(
        tile: WidgetTileConfig,
        bundle: ParsedGarminDataBundle,
        start: LocalDate,
        end: LocalDate,
        agg: AggregationType,
        rangeLabel: String,
        watchToday: WatchLiveSnapshot?,
        today: LocalDate,
    ): TileValue {
        val perDay = mergeDays(start, end) { d ->
            if (d == today && watchToday?.bodyBatteryCurrent != null) {
                watchToday.bodyBatteryCurrent.toDouble()
            } else {
                (bundle.dailySummaries[d]?.bodyBatteryLatest ?: bundle.bodyBatteryReports[d]?.latestValue)?.toDouble()
            }
        }
        val value = aggregate(perDay, agg)
        val isSingle = start == end
        val latestDay = bundle.dailySummaries[end]
        val latestReport = bundle.bodyBatteryReports[end]
        val minVal = latestDay?.bodyBatteryMin ?: latestReport?.minValue
            ?: if (end == today) watchToday?.bodyBatteryHistory?.minOfOrNull { it.value.toInt() } else null
        val maxVal = latestDay?.bodyBatteryMax ?: latestReport?.maxValue
            ?: if (end == today) watchToday?.bodyBatteryHistory?.maxOfOrNull { it.value.toInt() } else null
        val subtitle = when {
            value == null -> "No reading"
            isSingle && minVal != null && maxVal != null -> "Low $minVal • High $maxVal"
            else -> buildRangeSubtitle(rangeLabel, agg, perDay.size, isSingle)
        }
        return TileValue(
            tileId = tile.id,
            numericValue = value,
            subtitle = subtitle,
            resolvedRangeLabel = rangeLabel,
            sampleCount = perDay.size,
        )
    }

    private fun computeSleepScore(
        tile: WidgetTileConfig,
        bundle: ParsedGarminDataBundle,
        start: LocalDate,
        end: LocalDate,
        agg: AggregationType,
        isSingle: Boolean,
        rangeLabel: String,
    ): TileValue {
        val perDay = mergeDays(start, end) { d ->
            (bundle.sleepSummaries[d]?.score ?: bundle.sleepDaily[d]?.score)?.toDouble()
        }
        val value = aggregate(perDay, agg)
        val singleDur = if (isSingle) {
            bundle.sleepDaily[end]?.durationSeconds ?: bundle.sleepSummaries[end]?.durationSeconds
        } else null
        val subtitle = when {
            singleDur != null -> MetricFormatter.format(MetricType.SLEEP_DURATION, singleDur.toDouble(), null, UnitSystem.METRIC).value
            value == null -> "No data"
            else -> buildRangeSubtitle(rangeLabel, agg, perDay.size, isSingle)
        }
        return TileValue(
            tileId = tile.id,
            numericValue = value,
            secondaryNumericValue = singleDur?.toDouble(),
            subtitle = subtitle,
            resolvedRangeLabel = rangeLabel,
            sampleCount = perDay.size,
        )
    }

    private fun computeSleepField(
        tile: WidgetTileConfig,
        bundle: ParsedGarminDataBundle,
        start: LocalDate,
        end: LocalDate,
        agg: AggregationType,
        isSingle: Boolean,
        rangeLabel: String,
        extractor: (SleepRecord) -> Double?,
    ): TileValue {
        val perDay = mergeDays(start, end) { d ->
            bundle.sleepDaily[d]?.let(extractor) ?: bundle.sleepSummaries[d]?.let(extractor)
        }
        val value = aggregate(perDay, agg)
        val subtitle = if (value == null) "No data" else buildRangeSubtitle(rangeLabel, agg, perDay.size, isSingle)
        return TileValue(
            tileId = tile.id,
            numericValue = value,
            subtitle = subtitle,
            resolvedRangeLabel = rangeLabel,
            sampleCount = perDay.size,
        )
    }

    private fun computeActivity(
        tile: WidgetTileConfig,
        bundle: ParsedGarminDataBundle,
        start: LocalDate,
        end: LocalDate,
        agg: AggregationType,
        rangeLabel: String,
    ): TileValue {
        val filterKey = tile.activityTypeKey.lowercase(Locale.US)
        val filtered = bundle.activities
            .filter { !it.date.isBefore(start) && !it.date.isAfter(end) }
            .filter { filterKey == ActivityTypeOption.ALL.key || it.typeKey.equals(filterKey, ignoreCase = true) }
            .sortedBy { it.date }

        val typeLabel = if (filterKey == ActivityTypeOption.ALL.key) null else filterKey.replace("_", " ")
            .replaceFirstChar { it.titlecase(Locale.US) }

        if (tile.metric == MetricType.ACTIVITY_COUNT) {
            val count = filtered.size.toDouble()
            val sub = listOfNotNull(typeLabel, rangeLabel).joinToString(" • ")
            return TileValue(
                tileId = tile.id,
                numericValue = count,
                subtitle = sub,
                resolvedRangeLabel = rangeLabel,
                sampleCount = filtered.size,
            )
        }

        val values = filtered.mapNotNull {
            when (tile.metric) {
                MetricType.ACTIVITY_DISTANCE -> it.distanceMeters
                MetricType.ACTIVITY_DURATION -> it.durationSeconds
                MetricType.ACTIVITY_ELEVATION -> it.elevationGainMeters
                MetricType.ACTIVITY_CALORIES -> it.calories
                else -> null
            }
        }
        val value = aggregate(values, agg)
        val baseSub = if (typeLabel != null) "$typeLabel • $rangeLabel" else buildRangeSubtitle(rangeLabel, agg, values.size, start == end)
        return TileValue(
            tileId = tile.id,
            numericValue = value,
            subtitle = baseSub,
            resolvedRangeLabel = rangeLabel,
            sampleCount = values.size,
        )
    }

    private fun nutritionTile(
        tile: WidgetTileConfig,
        record: NutritionRecord?,
        rangeLabel: String,
        extractor: (NutritionRecord) -> Double?,
    ): TileValue {
        val value = record?.let(extractor)
        return TileValue(
            tileId = tile.id,
            numericValue = value,
            subtitle = if (value == null) "No logs • $rangeLabel" else rangeLabel,
            resolvedRangeLabel = rangeLabel,
            sampleCount = if (value != null) 1 else 0,
        )
    }

    private fun numericTile(
        tile: WidgetTileConfig,
        values: List<Double>,
        agg: AggregationType,
        rangeLabel: String,
        showSingleDayDefault: Boolean = false,
    ): TileValue {
        val value = aggregate(values, agg)
        val sub = if (value == null) "No data" else buildRangeSubtitle(rangeLabel, agg, values.size, showSingleDayDefault && values.size <= 1)
        return TileValue(
            tileId = tile.id,
            numericValue = value,
            subtitle = sub,
            resolvedRangeLabel = rangeLabel,
            sampleCount = values.size,
        )
    }

    private fun mergeDays(
        start: LocalDate,
        end: LocalDate,
        selector: (LocalDate) -> Double?,
    ): List<Double> {
        val out = mutableListOf<Double>()
        var cursor = start
        while (!cursor.isAfter(end)) {
            val v = selector(cursor)
            if (v != null && v.isFinite()) out += v
            cursor = cursor.plusDays(1)
        }
        return out
    }

    fun aggregate(values: List<Double>, aggregation: AggregationType): Double? {
        if (values.isEmpty()) return null
        return when (aggregation) {
            AggregationType.SUM -> values.sum()
            AggregationType.AVG -> values.average()
            AggregationType.MIN -> values.minOrNull()
            AggregationType.MAX -> values.maxOrNull()
            AggregationType.LATEST -> values.lastOrNull()
        }
    }

    private fun buildRangeSubtitle(
        rangeLabel: String,
        agg: AggregationType,
        count: Int,
        isSingleDay: Boolean,
    ): String {
        if (isSingleDay || count <= 1) return rangeLabel
        return "${agg.shortLabel} • $rangeLabel"
    }
}
