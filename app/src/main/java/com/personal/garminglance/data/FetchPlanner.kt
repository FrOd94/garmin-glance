package com.personal.garminglance.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class TileFetchRequest(
    val tile: WidgetTileConfig,
    val widgetDefaultTimeFrame: TimeFrameSpec,
)

data class EndpointRequest(
    val endpoint: MetricEndpoint,
    val range: DateRange,
)

/**
 * Computes the minimal deduplicated set of HTTP requests needed to satisfy
 * any collection of tiles (across all placed widgets or the Explorer tab).
 */
object FetchPlanner {
    private const val MAX_MERGE_SPAN_DAYS = 92L

    fun plan(
        requests: List<TileFetchRequest>,
        today: LocalDate = LocalDate.now(),
    ): List<EndpointRequest> {
        val raw = mutableListOf<EndpointRequest>()

        for (req in requests) {
            val range = req.tile.effectiveTimeFrame(req.widgetDefaultTimeFrame).resolve(today)
            val endOnly = DateRange.of(range.endDate, range.endDate)
            val metric = req.tile.metric

            when (metric) {
                MetricType.SLEEP_SCORE,
                MetricType.SLEEP_DURATION,
                MetricType.SLEEP_DEEP,
                MetricType.SLEEP_LIGHT,
                MetricType.SLEEP_REM,
                MetricType.SLEEP_AWAKE -> {
                    if (range.isSingleDay) {
                        raw += EndpointRequest(MetricEndpoint.SLEEP_DAILY, endOnly)
                    } else {
                        raw += EndpointRequest(MetricEndpoint.SLEEP_SUMMARIES, range)
                    }
                }
                MetricType.STEPS -> {
                    raw += EndpointRequest(MetricEndpoint.DAILY_SUMMARIES, range)
                    if (range.isSingleDay) {
                        raw += EndpointRequest(MetricEndpoint.STEPS_DAILY, endOnly)
                    }
                }
                MetricType.DISTANCE -> {
                    raw += EndpointRequest(MetricEndpoint.DAILY_SUMMARIES, range)
                    raw += EndpointRequest(MetricEndpoint.STEPS_DAILY, range)
                }
                MetricType.TOTAL_CALORIES,
                MetricType.ACTIVE_CALORIES -> {
                    raw += EndpointRequest(MetricEndpoint.DAILY_SUMMARIES, range)
                }
                MetricType.STRESS_AVG,
                MetricType.STRESS_MAX -> {
                    raw += EndpointRequest(MetricEndpoint.STRESS_DAILY, range)
                    raw += EndpointRequest(MetricEndpoint.DAILY_SUMMARIES, range)
                }
                MetricType.BODY_BATTERY_LATEST -> {
                    raw += EndpointRequest(MetricEndpoint.DAILY_SUMMARIES, range)
                    raw += EndpointRequest(MetricEndpoint.BODY_BATTERY_REPORTS, range)
                }
                MetricType.BODY_BATTERY_CHARGED,
                MetricType.BODY_BATTERY_DRAINED -> {
                    raw += EndpointRequest(MetricEndpoint.BODY_BATTERY_REPORTS, range)
                }
                MetricType.RESTING_HR -> {
                    raw += EndpointRequest(MetricEndpoint.DAILY_SUMMARIES, range)
                    if (range.isSingleDay) {
                        raw += EndpointRequest(MetricEndpoint.HEART_RATE_DAILY, endOnly)
                    }
                }
                MetricType.MIN_HR,
                MetricType.MAX_HR -> {
                    raw += EndpointRequest(MetricEndpoint.HEART_RATE_DAILY, endOnly)
                    raw += EndpointRequest(MetricEndpoint.DAILY_SUMMARIES, endOnly)
                }
                MetricType.SPO2_AVG -> {
                    raw += EndpointRequest(MetricEndpoint.SPO2_DAILY, endOnly)
                }
                MetricType.HYDRATION -> {
                    raw += EndpointRequest(MetricEndpoint.HYDRATION_DAILY, range)
                }
                MetricType.HRV_AVG,
                MetricType.HRV_STATUS -> {
                    raw += EndpointRequest(MetricEndpoint.HRV_DAILY, range)
                }
                MetricType.VO2_MAX -> {
                    raw += EndpointRequest(MetricEndpoint.VO2_MAX_DAILY, range)
                }
                MetricType.FITNESS_AGE -> {
                    raw += EndpointRequest(MetricEndpoint.FITNESS_AGE, endOnly)
                }
                MetricType.ACTIVITY_COUNT,
                MetricType.ACTIVITY_DISTANCE,
                MetricType.ACTIVITY_DURATION,
                MetricType.ACTIVITY_ELEVATION,
                MetricType.ACTIVITY_CALORIES -> {
                    raw += EndpointRequest(MetricEndpoint.ACTIVITIES_SEARCH, range)
                }
                MetricType.WEIGHT,
                MetricType.BODY_FAT,
                MetricType.BMI -> {
                    raw += EndpointRequest(MetricEndpoint.WEIGHT_RANGE, range)
                }
                MetricType.WEIGHT_GOAL_DIFF -> {
                    raw += EndpointRequest(MetricEndpoint.WEIGHT_RANGE, range)
                    raw += EndpointRequest(MetricEndpoint.WEIGHT_GOAL, range)
                }
                MetricType.NUTRITION_CALORIES,
                MetricType.NUTRITION_PROTEIN,
                MetricType.NUTRITION_CARBS,
                MetricType.NUTRITION_FAT,
                MetricType.NUTRITION_ENTRIES -> {
                    raw += EndpointRequest(MetricEndpoint.NUTRITION_LOGS, endOnly)
                }
                MetricType.CYCLE_DAY,
                MetricType.CYCLE_PHASE -> {
                    raw += EndpointRequest(MetricEndpoint.MENSTRUAL_SUMMARY, endOnly)
                    raw += EndpointRequest(MetricEndpoint.MENSTRUAL_DAYVIEW, endOnly)
                }
                MetricType.CYCLE_LENGTH,
                MetricType.DAYS_UNTIL_PERIOD -> {
                    raw += EndpointRequest(MetricEndpoint.MENSTRUAL_SUMMARY, endOnly)
                }
                MetricType.WATCH_BATTERY,
                MetricType.TIME_TO_RECOVERY,
                MetricType.MOVE_BAR,
                MetricType.FLOORS_CLIMBED,
                MetricType.ACTIVE_MINUTES_DAY,
                MetricType.ACTIVE_MINUTES_WEEK,
                MetricType.RESPIRATION_RATE,
                MetricType.COMPUTED_RECOVERY_SCORE,
                MetricType.COMPUTED_ACTIVITY_SCORE -> {
                    // Supplied by Watch Bridge / Health Connect / local computation (no Personal API HTTP call).
                }
                MetricType.BODY_BATTERY_MIN,
                MetricType.BODY_BATTERY_MAX -> {
                    raw += EndpointRequest(MetricEndpoint.DAILY_SUMMARIES, range)
                    raw += EndpointRequest(MetricEndpoint.BODY_BATTERY_REPORTS, range)
                }
                MetricType.SLEEP_DEBT -> {
                    raw += EndpointRequest(MetricEndpoint.SLEEP_SUMMARIES, DateRange.of(today.minusDays(6), today))
                }
            }
        }

        // Deduplicate & merge per endpoint
        val grouped = raw.groupBy { it.endpoint }
        val result = mutableListOf<EndpointRequest>()
        for ((endpoint, items) in grouped) {
            if (endpoint.isSingleDay) {
                items.map { it.range.endDateIso }.distinct().sorted().forEach { iso ->
                    result += EndpointRequest(endpoint, DateRange(iso, iso))
                }
            } else {
                val sorted = items.map { it.range }.distinct().sortedBy { it.startDate }
                val merged = mutableListOf<DateRange>()
                for (candidate in sorted) {
                    val last = merged.lastOrNull()
                    if (last == null) {
                        merged += candidate
                    } else {
                        val contains = !candidate.startDate.isBefore(last.startDate) && !candidate.endDate.isAfter(last.endDate)
                        val overlapsOrTouches = !candidate.startDate.isAfter(last.endDate.plusDays(1))
                        val unionStart = if (candidate.startDate.isBefore(last.startDate)) candidate.startDate else last.startDate
                        val unionEnd = if (candidate.endDate.isAfter(last.endDate)) candidate.endDate else last.endDate
                        val unionSpan = ChronoUnit.DAYS.between(unionStart, unionEnd) + 1
                        if (contains) {
                            // Already covered by last
                        } else if (overlapsOrTouches && unionSpan <= MAX_MERGE_SPAN_DAYS) {
                            merged[merged.lastIndex] = DateRange.of(unionStart, unionEnd)
                        } else {
                            merged += candidate
                        }
                    }
                }
                merged.forEach { result += EndpointRequest(endpoint, it) }
            }
        }

        return result
    }
}
