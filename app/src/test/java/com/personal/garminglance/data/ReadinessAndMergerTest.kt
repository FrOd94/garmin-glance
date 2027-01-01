package com.personal.garminglance.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class ReadinessAndMergerTest {

    private val today = LocalDate.of(2026, 12, 31)

    @Test
    fun `readiness calculator returns null when no signals exist`() {
        val empty = UnifiedDayMetrics(dateIso = today.toString())
        assertNull(ReadinessCalculator.computeRecoveryScore(empty))
        assertNull(ReadinessCalculator.computeActivityScore(empty, UserGoals()))
        assertEquals("No reading", ReadinessCalculator.readinessLabel(null))
    }

    @Test
    fun `readiness calculator weights real watch and API signals accurately`() {
        val high = UnifiedDayMetrics(
            dateIso = today.toString(),
            bodyBatteryLatest = 88,
            sleepScore = 84,
            timeToRecoveryHours = 4,
            stressAvg = 22.0,
            hrvStatus = "BALANCED",
        )
        val score = ReadinessCalculator.computeRecoveryScore(high)
        assertNotNull(score)
        assertTrue("Expected high score >= 80, got $score", score!! >= 80)
        assertEquals("High readiness", ReadinessCalculator.readinessLabel(score))

        val low = UnifiedDayMetrics(
            dateIso = today.toString(),
            bodyBatteryLatest = 18,
            sleepScore = 38,
            timeToRecoveryHours = 44,
            stressAvg = 78.0,
            hrvStatus = "LOW",
        )
        val lowScore = ReadinessCalculator.computeRecoveryScore(low)
        assertNotNull(lowScore)
        assertTrue("Expected low score < 40, got $lowScore", lowScore!! < 40)
        assertEquals("Rest advised", ReadinessCalculator.readinessLabel(lowScore))
    }

    @Test
    fun `activity score reflects user custom goals`() {
        val goals = UserGoals(
            dailyStepsGoal = 10_000,
            dailyDistanceMetersGoal = 8_000.0,
            dailyActiveCaloriesGoal = 500.0,
            dailyFloorsGoal = 10,
        )
        val full = UnifiedDayMetrics(
            dateIso = today.toString(),
            steps = 12_000,
            distanceMeters = 9_500.0,
            activeCalories = 600.0,
            floorsClimbed = 12,
        )
        assertEquals(100, ReadinessCalculator.computeActivityScore(full, goals))

        val half = UnifiedDayMetrics(
            dateIso = today.toString(),
            steps = 5_000,
            distanceMeters = 4_000.0,
            activeCalories = 250.0,
            floorsClimbed = 5,
        )
        assertEquals(50, ReadinessCalculator.computeActivityScore(half, goals))
    }

    @Test
    fun `source priority merger chooses live watch over API over Health Connect and records attribution`() {
        val apiBundle = ParsedGarminDataBundle().apply {
            sleepDaily[today] = SleepRecord(today, score = 77, durationSeconds = 25_200L)
            dailySummaries[today] = DailySummaryRecord(today, steps = 6_000, bodyBatteryLatest = 65, restingHr = 52)
            hrvDaily[today] = HrvRecord(today, lastNightAvg = 61.0, status = "BALANCED")
        }
        val hc = mapOf(
            today.toString() to HealthConnectDayData(
                dateIso = today.toString(),
                steps = 5_900,
                floorsClimbed = 9,
                sleepDurationSeconds = 24_800L,
            )
        )
        val watch = WatchLiveSnapshot(
            watchModel = "fenix847mm",
            batteryPercent = 72,
            timeToRecoveryHours = 12,
            moveBarLevel = 1,
            floorsClimbed = 11,
            respirationRate = 13.8,
            bodyBatteryCurrent = 70,
            stepsToday = 6_450,
            receivedAtEpochMillis = 1_767_110_400_000L,
        )

        val merged = SourcePriorityMerger.mergeDays(
            dates = listOf(today),
            apiBundle = apiBundle,
            healthConnectDays = hc,
            watchSnapshot = watch,
            goals = UserGoals(),
            today = today,
        )
        val day = merged[today.toString()]!!

        // Watch Bridge wins live metrics
        assertEquals(70, day.bodyBatteryLatest)
        assertEquals(DataSourceKind.WATCH_BRIDGE, day.sourceBySignal["bodyBattery"])
        assertEquals(6_450, day.steps)
        assertEquals(DataSourceKind.WATCH_BRIDGE, day.sourceBySignal["steps"])
        assertEquals(11, day.floorsClimbed)
        assertEquals(72, day.watchBatteryPercent)
        assertEquals(12, day.timeToRecoveryHours)
        assertEquals(13.8, day.respirationRate!!, 0.01)

        // Personal API wins Sleep Score, HRV, RHR
        assertEquals(77, day.sleepScore)
        assertEquals(DataSourceKind.PERSONAL_API, day.sourceBySignal["sleepScore"])
        assertEquals(61.0, day.hrvAvg!!, 0.01)
        assertEquals(52, day.restingHr)

        // Computed scores attributed transparently
        assertNotNull(day.computedRecoveryScore)
        assertEquals(DataSourceKind.COMPUTED, day.sourceBySignal["recoveryScore"])
    }

    @Test
    fun `source toggles disable individual sources cleanly`() {
        val apiBundle = ParsedGarminDataBundle().apply {
            dailySummaries[today] = DailySummaryRecord(today, steps = 4_000)
        }
        val hc = mapOf(
            today.toString() to HealthConnectDayData(dateIso = today.toString(), steps = 3_800)
        )
        val merged = SourcePriorityMerger.mergeDays(
            dates = listOf(today),
            apiBundle = apiBundle,
            healthConnectDays = hc,
            watchSnapshot = null,
            goals = UserGoals(),
            today = today,
            settings = DataSourceSettings(personalApiEnabled = false, healthConnectEnabled = true, watchBridgeEnabled = false),
        )
        val day = merged[today.toString()]!!
        assertEquals(3_800, day.steps)
        assertEquals(DataSourceKind.HEALTH_CONNECT, day.sourceBySignal["steps"])
    }

    @Test
    fun `unit system SYSTEM resolves based on locale country`() {
        assertEquals(UnitSystem.IMPERIAL, UnitSystem.SYSTEM.resolve(Locale.US))
        assertEquals(UnitSystem.METRIC, UnitSystem.SYSTEM.resolve(Locale("en", "IN")))
        assertEquals(UnitSystem.METRIC, UnitSystem.SYSTEM.resolve(Locale.UK))
    }

    @Test
    fun `sleep debt calculates 7 day deficit vs goal`() {
        val goal = 8L * 3600L // 8h
        val cache = RichHealthCache(
            daysByIso = mapOf(
                today.toString() to UnifiedDayMetrics(today.toString(), sleepDurationSeconds = 7L * 3600L), // -60m
                today.minusDays(1).toString() to UnifiedDayMetrics(today.minusDays(1).toString(), sleepDurationSeconds = 6L * 3600L + 30L * 60L), // -90m
                today.minusDays(2).toString() to UnifiedDayMetrics(today.minusDays(2).toString(), sleepDurationSeconds = 9L * 3600L), // +0 (no negative debt)
            )
        )
        assertEquals(150L, cache.sleepDebtMinutes(goal, today))
    }

    @Test
    fun `rich health state and settings round trip through JSON`() {
        val state = PersistedAppState(
            settings = AppSettings(
                unitSystem = UnitSystem.SYSTEM,
                recentTimelineDays = 7,
                useWallpaperColors = true,
                goals = UserGoals(dailyStepsGoal = 12_000, dailyFloorsGoal = 15),
                alerts = AlertSettings(lowWatchBatteryEnabled = true, morningBriefEnabled = true),
            ),
            richHealth = RichHealthCache(
                daysByIso = mapOf(today.toString() to UnifiedDayMetrics(today.toString(), sleepScore = 81, watchBatteryPercent = 65)),
                lastWatchSnapshot = WatchLiveSnapshot(watchModel = "fenix847mm", batteryPercent = 65),
            ),
        )
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val decoded = json.decodeFromString<PersistedAppState>(json.encodeToString(state))
        assertEquals(7, decoded.settings.recentTimelineDays)
        assertTrue(decoded.settings.useWallpaperColors)
        assertEquals(12_000, decoded.settings.goals.dailyStepsGoal)
        assertTrue(decoded.settings.alerts.lowWatchBatteryEnabled)
        assertEquals("fenix847mm", decoded.richHealth.lastWatchSnapshot?.watchModel)
        assertEquals(81, decoded.richHealth.daysByIso[today.toString()]?.sleepScore)
    }

    @Test
    fun `smart newest-wins prefers watch when fresh and falls back to API when watch is over 30m stale`() {
        val baseTime = 1_767_110_400_000L
        // Watch newer than API -> watch wins
        assertTrue(SourcePriorityMerger.shouldPreferWatch(baseTime + 60_000L, baseTime))
        // Watch 20 min older than API (within 30m grace) -> watch still wins
        assertTrue(SourcePriorityMerger.shouldPreferWatch(baseTime - 20L * 60_000L, baseTime))
        // Watch 45 min older than API -> API wins
        assertTrue(!SourcePriorityMerger.shouldPreferWatch(baseTime - 45L * 60_000L, baseTime))
        // No watch -> API wins
        assertTrue(!SourcePriorityMerger.shouldPreferWatch(null, baseTime))
        // No API -> watch wins
        assertTrue(SourcePriorityMerger.shouldPreferWatch(baseTime, null))

        // Verify mergeDays actually chooses API when watch snapshot is stale (> 30m older)
        val apiBundle = ParsedGarminDataBundle().apply {
            dailySummaries[today] = DailySummaryRecord(today, steps = 9_100, bodyBatteryLatest = 62)
        }
        val staleWatch = WatchLiveSnapshot(
            stepsToday = 5_000,
            bodyBatteryCurrent = 80,
            receivedAtEpochMillis = baseTime - 45L * 60_000L,
        )
        val merged = SourcePriorityMerger.mergeDays(
            dates = listOf(today),
            apiBundle = apiBundle,
            healthConnectDays = emptyMap(),
            watchSnapshot = staleWatch,
            goals = UserGoals(),
            today = today,
            apiUpdatedAtMillis = baseTime,
        )[today.toString()]!!
        assertEquals(9_100, merged.steps)
        assertEquals(62, merged.bodyBatteryLatest)
        assertEquals(DataSourceKind.PERSONAL_API, merged.sourceBySignal["steps"])
    }
}
