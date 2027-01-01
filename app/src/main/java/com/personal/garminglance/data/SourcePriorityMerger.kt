package com.personal.garminglance.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Merges the 3 data sources using transparent per-signal priority:
 * 1. Connect IQ Watch Bridge: Watch Battery, Time to Recovery, Move Bar, Floors, Active Minutes, Respiration, intraday curves
 * 2. Garmin Personal API: Sleep Score/Stages, HRV, VO2 Max, Fitness Age, Stress, Body Battery, Steps, Distance, Calories
 * 3. Health Connect (Garmin-filtered): Fallback/supplement for sleep stages/window, workouts, steps, distance, calories, floors, HR
 *
 * Every populated signal records its winning [DataSourceKind] in [UnifiedDayMetrics.sourceBySignal]
 * for the "Where data comes from" transparency screen.
 */
object SourcePriorityMerger {
    /**
     * Prefers live Watch Bridge whenever it is newer than the last Personal API sync,
     * OR within 30 minutes of it (since watch readings are closer to real-time).
     * Falls back to Personal API when the watch snapshot is stale (> 30 min older than API).
     */
    const val WATCH_FRESHNESS_GRACE_MILLIS = 30L * 60L * 1000L

    fun shouldPreferWatch(
        watchReceivedAtMillis: Long?,
        apiUpdatedAtMillis: Long?,
    ): Boolean {
        if (apiUpdatedAtMillis == null) return true
        if (watchReceivedAtMillis == null) return false
        return (apiUpdatedAtMillis - watchReceivedAtMillis) <= WATCH_FRESHNESS_GRACE_MILLIS
    }

    fun mergeDays(
        dates: List<LocalDate>,
        apiBundle: ParsedGarminDataBundle?,
        healthConnectDays: Map<String, HealthConnectDayData>,
        watchSnapshot: WatchLiveSnapshot?,
        goals: UserGoals,
        today: LocalDate = LocalDate.now(),
        settings: DataSourceSettings = DataSourceSettings(),
        apiUpdatedAtMillis: Long? = null,
    ): Map<String, UnifiedDayMetrics> {
        val result = mutableMapOf<String, UnifiedDayMetrics>()
        val preferWatchToday = settings.effectiveWatchEnabled() &&
            shouldPreferWatch(watchSnapshot?.receivedAtEpochMillis, apiUpdatedAtMillis)

        for (date in dates) {
            val iso = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
            val isToday = date == today
            val watch = if (settings.effectiveWatchEnabled() && isToday) watchSnapshot else null
            val hc = if (settings.effectiveHcEnabled()) healthConnectDays[iso] else null
            val apiSum = if (settings.effectiveApiEnabled()) apiBundle?.dailySummaries?.get(date) else null
            val apiSteps = if (settings.effectiveApiEnabled()) apiBundle?.stepStats?.get(date) else null
            val apiStress = if (settings.effectiveApiEnabled()) apiBundle?.stressStats?.get(date) else null
            val apiHydro = if (settings.effectiveApiEnabled()) apiBundle?.hydrationStats?.get(date) else null
            val apiBb = if (settings.effectiveApiEnabled()) apiBundle?.bodyBatteryReports?.get(date) else null
            val apiHr = if (settings.effectiveApiEnabled()) apiBundle?.heartRateDaily?.get(date) else null
            val apiSpo2 = if (settings.effectiveApiEnabled()) apiBundle?.spo2Daily?.get(date) else null
            val apiSleep = if (settings.effectiveApiEnabled()) {
                apiBundle?.sleepDaily?.get(date) ?: apiBundle?.sleepSummaries?.get(date)
            } else null
            val apiHrv = if (settings.effectiveApiEnabled()) apiBundle?.hrvDaily?.get(date) else null
            val apiVo2 = if (settings.effectiveApiEnabled()) apiBundle?.vo2Daily?.get(date) else null
            val apiFitAge = if (settings.effectiveApiEnabled()) apiBundle?.fitnessAgeDaily?.get(date) else null

            val sources = mutableMapOf<String, DataSourceKind>()

            fun <T> pick(
                signalKey: String,
                watchVal: T? = null,
                apiVal: T? = null,
                hcVal: T? = null,
            ): T? = when {
                isToday && preferWatchToday && watchVal != null -> { sources[signalKey] = DataSourceKind.WATCH_BRIDGE; watchVal }
                apiVal != null -> { sources[signalKey] = DataSourceKind.PERSONAL_API; apiVal }
                watchVal != null -> { sources[signalKey] = DataSourceKind.WATCH_BRIDGE; watchVal }
                hcVal != null -> { sources[signalKey] = DataSourceKind.HEALTH_CONNECT; hcVal }
                else -> null
            }

            fun <T> pickApiFirst(
                signalKey: String,
                apiVal: T? = null,
                watchVal: T? = null,
                hcVal: T? = null,
            ): T? = when {
                apiVal != null -> { sources[signalKey] = DataSourceKind.PERSONAL_API; apiVal }
                watchVal != null -> { sources[signalKey] = DataSourceKind.WATCH_BRIDGE; watchVal }
                hcVal != null -> { sources[signalKey] = DataSourceKind.HEALTH_CONNECT; hcVal }
                else -> null
            }

            val bbHistory = watch?.bodyBatteryHistory.orEmpty()
            val stressHistory = watch?.stressHistory.orEmpty()

            val stressMinFromHist = stressHistory.minOfOrNull { it.value }
            val stressMaxFromHist = stressHistory.maxOfOrNull { it.value }

            val base = UnifiedDayMetrics(
                dateIso = iso,
                sleepScore = pickApiFirst("sleepScore", apiVal = apiSleep?.score),
                sleepDurationSeconds = pickApiFirst("sleepDuration", apiVal = apiSleep?.durationSeconds, hcVal = hc?.sleepDurationSeconds),
                sleepDeepSeconds = pickApiFirst("sleepDeep", apiVal = apiSleep?.deepSeconds, hcVal = hc?.sleepDeepSeconds),
                sleepLightSeconds = pickApiFirst("sleepLight", apiVal = apiSleep?.lightSeconds, hcVal = hc?.sleepLightSeconds),
                sleepRemSeconds = pickApiFirst("sleepRem", apiVal = apiSleep?.remSeconds, hcVal = hc?.sleepRemSeconds),
                sleepAwakeSeconds = pickApiFirst("sleepAwake", apiVal = apiSleep?.awakeSeconds, hcVal = hc?.sleepAwakeSeconds),
                sleepStartEpochMillis = hc?.sleepStartEpochMillis,
                sleepEndEpochMillis = hc?.sleepEndEpochMillis,
                sleepStages = hc?.sleepStages.orEmpty(),
                bodyBatteryLatest = pick("bodyBattery", watchVal = watch?.bodyBatteryCurrent, apiVal = apiSum?.bodyBatteryLatest ?: apiBb?.latestValue),
                bodyBatteryMin = apiSum?.bodyBatteryMin ?: apiBb?.minValue ?: bbHistory.minOfOrNull { it.value.toInt() },
                bodyBatteryMax = apiSum?.bodyBatteryMax ?: apiBb?.maxValue ?: bbHistory.maxOfOrNull { it.value.toInt() },
                bodyBatteryCharged = apiBb?.charged ?: apiSum?.bodyBatteryCharged,
                bodyBatteryDrained = apiBb?.drained ?: apiSum?.bodyBatteryDrained,
                bodyBatteryHistory = bbHistory,
                stressAvg = pick("stress", watchVal = watch?.stressCurrent?.toDouble(), apiVal = apiStress?.avgStress ?: apiSum?.stressAvg),
                stressMin = stressMinFromHist,
                stressMax = apiStress?.maxStress ?: apiSum?.stressMax ?: stressMaxFromHist,
                stressHistory = stressHistory,
                restingHr = pickApiFirst("restingHr", apiVal = apiSum?.restingHr ?: apiHr?.restingHr, hcVal = hc?.restingHr),
                minHr = pickApiFirst("minHr", apiVal = apiHr?.minHr ?: apiSum?.minHr, hcVal = hc?.minHr),
                maxHr = pickApiFirst("maxHr", apiVal = apiHr?.maxHr ?: apiSum?.maxHr, hcVal = hc?.maxHr),
                spo2Avg = pick("spo2", watchVal = watch?.spo2Percent, apiVal = apiSpo2?.avgSpo2),
                respirationRate = pick("respiration", watchVal = watch?.respirationRate),
                hrvAvg = pickApiFirst("hrv", apiVal = apiHrv?.lastNightAvg),
                hrvStatus = apiHrv?.status,
                vo2Max = pickApiFirst("vo2Max", apiVal = apiVo2?.vo2Max),
                fitnessAge = pickApiFirst("fitnessAge", apiVal = apiFitAge?.fitnessAge),
                timeToRecoveryHours = pick("recoveryTime", watchVal = watch?.timeToRecoveryHours),
                steps = pick("steps", watchVal = watch?.stepsToday, apiVal = apiSum?.steps ?: apiSteps?.totalSteps, hcVal = hc?.steps),
                stepGoal = apiSteps?.stepGoal ?: goals.dailyStepsGoal,
                distanceMeters = pick("distance", watchVal = watch?.distanceMetersToday, apiVal = apiSum?.distanceMeters ?: apiSteps?.totalDistanceMeters, hcVal = hc?.distanceMeters),
                totalCalories = pickApiFirst("totalCalories", apiVal = apiSum?.totalCalories, watchVal = watch?.caloriesToday, hcVal = hc?.totalCalories),
                activeCalories = pickApiFirst("activeCalories", apiVal = apiSum?.activeCalories, hcVal = hc?.activeCalories),
                floorsClimbed = pick("floors", watchVal = watch?.floorsClimbed, hcVal = hc?.floorsClimbed),
                activeMinutes = pick("activeMinutes", watchVal = watch?.activeMinutesDay),
                moveBarLevel = pick("moveBar", watchVal = watch?.moveBarLevel),
                hydrationMl = pickApiFirst("hydration", apiVal = apiHydro?.valueMl),
                watchBatteryPercent = pick("watchBattery", watchVal = watch?.batteryPercent),
                watchCharging = watch?.isCharging == true,
                sourceBySignal = sources,
            )

            val recoveryScore = ReadinessCalculator.computeRecoveryScore(base)
            val activityScore = ReadinessCalculator.computeActivityScore(base, goals)
            if (recoveryScore != null) sources["recoveryScore"] = DataSourceKind.COMPUTED
            if (activityScore != null) sources["activityScore"] = DataSourceKind.COMPUTED

            result[iso] = base.copy(
                computedRecoveryScore = recoveryScore,
                computedActivityScore = activityScore,
                sourceBySignal = sources,
            )
        }

        return result
    }
}
