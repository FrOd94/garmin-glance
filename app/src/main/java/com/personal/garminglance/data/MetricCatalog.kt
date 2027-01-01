package com.personal.garminglance.data

import kotlinx.serialization.Serializable
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToInt

@Serializable
enum class MetricCategory(val label: String, val shortLabel: String) {
    DAILY_WELLNESS("Daily & Wellness", "Daily"),
    SLEEP("Sleep", "Sleep"),
    RECOVERY_FITNESS("Recovery & Fitness", "Recovery"),
    ACTIVITIES("Activities", "Activities"),
    WEIGHT_BODY("Weight & Body", "Body"),
    NUTRITION("Nutrition", "Nutrition"),
    WOMENS_HEALTH("Women's Health", "Cycle"),
}

@Serializable
enum class MetricEndpoint(val displayName: String, val isSingleDay: Boolean = false) {
    WATCH_BRIDGE("Watch Bridge (CIQ)", isSingleDay = true),
    COMPUTED("Computed on device", isSingleDay = true),
    SLEEP_DAILY("dailySleep", isSingleDay = true),
    SLEEP_SUMMARIES("dailySleepSummaries", isSingleDay = false),
    DAILY_SUMMARIES("v2/dailysummaries", isSingleDay = false),
    STEPS_DAILY("stats/steps/daily", isSingleDay = false),
    STRESS_DAILY("stats/stress/daily", isSingleDay = false),
    HYDRATION_DAILY("stats/hydration/daily", isSingleDay = false),
    BODY_BATTERY_REPORTS("bodyBattery/reports", isSingleDay = false),
    HEART_RATE_DAILY("dailyHeartRate", isSingleDay = true),
    SPO2_DAILY("spo2acclimation", isSingleDay = true),
    HRV_DAILY("hrv/daily", isSingleDay = false),
    VO2_MAX_DAILY("maxmet/daily", isSingleDay = false),
    FITNESS_AGE("fitnessage/v2", isSingleDay = true),
    ACTIVITIES_SEARCH("activities/search", isSingleDay = false),
    WEIGHT_RANGE("weight/range", isSingleDay = false),
    WEIGHT_GOAL("weightgoal", isSingleDay = false),
    NUTRITION_LOGS("nutrition/food/logs", isSingleDay = true),
    MENSTRUAL_SUMMARY("menstrualcycle/summary", isSingleDay = true),
    MENSTRUAL_DAYVIEW("menstrualcycle/dayview", isSingleDay = true),
}

@Serializable
enum class AggregationType(val label: String, val shortLabel: String) {
    SUM("Sum", "Total"),
    AVG("Average", "Avg"),
    MIN("Minimum", "Min"),
    MAX("Maximum", "Max"),
    LATEST("Latest", "Latest"),
}

@Serializable
enum class UnitSystem(val label: String) {
    SYSTEM("Follows phone system"),
    METRIC("Metric (km, kg, m, mL, °C)"),
    IMPERIAL("Imperial (mi, lbs, ft, oz, °F)");

    fun resolve(locale: Locale = Locale.getDefault()): UnitSystem {
        if (this != SYSTEM) return this
        val country = locale.country.uppercase(Locale.US)
        return if (country in setOf("US", "LR", "MM")) IMPERIAL else METRIC
    }
}

@Serializable
enum class MetricSourceAvailability(val badge: String) {
    WATCH_ONLY("Watch"),
    API_ONLY("API"),
    WATCH_OR_API("Watch/API"),
    API_OR_HC("API/HC"),
    WATCH_OR_HC("Watch/HC"),
    COMPUTED("Computed"),
}

@Serializable
enum class MetricValueKind {
    COUNT,
    DISTANCE_METERS,
    ELEVATION_METERS,
    DURATION_SECONDS,
    CALORIES,
    SCORE_100,
    BPM,
    PERCENT,
    VOLUME_ML,
    WEIGHT_GRAMS,
    GRAMS,
    VO2,
    AGE_YEARS,
    DAYS,
    BMI,
    MINUTES,
    HOURS,
    RESPIRATION,
    TEXT,
}

@Serializable
enum class TimeFramePreset(val label: String, val shortLabel: String) {
    TODAY("Today", "Today"),
    YESTERDAY("Yesterday", "Yesterday"),
    THIS_WEEK("This week (Mon–Today)", "This week"),
    LAST_7_DAYS("Last 7 days", "7d"),
    THIS_MONTH("This month", "This month"),
    LAST_30_DAYS("Last 30 days", "30d"),
    THIS_YEAR("This year", "This year"),
    LAST_N_DAYS("Last N days", "Custom N"),
    CUSTOM_RANGE("Custom date range", "Custom"),
}

@Serializable
data class DateRange(
    val startDateIso: String,
    val endDateIso: String,
) {
    val startDate: LocalDate get() = LocalDate.parse(startDateIso, DateTimeFormatter.ISO_LOCAL_DATE)
    val endDate: LocalDate get() = LocalDate.parse(endDateIso, DateTimeFormatter.ISO_LOCAL_DATE)
    val isSingleDay: Boolean get() = startDateIso == endDateIso

    companion object {
        fun of(start: LocalDate, end: LocalDate): DateRange {
            val s = if (start.isAfter(end)) end else start
            val e = if (start.isAfter(end)) start else end
            return DateRange(
                startDateIso = s.format(DateTimeFormatter.ISO_LOCAL_DATE),
                endDateIso = e.format(DateTimeFormatter.ISO_LOCAL_DATE),
            )
        }
    }
}

@Serializable
data class TimeFrameSpec(
    val preset: TimeFramePreset = TimeFramePreset.TODAY,
    val rollingDays: Int = 7,
    val customStartDateIso: String? = null,
    val customEndDateIso: String? = null,
) {
    fun resolve(today: LocalDate = LocalDate.now()): DateRange {
        return when (preset) {
            TimeFramePreset.TODAY -> DateRange.of(today, today)
            TimeFramePreset.YESTERDAY -> {
                val y = today.minusDays(1)
                DateRange.of(y, y)
            }
            TimeFramePreset.THIS_WEEK -> {
                val mon = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                DateRange.of(mon, today)
            }
            TimeFramePreset.LAST_7_DAYS -> DateRange.of(today.minusDays(6), today)
            TimeFramePreset.THIS_MONTH -> DateRange.of(today.withDayOfMonth(1), today)
            TimeFramePreset.LAST_30_DAYS -> DateRange.of(today.minusDays(29), today)
            TimeFramePreset.THIS_YEAR -> DateRange.of(today.withDayOfYear(1), today)
            TimeFramePreset.LAST_N_DAYS -> {
                val n = rollingDays.coerceIn(1, 365)
                DateRange.of(today.minusDays((n - 1).toLong()), today)
            }
            TimeFramePreset.CUSTOM_RANGE -> {
                val start = customStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today
                val end = customEndDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today
                DateRange.of(start, end)
            }
        }
    }

    fun shortLabel(): String = when (preset) {
        TimeFramePreset.TODAY -> "Today"
        TimeFramePreset.YESTERDAY -> "Yesterday"
        TimeFramePreset.THIS_WEEK -> "Mon–Today"
        TimeFramePreset.LAST_7_DAYS -> "Last 7d"
        TimeFramePreset.THIS_MONTH -> "This month"
        TimeFramePreset.LAST_30_DAYS -> "Last 30d"
        TimeFramePreset.THIS_YEAR -> "This year"
        TimeFramePreset.LAST_N_DAYS -> "Last ${rollingDays.coerceIn(1, 365)}d"
        TimeFramePreset.CUSTOM_RANGE -> {
            val s = customStartDateIso?.takeLast(5) ?: "?"
            val e = customEndDateIso?.takeLast(5) ?: "?"
            "$s–$e"
        }
    }

    companion object {
        val WIDGET_PRESETS: List<TimeFramePreset> = listOf(
            TimeFramePreset.TODAY,
            TimeFramePreset.YESTERDAY,
            TimeFramePreset.THIS_WEEK,
            TimeFramePreset.LAST_7_DAYS,
            TimeFramePreset.THIS_MONTH,
            TimeFramePreset.LAST_30_DAYS,
            TimeFramePreset.THIS_YEAR,
            TimeFramePreset.LAST_N_DAYS,
        )

        val EXPLORER_PRESETS: List<TimeFramePreset> = TimeFramePreset.entries
    }
}

@Serializable
enum class MetricType(
    val category: MetricCategory,
    val displayName: String,
    val shortLabel: String,
    val valueKind: MetricValueKind,
    val defaultAggregation: AggregationType,
    val allowedAggregations: List<AggregationType>,
    val primaryEndpoint: MetricEndpoint,
    val secondaryEndpoints: List<MetricEndpoint> = emptyList(),
    val defaultTimeFrame: TimeFramePreset = TimeFramePreset.TODAY,
    val accentHex: Long,
    val isSingleDayOnly: Boolean = false,
    val supportsActivityFilter: Boolean = false,
) {
    // Daily & Wellness
    STEPS(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Steps",
        shortLabel = "STEPS",
        valueKind = MetricValueKind.COUNT,
        defaultAggregation = AggregationType.SUM,
        allowedAggregations = listOf(AggregationType.SUM, AggregationType.AVG, AggregationType.MIN, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.DAILY_SUMMARIES,
        secondaryEndpoints = listOf(MetricEndpoint.STEPS_DAILY),
        accentHex = 0xFF34D399,
    ),
    DISTANCE(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Step Distance",
        shortLabel = "DISTANCE",
        valueKind = MetricValueKind.DISTANCE_METERS,
        defaultAggregation = AggregationType.SUM,
        allowedAggregations = listOf(AggregationType.SUM, AggregationType.AVG, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.DAILY_SUMMARIES,
        secondaryEndpoints = listOf(MetricEndpoint.STEPS_DAILY),
        defaultTimeFrame = TimeFramePreset.THIS_WEEK,
        accentHex = 0xFF38BDF8,
    ),
    TOTAL_CALORIES(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Total Calories",
        shortLabel = "TOTAL KCAL",
        valueKind = MetricValueKind.CALORIES,
        defaultAggregation = AggregationType.SUM,
        allowedAggregations = listOf(AggregationType.SUM, AggregationType.AVG, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.DAILY_SUMMARIES,
        accentHex = 0xFFFB923C,
    ),
    ACTIVE_CALORIES(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Active Calories",
        shortLabel = "ACTIVE KCAL",
        valueKind = MetricValueKind.CALORIES,
        defaultAggregation = AggregationType.SUM,
        allowedAggregations = listOf(AggregationType.SUM, AggregationType.AVG, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.DAILY_SUMMARIES,
        accentHex = 0xFFF97316,
    ),
    STRESS_AVG(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Stress (Avg)",
        shortLabel = "STRESS",
        valueKind = MetricValueKind.SCORE_100,
        defaultAggregation = AggregationType.AVG,
        allowedAggregations = listOf(AggregationType.AVG, AggregationType.MIN, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.STRESS_DAILY,
        secondaryEndpoints = listOf(MetricEndpoint.DAILY_SUMMARIES),
        accentHex = 0xFFFBBF24,
    ),
    STRESS_MAX(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Stress (Max)",
        shortLabel = "MAX STRESS",
        valueKind = MetricValueKind.SCORE_100,
        defaultAggregation = AggregationType.MAX,
        allowedAggregations = listOf(AggregationType.MAX, AggregationType.AVG, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.STRESS_DAILY,
        secondaryEndpoints = listOf(MetricEndpoint.DAILY_SUMMARIES),
        accentHex = 0xFFF87171,
    ),
    BODY_BATTERY_LATEST(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Body Battery",
        shortLabel = "RECOVERY",
        valueKind = MetricValueKind.SCORE_100,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST, AggregationType.MIN, AggregationType.MAX, AggregationType.AVG),
        primaryEndpoint = MetricEndpoint.DAILY_SUMMARIES,
        secondaryEndpoints = listOf(MetricEndpoint.BODY_BATTERY_REPORTS),
        accentHex = 0xFF34D399,
    ),
    BODY_BATTERY_CHARGED(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Body Battery Charged",
        shortLabel = "BB CHARGED",
        valueKind = MetricValueKind.COUNT,
        defaultAggregation = AggregationType.SUM,
        allowedAggregations = listOf(AggregationType.SUM, AggregationType.AVG, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.BODY_BATTERY_REPORTS,
        accentHex = 0xFF34D399,
    ),
    BODY_BATTERY_DRAINED(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Body Battery Drained",
        shortLabel = "BB DRAINED",
        valueKind = MetricValueKind.COUNT,
        defaultAggregation = AggregationType.SUM,
        allowedAggregations = listOf(AggregationType.SUM, AggregationType.AVG, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.BODY_BATTERY_REPORTS,
        accentHex = 0xFFF87171,
    ),
    RESTING_HR(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Resting Heart Rate",
        shortLabel = "RHR",
        valueKind = MetricValueKind.BPM,
        defaultAggregation = AggregationType.AVG,
        allowedAggregations = listOf(AggregationType.AVG, AggregationType.MIN, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.DAILY_SUMMARIES,
        secondaryEndpoints = listOf(MetricEndpoint.HEART_RATE_DAILY),
        accentHex = 0xFFF87171,
    ),
    MIN_HR(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Min Heart Rate",
        shortLabel = "MIN HR",
        valueKind = MetricValueKind.BPM,
        defaultAggregation = AggregationType.MIN,
        allowedAggregations = listOf(AggregationType.MIN, AggregationType.AVG, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.HEART_RATE_DAILY,
        secondaryEndpoints = listOf(MetricEndpoint.DAILY_SUMMARIES),
        accentHex = 0xFFFB7185,
        isSingleDayOnly = true,
    ),
    MAX_HR(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Max Heart Rate",
        shortLabel = "MAX HR",
        valueKind = MetricValueKind.BPM,
        defaultAggregation = AggregationType.MAX,
        allowedAggregations = listOf(AggregationType.MAX, AggregationType.AVG, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.HEART_RATE_DAILY,
        secondaryEndpoints = listOf(MetricEndpoint.DAILY_SUMMARIES),
        accentHex = 0xFFEF4444,
        isSingleDayOnly = true,
    ),
    SPO2_AVG(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "SpO2 (Avg)",
        shortLabel = "SPO2",
        valueKind = MetricValueKind.PERCENT,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.SPO2_DAILY,
        accentHex = 0xFF38BDF8,
        isSingleDayOnly = true,
    ),
    HYDRATION(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Hydration",
        shortLabel = "HYDRATION",
        valueKind = MetricValueKind.VOLUME_ML,
        defaultAggregation = AggregationType.SUM,
        allowedAggregations = listOf(AggregationType.SUM, AggregationType.AVG, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.HYDRATION_DAILY,
        accentHex = 0xFF22D3EE,
    ),

    // Sleep
    SLEEP_SCORE(
        category = MetricCategory.SLEEP,
        displayName = "Sleep Score",
        shortLabel = "SLEEP",
        valueKind = MetricValueKind.SCORE_100,
        defaultAggregation = AggregationType.AVG,
        allowedAggregations = listOf(AggregationType.AVG, AggregationType.MIN, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.SLEEP_DAILY,
        secondaryEndpoints = listOf(MetricEndpoint.SLEEP_SUMMARIES),
        accentHex = 0xFF8B7CF6,
    ),
    SLEEP_DURATION(
        category = MetricCategory.SLEEP,
        displayName = "Sleep Duration",
        shortLabel = "SLEEP TIME",
        valueKind = MetricValueKind.DURATION_SECONDS,
        defaultAggregation = AggregationType.AVG,
        allowedAggregations = listOf(AggregationType.AVG, AggregationType.SUM, AggregationType.MIN, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.SLEEP_DAILY,
        secondaryEndpoints = listOf(MetricEndpoint.SLEEP_SUMMARIES),
        accentHex = 0xFFA78BFA,
    ),
    SLEEP_DEEP(
        category = MetricCategory.SLEEP,
        displayName = "Deep Sleep",
        shortLabel = "DEEP",
        valueKind = MetricValueKind.DURATION_SECONDS,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST, AggregationType.AVG, AggregationType.SUM),
        primaryEndpoint = MetricEndpoint.SLEEP_DAILY,
        secondaryEndpoints = listOf(MetricEndpoint.SLEEP_SUMMARIES),
        accentHex = 0xFF6366F1,
    ),
    SLEEP_LIGHT(
        category = MetricCategory.SLEEP,
        displayName = "Light Sleep",
        shortLabel = "LIGHT",
        valueKind = MetricValueKind.DURATION_SECONDS,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST, AggregationType.AVG, AggregationType.SUM),
        primaryEndpoint = MetricEndpoint.SLEEP_DAILY,
        secondaryEndpoints = listOf(MetricEndpoint.SLEEP_SUMMARIES),
        accentHex = 0xFF818CF8,
    ),
    SLEEP_REM(
        category = MetricCategory.SLEEP,
        displayName = "REM Sleep",
        shortLabel = "REM",
        valueKind = MetricValueKind.DURATION_SECONDS,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST, AggregationType.AVG, AggregationType.SUM),
        primaryEndpoint = MetricEndpoint.SLEEP_DAILY,
        secondaryEndpoints = listOf(MetricEndpoint.SLEEP_SUMMARIES),
        accentHex = 0xFFC084FC,
    ),
    SLEEP_AWAKE(
        category = MetricCategory.SLEEP,
        displayName = "Awake Time",
        shortLabel = "AWAKE",
        valueKind = MetricValueKind.DURATION_SECONDS,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST, AggregationType.AVG, AggregationType.SUM),
        primaryEndpoint = MetricEndpoint.SLEEP_DAILY,
        secondaryEndpoints = listOf(MetricEndpoint.SLEEP_SUMMARIES),
        accentHex = 0xFFF472B6,
    ),

    // Recovery & Fitness
    HRV_AVG(
        category = MetricCategory.RECOVERY_FITNESS,
        displayName = "HRV (Overnight Avg)",
        shortLabel = "HRV",
        valueKind = MetricValueKind.COUNT,
        defaultAggregation = AggregationType.AVG,
        allowedAggregations = listOf(AggregationType.AVG, AggregationType.MIN, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.HRV_DAILY,
        defaultTimeFrame = TimeFramePreset.TODAY,
        accentHex = 0xFF2DD4BF,
    ),
    HRV_STATUS(
        category = MetricCategory.RECOVERY_FITNESS,
        displayName = "HRV Status",
        shortLabel = "HRV STATUS",
        valueKind = MetricValueKind.TEXT,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.HRV_DAILY,
        accentHex = 0xFF2DD4BF,
    ),
    VO2_MAX(
        category = MetricCategory.RECOVERY_FITNESS,
        displayName = "VO2 Max",
        shortLabel = "VO2 MAX",
        valueKind = MetricValueKind.VO2,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST, AggregationType.AVG, AggregationType.MAX),
        primaryEndpoint = MetricEndpoint.VO2_MAX_DAILY,
        defaultTimeFrame = TimeFramePreset.LAST_30_DAYS,
        accentHex = 0xFF60A5FA,
    ),
    FITNESS_AGE(
        category = MetricCategory.RECOVERY_FITNESS,
        displayName = "Fitness Age",
        shortLabel = "FIT AGE",
        valueKind = MetricValueKind.AGE_YEARS,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.FITNESS_AGE,
        accentHex = 0xFF34D399,
        isSingleDayOnly = true,
    ),

    // Activities
    ACTIVITY_COUNT(
        category = MetricCategory.ACTIVITIES,
        displayName = "Activity Count",
        shortLabel = "WORKOUTS",
        valueKind = MetricValueKind.COUNT,
        defaultAggregation = AggregationType.SUM,
        allowedAggregations = listOf(AggregationType.SUM),
        primaryEndpoint = MetricEndpoint.ACTIVITIES_SEARCH,
        defaultTimeFrame = TimeFramePreset.THIS_WEEK,
        accentHex = 0xFF38BDF8,
        supportsActivityFilter = true,
    ),
    ACTIVITY_DISTANCE(
        category = MetricCategory.ACTIVITIES,
        displayName = "Activity Distance",
        shortLabel = "ACT DIST",
        valueKind = MetricValueKind.DISTANCE_METERS,
        defaultAggregation = AggregationType.SUM,
        allowedAggregations = listOf(AggregationType.SUM, AggregationType.AVG, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.ACTIVITIES_SEARCH,
        defaultTimeFrame = TimeFramePreset.THIS_WEEK,
        accentHex = 0xFF0EA5E9,
        supportsActivityFilter = true,
    ),
    ACTIVITY_DURATION(
        category = MetricCategory.ACTIVITIES,
        displayName = "Activity Duration",
        shortLabel = "ACT TIME",
        valueKind = MetricValueKind.DURATION_SECONDS,
        defaultAggregation = AggregationType.SUM,
        allowedAggregations = listOf(AggregationType.SUM, AggregationType.AVG, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.ACTIVITIES_SEARCH,
        defaultTimeFrame = TimeFramePreset.THIS_WEEK,
        accentHex = 0xFF818CF8,
        supportsActivityFilter = true,
    ),
    ACTIVITY_ELEVATION(
        category = MetricCategory.ACTIVITIES,
        displayName = "Elevation Gain",
        shortLabel = "ELEVATION",
        valueKind = MetricValueKind.ELEVATION_METERS,
        defaultAggregation = AggregationType.SUM,
        allowedAggregations = listOf(AggregationType.SUM, AggregationType.AVG, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.ACTIVITIES_SEARCH,
        defaultTimeFrame = TimeFramePreset.THIS_WEEK,
        accentHex = 0xFF10B981,
        supportsActivityFilter = true,
    ),
    ACTIVITY_CALORIES(
        category = MetricCategory.ACTIVITIES,
        displayName = "Activity Calories",
        shortLabel = "ACT KCAL",
        valueKind = MetricValueKind.CALORIES,
        defaultAggregation = AggregationType.SUM,
        allowedAggregations = listOf(AggregationType.SUM, AggregationType.AVG, AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.ACTIVITIES_SEARCH,
        defaultTimeFrame = TimeFramePreset.THIS_WEEK,
        accentHex = 0xFFFB923C,
        supportsActivityFilter = true,
    ),

    // Weight & Body Composition
    WEIGHT(
        category = MetricCategory.WEIGHT_BODY,
        displayName = "Weight",
        shortLabel = "WEIGHT",
        valueKind = MetricValueKind.WEIGHT_GRAMS,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST, AggregationType.AVG, AggregationType.MIN, AggregationType.MAX),
        primaryEndpoint = MetricEndpoint.WEIGHT_RANGE,
        defaultTimeFrame = TimeFramePreset.LAST_30_DAYS,
        accentHex = 0xFFA3E635,
    ),
    BODY_FAT(
        category = MetricCategory.WEIGHT_BODY,
        displayName = "Body Fat %",
        shortLabel = "BODY FAT",
        valueKind = MetricValueKind.PERCENT,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST, AggregationType.AVG, AggregationType.MIN, AggregationType.MAX),
        primaryEndpoint = MetricEndpoint.WEIGHT_RANGE,
        defaultTimeFrame = TimeFramePreset.LAST_30_DAYS,
        accentHex = 0xFFFACC15,
    ),
    BMI(
        category = MetricCategory.WEIGHT_BODY,
        displayName = "BMI",
        shortLabel = "BMI",
        valueKind = MetricValueKind.BMI,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST, AggregationType.AVG),
        primaryEndpoint = MetricEndpoint.WEIGHT_RANGE,
        defaultTimeFrame = TimeFramePreset.LAST_30_DAYS,
        accentHex = 0xFFBEF264,
    ),
    WEIGHT_GOAL_DIFF(
        category = MetricCategory.WEIGHT_BODY,
        displayName = "Weight to Goal",
        shortLabel = "TO GOAL",
        valueKind = MetricValueKind.WEIGHT_GRAMS,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.WEIGHT_RANGE,
        secondaryEndpoints = listOf(MetricEndpoint.WEIGHT_GOAL),
        defaultTimeFrame = TimeFramePreset.LAST_30_DAYS,
        accentHex = 0xFF4ADE80,
    ),

    // Nutrition
    NUTRITION_CALORIES(
        category = MetricCategory.NUTRITION,
        displayName = "Logged Calories",
        shortLabel = "FOOD KCAL",
        valueKind = MetricValueKind.CALORIES,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.NUTRITION_LOGS,
        accentHex = 0xFFFBBF24,
        isSingleDayOnly = true,
    ),
    NUTRITION_PROTEIN(
        category = MetricCategory.NUTRITION,
        displayName = "Protein",
        shortLabel = "PROTEIN",
        valueKind = MetricValueKind.GRAMS,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.NUTRITION_LOGS,
        accentHex = 0xFF38BDF8,
        isSingleDayOnly = true,
    ),
    NUTRITION_CARBS(
        category = MetricCategory.NUTRITION,
        displayName = "Carbs",
        shortLabel = "CARBS",
        valueKind = MetricValueKind.GRAMS,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.NUTRITION_LOGS,
        accentHex = 0xFFFB923C,
        isSingleDayOnly = true,
    ),
    NUTRITION_FAT(
        category = MetricCategory.NUTRITION,
        displayName = "Fat",
        shortLabel = "FAT",
        valueKind = MetricValueKind.GRAMS,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.NUTRITION_LOGS,
        accentHex = 0xFFE879F9,
        isSingleDayOnly = true,
    ),
    NUTRITION_ENTRIES(
        category = MetricCategory.NUTRITION,
        displayName = "Food Entries",
        shortLabel = "FOOD LOGS",
        valueKind = MetricValueKind.COUNT,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.NUTRITION_LOGS,
        accentHex = 0xFFFDE047,
        isSingleDayOnly = true,
    ),

    // Women's Health
    CYCLE_DAY(
        category = MetricCategory.WOMENS_HEALTH,
        displayName = "Cycle Day",
        shortLabel = "CYCLE DAY",
        valueKind = MetricValueKind.DAYS,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.MENSTRUAL_SUMMARY,
        secondaryEndpoints = listOf(MetricEndpoint.MENSTRUAL_DAYVIEW),
        accentHex = 0xFFF472B6,
        isSingleDayOnly = true,
    ),
    CYCLE_PHASE(
        category = MetricCategory.WOMENS_HEALTH,
        displayName = "Cycle Phase",
        shortLabel = "PHASE",
        valueKind = MetricValueKind.TEXT,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.MENSTRUAL_SUMMARY,
        secondaryEndpoints = listOf(MetricEndpoint.MENSTRUAL_DAYVIEW),
        accentHex = 0xFFEC4899,
        isSingleDayOnly = true,
    ),
    CYCLE_LENGTH(
        category = MetricCategory.WOMENS_HEALTH,
        displayName = "Cycle Length",
        shortLabel = "CYCLE LEN",
        valueKind = MetricValueKind.DAYS,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.MENSTRUAL_SUMMARY,
        accentHex = 0xFFF9A8D4,
        isSingleDayOnly = true,
    ),
    DAYS_UNTIL_PERIOD(
        category = MetricCategory.WOMENS_HEALTH,
        displayName = "Days Until Period",
        shortLabel = "NEXT PERIOD",
        valueKind = MetricValueKind.DAYS,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.MENSTRUAL_SUMMARY,
        accentHex = 0xFFFB7185,
        isSingleDayOnly = true,
    ),

    // Connect IQ Watch Bridge & Computed Metrics
    WATCH_BATTERY(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Watch Battery",
        shortLabel = "WATCH BATT",
        valueKind = MetricValueKind.PERCENT,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.WATCH_BRIDGE,
        accentHex = 0xFF34D399,
        isSingleDayOnly = true,
    ),
    TIME_TO_RECOVERY(
        category = MetricCategory.RECOVERY_FITNESS,
        displayName = "Time to Recovery",
        shortLabel = "REC TIME",
        valueKind = MetricValueKind.HOURS,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.WATCH_BRIDGE,
        accentHex = 0xFF34D399,
        isSingleDayOnly = true,
    ),
    MOVE_BAR(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Move Bar Level",
        shortLabel = "MOVE BAR",
        valueKind = MetricValueKind.COUNT,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.WATCH_BRIDGE,
        accentHex = 0xFFF59E0B,
        isSingleDayOnly = true,
    ),
    FLOORS_CLIMBED(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Floors Climbed",
        shortLabel = "FLOORS",
        valueKind = MetricValueKind.COUNT,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.WATCH_BRIDGE,
        accentHex = 0xFF8B7CF6,
        isSingleDayOnly = true,
    ),
    ACTIVE_MINUTES_DAY(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Active Minutes (Day)",
        shortLabel = "ACTIVE MIN",
        valueKind = MetricValueKind.MINUTES,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.WATCH_BRIDGE,
        accentHex = 0xFFFB923C,
        isSingleDayOnly = true,
    ),
    ACTIVE_MINUTES_WEEK(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Active Minutes (Week)",
        shortLabel = "WEEK MIN",
        valueKind = MetricValueKind.MINUTES,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.WATCH_BRIDGE,
        accentHex = 0xFFF97316,
        isSingleDayOnly = true,
    ),
    RESPIRATION_RATE(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Respiration Rate",
        shortLabel = "RESP",
        valueKind = MetricValueKind.RESPIRATION,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.WATCH_BRIDGE,
        accentHex = 0xFF38BDF8,
        isSingleDayOnly = true,
    ),
    BODY_BATTERY_MIN(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Body Battery (Min)",
        shortLabel = "BB LOW",
        valueKind = MetricValueKind.SCORE_100,
        defaultAggregation = AggregationType.MIN,
        allowedAggregations = listOf(AggregationType.MIN, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.DAILY_SUMMARIES,
        secondaryEndpoints = listOf(MetricEndpoint.BODY_BATTERY_REPORTS),
        accentHex = 0xFFF87171,
        isSingleDayOnly = true,
    ),
    BODY_BATTERY_MAX(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Body Battery (Max)",
        shortLabel = "BB HIGH",
        valueKind = MetricValueKind.SCORE_100,
        defaultAggregation = AggregationType.MAX,
        allowedAggregations = listOf(AggregationType.MAX, AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.DAILY_SUMMARIES,
        secondaryEndpoints = listOf(MetricEndpoint.BODY_BATTERY_REPORTS),
        accentHex = 0xFF34D399,
        isSingleDayOnly = true,
    ),
    COMPUTED_RECOVERY_SCORE(
        category = MetricCategory.RECOVERY_FITNESS,
        displayName = "Recovery Score (Est.)",
        shortLabel = "READINESS",
        valueKind = MetricValueKind.SCORE_100,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.COMPUTED,
        accentHex = 0xFF34D399,
        isSingleDayOnly = true,
    ),
    COMPUTED_ACTIVITY_SCORE(
        category = MetricCategory.DAILY_WELLNESS,
        displayName = "Activity Score (Est.)",
        shortLabel = "ACT SCORE",
        valueKind = MetricValueKind.SCORE_100,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.COMPUTED,
        accentHex = 0xFFFB923C,
        isSingleDayOnly = true,
    ),
    SLEEP_DEBT(
        category = MetricCategory.SLEEP,
        displayName = "Sleep Debt (7-day)",
        shortLabel = "SLEEP DEBT",
        valueKind = MetricValueKind.DURATION_SECONDS,
        defaultAggregation = AggregationType.LATEST,
        allowedAggregations = listOf(AggregationType.LATEST),
        primaryEndpoint = MetricEndpoint.SLEEP_SUMMARIES,
        accentHex = 0xFFC084FC,
        isSingleDayOnly = true,
    );

    val sourceAvailability: MetricSourceAvailability
        get() = when (this) {
            WATCH_BATTERY, TIME_TO_RECOVERY, MOVE_BAR, ACTIVE_MINUTES_DAY, ACTIVE_MINUTES_WEEK, RESPIRATION_RATE ->
                MetricSourceAvailability.WATCH_ONLY
            FLOORS_CLIMBED -> MetricSourceAvailability.WATCH_OR_HC
            COMPUTED_RECOVERY_SCORE, COMPUTED_ACTIVITY_SCORE -> MetricSourceAvailability.COMPUTED
            STEPS, DISTANCE, TOTAL_CALORIES, STRESS_AVG, STRESS_MAX, BODY_BATTERY_LATEST,
            BODY_BATTERY_MIN, BODY_BATTERY_MAX, MIN_HR, MAX_HR, SPO2_AVG ->
                MetricSourceAvailability.WATCH_OR_API
            SLEEP_DURATION, SLEEP_DEEP, SLEEP_LIGHT, SLEEP_REM, SLEEP_AWAKE, SLEEP_DEBT, RESTING_HR, ACTIVE_CALORIES ->
                MetricSourceAvailability.API_OR_HC
            else -> MetricSourceAvailability.API_ONLY
        }

    fun isAvailableFor(settings: DataSourceSettings): Boolean = when (sourceAvailability) {
        MetricSourceAvailability.WATCH_ONLY -> settings.effectiveWatchEnabled()
        MetricSourceAvailability.API_ONLY -> settings.effectiveApiEnabled()
        MetricSourceAvailability.WATCH_OR_API -> settings.effectiveWatchEnabled() || settings.effectiveApiEnabled()
        MetricSourceAvailability.API_OR_HC -> settings.effectiveApiEnabled() || settings.effectiveHcEnabled()
        MetricSourceAvailability.WATCH_OR_HC -> settings.effectiveWatchEnabled() || settings.effectiveHcEnabled()
        MetricSourceAvailability.COMPUTED -> settings.effectiveWatchEnabled() || settings.effectiveApiEnabled() || settings.effectiveHcEnabled()
    }

    fun missingRequirementHint(): String = when (sourceAvailability) {
        MetricSourceAvailability.WATCH_ONLY -> "Needs Watch Bridge"
        MetricSourceAvailability.API_ONLY -> "Needs Personal API"
        MetricSourceAvailability.WATCH_OR_API -> "Needs Watch or API"
        MetricSourceAvailability.API_OR_HC -> "Needs API or Health Connect"
        MetricSourceAvailability.WATCH_OR_HC -> "Needs Watch or Health Connect"
        MetricSourceAvailability.COMPUTED -> "Needs any data source"
    }

    companion object {
        fun byCategory(category: MetricCategory): List<MetricType> =
            entries.filter { it.category == category }
    }
}

data class FormattedMetric(
    val value: String,
    val unit: String = "",
)

object MetricFormatter {
    const val MISSING = "--"
    private const val METERS_PER_MILE = 1609.344
    private const val FEET_PER_METER = 3.28084
    private const val GRAMS_PER_LB = 453.59237
    private const val ML_PER_FL_OZ = 29.5735

    fun format(
        metric: MetricType,
        numericValue: Double?,
        textValue: String?,
        unitSystem: UnitSystem,
    ): FormattedMetric {
        if (metric.valueKind == MetricValueKind.TEXT) {
            val cleaned = textValue?.takeIf { it.isNotBlank() } ?: return FormattedMetric(MISSING)
            val humanized = cleaned
                .replace("_", " ")
                .lowercase(Locale.US)
                .replaceFirstChar { it.titlecase(Locale.US) }
            return FormattedMetric(humanized)
        }

        val v = numericValue ?: return FormattedMetric(MISSING)
        if (!v.isFinite()) return FormattedMetric(MISSING)
        val resolvedUnit = unitSystem.resolve()

        return when (metric.valueKind) {
            MetricValueKind.COUNT -> FormattedMetric(
                NumberFormat.getIntegerInstance(Locale.US).format(v.roundToInt())
            )
            MetricValueKind.DISTANCE_METERS -> {
                if (resolvedUnit == UnitSystem.IMPERIAL) {
                    FormattedMetric(String.format(Locale.US, "%.1f", v / METERS_PER_MILE), " mi")
                } else {
                    FormattedMetric(String.format(Locale.US, "%.1f", v / 1000.0), " km")
                }
            }
            MetricValueKind.ELEVATION_METERS -> {
                if (resolvedUnit == UnitSystem.IMPERIAL) {
                    FormattedMetric(NumberFormat.getIntegerInstance(Locale.US).format((v * FEET_PER_METER).roundToInt()), " ft")
                } else {
                    FormattedMetric(NumberFormat.getIntegerInstance(Locale.US).format(v.roundToInt()), " m")
                }
            }
            MetricValueKind.DURATION_SECONDS -> {
                val totalMin = (v / 60.0).roundToInt().coerceAtLeast(0)
                val h = totalMin / 60
                val m = totalMin % 60
                val text = when {
                    h > 0 && m > 0 -> "${h}h ${m}m"
                    h > 0 -> "${h}h"
                    else -> "${m}m"
                }
                FormattedMetric(text)
            }
            MetricValueKind.CALORIES -> FormattedMetric(
                NumberFormat.getIntegerInstance(Locale.US).format(v.roundToInt()),
                " kcal",
            )
            MetricValueKind.SCORE_100 -> FormattedMetric(
                v.roundToInt().toString(),
                "/100",
            )
            MetricValueKind.BPM -> FormattedMetric(v.roundToInt().toString(), " bpm")
            MetricValueKind.PERCENT -> FormattedMetric(
                if (metric == MetricType.BODY_FAT) String.format(Locale.US, "%.1f", v)
                else v.roundToInt().toString(),
                "%",
            )
            MetricValueKind.VOLUME_ML -> {
                if (resolvedUnit == UnitSystem.IMPERIAL) {
                    FormattedMetric(String.format(Locale.US, "%.0f", v / ML_PER_FL_OZ), " oz")
                } else if (v >= 1000.0) {
                    FormattedMetric(String.format(Locale.US, "%.2f", v / 1000.0), " L")
                } else {
                    FormattedMetric(v.roundToInt().toString(), " mL")
                }
            }
            MetricValueKind.WEIGHT_GRAMS -> {
                val prefix = if (metric == MetricType.WEIGHT_GOAL_DIFF && v > 0) "+" else ""
                if (resolvedUnit == UnitSystem.IMPERIAL) {
                    FormattedMetric(prefix + String.format(Locale.US, "%.1f", v / GRAMS_PER_LB), " lbs")
                } else {
                    FormattedMetric(prefix + String.format(Locale.US, "%.1f", v / 1000.0), " kg")
                }
            }
            MetricValueKind.GRAMS -> FormattedMetric(v.roundToInt().toString(), " g")
            MetricValueKind.VO2 -> FormattedMetric(
                if (v % 1.0 == 0.0) v.roundToInt().toString() else String.format(Locale.US, "%.1f", v),
                "",
            )
            MetricValueKind.AGE_YEARS -> FormattedMetric(String.format(Locale.US, "%.0f", v), " yrs")
            MetricValueKind.DAYS -> {
                if (metric == MetricType.CYCLE_DAY) {
                    FormattedMetric("Day ${v.roundToInt()}")
                } else {
                    FormattedMetric(v.roundToInt().toString(), "d")
                }
            }
            MetricValueKind.BMI -> FormattedMetric(String.format(Locale.US, "%.1f", v))
            MetricValueKind.MINUTES -> FormattedMetric(v.roundToInt().toString(), " min")
            MetricValueKind.HOURS -> FormattedMetric(v.roundToInt().toString(), "h")
            MetricValueKind.RESPIRATION -> FormattedMetric(String.format(Locale.US, "%.1f", v), " br/m")
            MetricValueKind.TEXT -> FormattedMetric(MISSING)
        }
    }
}
