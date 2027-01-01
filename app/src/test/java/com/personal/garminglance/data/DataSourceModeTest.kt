package com.personal.garminglance.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DataSourceModeTest {

    private val today = LocalDate.of(2027, 1, 1)

    @Test
    fun `watch only mode filters API only metrics and keeps watch and computed metrics`() {
        val watchOnly = DataSourceSettings(mode = DataSourceMode.WATCH_ONLY, healthConnectEnabled = false)
        assertTrue(MetricType.WATCH_BATTERY.isAvailableFor(watchOnly))
        assertTrue(MetricType.TIME_TO_RECOVERY.isAvailableFor(watchOnly))
        assertTrue(MetricType.MOVE_BAR.isAvailableFor(watchOnly))
        assertTrue(MetricType.FLOORS_CLIMBED.isAvailableFor(watchOnly))
        assertTrue(MetricType.ACTIVE_MINUTES_DAY.isAvailableFor(watchOnly))
        assertTrue(MetricType.ACTIVE_MINUTES_WEEK.isAvailableFor(watchOnly))
        assertTrue(MetricType.RESPIRATION_RATE.isAvailableFor(watchOnly))
        assertTrue(MetricType.BODY_BATTERY_LATEST.isAvailableFor(watchOnly))
        assertTrue(MetricType.SPO2_AVG.isAvailableFor(watchOnly))
        assertTrue(MetricType.STEPS.isAvailableFor(watchOnly))
        assertTrue(MetricType.COMPUTED_RECOVERY_SCORE.isAvailableFor(watchOnly))

        // API-only metrics are unavailable in Watch Only mode
        assertFalse(MetricType.SLEEP_SCORE.isAvailableFor(watchOnly))
        assertFalse(MetricType.HRV_AVG.isAvailableFor(watchOnly))
        assertFalse(MetricType.VO2_MAX.isAvailableFor(watchOnly))
        assertFalse(MetricType.WEIGHT.isAvailableFor(watchOnly))
        assertFalse(MetricType.NUTRITION_CALORIES.isAvailableFor(watchOnly))
        assertFalse(MetricType.CYCLE_DAY.isAvailableFor(watchOnly))
    }

    @Test
    fun `fetch planner makes zero HTTP requests for watch only and computed metrics`() {
        val reqs = listOf(
            TileFetchRequest(WidgetTileConfig(id = "wb", metric = MetricType.WATCH_BATTERY), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "rt", metric = MetricType.TIME_TO_RECOVERY), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "mb", metric = MetricType.MOVE_BAR), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "fl", metric = MetricType.FLOORS_CLIMBED), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "am", metric = MetricType.ACTIVE_MINUTES_DAY), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "rp", metric = MetricType.RESPIRATION_RATE), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "cr", metric = MetricType.COMPUTED_RECOVERY_SCORE), TimeFrameSpec(TimeFramePreset.TODAY)),
        )
        assertTrue(FetchPlanner.plan(reqs, today).isEmpty())
    }

    @Test
    fun `computeFromRichCache populates all watch metrics and formats cleanly`() {
        val watch = WatchLiveSnapshot(
            watchModel = "fenix847mm",
            batteryPercent = 84,
            timeToRecoveryHours = 6,
            moveBarLevel = 0,
            floorsClimbed = 12,
            floorsGoal = 10,
            activeMinutesDay = 45,
            activeMinutesWeek = 210,
            respirationRate = 14.2,
            spo2Percent = 98.0,
            bodyBatteryCurrent = 79,
            stepsToday = 8_500,
        )
        val cache = RichHealthCache(
            daysByIso = SourcePriorityMerger.mergeDays(
                dates = listOf(today),
                apiBundle = null,
                healthConnectDays = emptyMap(),
                watchSnapshot = watch,
                goals = UserGoals(),
                today = today,
                settings = DataSourceSettings(mode = DataSourceMode.WATCH_ONLY),
            ),
            lastWatchSnapshot = watch,
        )

        val settings = DataSourceSettings(mode = DataSourceMode.WATCH_ONLY)
        val batt = MetricAggregator.computeFromRichCache(WidgetTileConfig("1", MetricType.WATCH_BATTERY), TimeFrameSpec(), cache, UserGoals(), settings, today)
        assertEquals(84.0, batt.numericValue!!, 0.01)
        assertEquals("84", MetricFormatter.format(MetricType.WATCH_BATTERY, batt.numericValue, null, UnitSystem.METRIC).value)

        val rec = MetricAggregator.computeFromRichCache(WidgetTileConfig("2", MetricType.TIME_TO_RECOVERY), TimeFrameSpec(), cache, UserGoals(), settings, today)
        assertEquals("6", MetricFormatter.format(MetricType.TIME_TO_RECOVERY, rec.numericValue, null, UnitSystem.METRIC).value)
        assertEquals("h", MetricFormatter.format(MetricType.TIME_TO_RECOVERY, rec.numericValue, null, UnitSystem.METRIC).unit)

        val resp = MetricAggregator.computeFromRichCache(WidgetTileConfig("3", MetricType.RESPIRATION_RATE), TimeFrameSpec(), cache, UserGoals(), settings, today)
        assertEquals("14.2", MetricFormatter.format(MetricType.RESPIRATION_RATE, resp.numericValue, null, UnitSystem.METRIC).value)

        val floors = MetricAggregator.computeFromRichCache(WidgetTileConfig("4", MetricType.FLOORS_CLIMBED), TimeFrameSpec(), cache, UserGoals(), settings, today)
        assertEquals(12.0, floors.numericValue!!, 0.01)
        assertEquals(1f, floors.progress!!, 0.01f)
    }

    @Test
    fun `missing watch data returns actionable hint when Watch Bridge enabled or disabled`() {
        val emptyCache = RichHealthCache()
        val enabledHint = MetricAggregator.computeFromRichCache(
            WidgetTileConfig("1", MetricType.WATCH_BATTERY), TimeFrameSpec(), emptyCache, UserGoals(),
            DataSourceSettings(mode = DataSourceMode.WATCH_ONLY), today,
        )
        assertEquals("Open Glance Bridge", enabledHint.subtitle)

        val disabledHint = MetricAggregator.computeFromRichCache(
            WidgetTileConfig("1", MetricType.WATCH_BATTERY), TimeFrameSpec(), emptyCache, UserGoals(),
            DataSourceSettings(mode = DataSourceMode.API_ONLY), today,
        )
        assertEquals("Enable Watch Bridge", disabledHint.subtitle)
    }

    @Test
    fun `hybrid mode prioritizes live watch values over older Personal API bundle values`() {
        val apiBundle = ParsedGarminDataBundle().apply {
            dailySummaries[today] = DailySummaryRecord(today, steps = 556, bodyBatteryLatest = 80, bodyBatteryMin = 21, bodyBatteryMax = 84)
            stepStats[today] = StepStatsRecord(today, totalSteps = 556, stepGoal = 9940)
        }
        val watch = WatchLiveSnapshot(
            watchModel = "fenix847mm",
            stepsToday = 869,
            bodyBatteryCurrent = 76,
            stressCurrent = 48,
            distanceMetersToday = 739.6,
        )
        val cache = RichHealthCache(lastWatchSnapshot = watch)
        val hybrid = DataSourceSettings(mode = DataSourceMode.HYBRID)

        val steps = MetricAggregator.computeTileValue(
            WidgetTileConfig("s", MetricType.STEPS), TimeFrameSpec(TimeFramePreset.TODAY),
            apiBundle, UnitSystem.METRIC, today, cache, UserGoals(), hybrid,
        )
        assertEquals(869.0, steps.numericValue!!, 0.01)
        assertEquals(9940.0, steps.secondaryNumericValue!!, 0.01) // keeps API step goal!

        val bb = MetricAggregator.computeTileValue(
            WidgetTileConfig("b", MetricType.BODY_BATTERY_LATEST), TimeFrameSpec(TimeFramePreset.TODAY),
            apiBundle, UnitSystem.METRIC, today, cache, UserGoals(), hybrid,
        )
        assertEquals(76.0, bb.numericValue!!, 0.01)
        assertEquals("Low 21 • High 84", bb.subtitle) // keeps API min/max!
    }
}
