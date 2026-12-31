package com.personal.garminglance.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MetricCatalogAndTimeFrameTest {

    private val today = LocalDate.of(2026, 12, 30) // Wednesday

    @Test
    fun `all time frame presets resolve accurately`() {
        assertEquals(DateRange.of(today, today), TimeFrameSpec(TimeFramePreset.TODAY).resolve(today))
        assertEquals(DateRange.of(today.minusDays(1), today.minusDays(1)), TimeFrameSpec(TimeFramePreset.YESTERDAY).resolve(today))
        assertEquals(DateRange.of(LocalDate.of(2026, 12, 28), today), TimeFrameSpec(TimeFramePreset.THIS_WEEK).resolve(today))
        assertEquals(DateRange.of(LocalDate.of(2026, 12, 24), today), TimeFrameSpec(TimeFramePreset.LAST_7_DAYS).resolve(today))
        assertEquals(DateRange.of(LocalDate.of(2026, 12, 1), today), TimeFrameSpec(TimeFramePreset.THIS_MONTH).resolve(today))
        assertEquals(DateRange.of(LocalDate.of(2026, 12, 1), today), TimeFrameSpec(TimeFramePreset.LAST_30_DAYS).resolve(today))
        assertEquals(DateRange.of(LocalDate.of(2026, 1, 1), today), TimeFrameSpec(TimeFramePreset.THIS_YEAR).resolve(today))
        assertEquals(DateRange.of(today.minusDays(13), today), TimeFrameSpec(TimeFramePreset.LAST_N_DAYS, rollingDays = 14).resolve(today))
        // Clamped to 1..365
        assertEquals(DateRange.of(today, today), TimeFrameSpec(TimeFramePreset.LAST_N_DAYS, rollingDays = 0).resolve(today))
        assertEquals(DateRange.of(today.minusDays(364), today), TimeFrameSpec(TimeFramePreset.LAST_N_DAYS, rollingDays = 999).resolve(today))
        // Custom range swaps inverted dates safely
        assertEquals(
            DateRange.of(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 15)),
            TimeFrameSpec(TimeFramePreset.CUSTOM_RANGE, customStartDateIso = "2026-10-15", customEndDateIso = "2026-10-01").resolve(today),
        )
    }

    @Test
    fun `metric formatter handles metric and imperial conversions cleanly`() {
        assertEquals("10.0" to " km", MetricFormatter.format(MetricType.DISTANCE, 10_000.0, null, UnitSystem.METRIC).let { it.value to it.unit })
        assertEquals("6.2" to " mi", MetricFormatter.format(MetricType.DISTANCE, 10_000.0, null, UnitSystem.IMPERIAL).let { it.value to it.unit })

        assertEquals("100" to " m", MetricFormatter.format(MetricType.ACTIVITY_ELEVATION, 100.0, null, UnitSystem.METRIC).let { it.value to it.unit })
        assertEquals("328" to " ft", MetricFormatter.format(MetricType.ACTIVITY_ELEVATION, 100.0, null, UnitSystem.IMPERIAL).let { it.value to it.unit })

        assertEquals("75.0" to " kg", MetricFormatter.format(MetricType.WEIGHT, 75_000.0, null, UnitSystem.METRIC).let { it.value to it.unit })
        assertEquals("165.3" to " lbs", MetricFormatter.format(MetricType.WEIGHT, 75_000.0, null, UnitSystem.IMPERIAL).let { it.value to it.unit })

        assertEquals("2.00" to " L", MetricFormatter.format(MetricType.HYDRATION, 2_000.0, null, UnitSystem.METRIC).let { it.value to it.unit })
        assertEquals("500" to " mL", MetricFormatter.format(MetricType.HYDRATION, 500.0, null, UnitSystem.METRIC).let { it.value to it.unit })
        assertEquals("68" to " oz", MetricFormatter.format(MetricType.HYDRATION, 2_000.0, null, UnitSystem.IMPERIAL).let { it.value to it.unit })

        assertEquals("7h 24m", MetricFormatter.format(MetricType.SLEEP_DURATION, 26_640.0, null, UnitSystem.METRIC).value)
        assertEquals("2h", MetricFormatter.format(MetricType.SLEEP_DURATION, 7_200.0, null, UnitSystem.METRIC).value)
        assertEquals("45m", MetricFormatter.format(MetricType.ACTIVITY_DURATION, 2_700.0, null, UnitSystem.METRIC).value)

        assertEquals("Balanced", MetricFormatter.format(MetricType.HRV_STATUS, null, "BALANCED", UnitSystem.METRIC).value)
        assertEquals("Day 14", MetricFormatter.format(MetricType.CYCLE_DAY, 14.0, null, UnitSystem.METRIC).value)
        assertEquals("+2.5" to " kg", MetricFormatter.format(MetricType.WEIGHT_GOAL_DIFF, 2_500.0, null, UnitSystem.METRIC).let { it.value to it.unit })
        assertEquals("-1.5" to " kg", MetricFormatter.format(MetricType.WEIGHT_GOAL_DIFF, -1_500.0, null, UnitSystem.METRIC).let { it.value to it.unit })
    }

    @Test
    fun `missing and non-finite values always format as double dash`() {
        for (metric in MetricType.entries) {
            assertEquals("Failed for ${metric.name}", "--", MetricFormatter.format(metric, null, null, UnitSystem.METRIC).value)
            if (metric.valueKind != MetricValueKind.TEXT) {
                assertEquals("NaN failed for ${metric.name}", "--", MetricFormatter.format(metric, Double.NaN, null, UnitSystem.METRIC).value)
                assertEquals("Inf failed for ${metric.name}", "--", MetricFormatter.format(metric, Double.POSITIVE_INFINITY, null, UnitSystem.IMPERIAL).value)
            }
        }
    }

    @Test
    fun `every metric category has at least one metric and valid defaults`() {
        for (cat in MetricCategory.entries) {
            val metrics = MetricType.byCategory(cat)
            assertTrue("Category ${cat.name} must not be empty", metrics.isNotEmpty())
            for (m in metrics) {
                assertTrue("${m.name} default agg must be allowed", m.defaultAggregation in m.allowedAggregations)
            }
        }
    }

    @Test
    fun `aggregator computes sum avg min max latest and null on empty`() {
        val sample = listOf(10.0, 20.0, 30.0, 40.0)
        assertEquals(100.0, MetricAggregator.aggregate(sample, AggregationType.SUM)!!, 0.001)
        assertEquals(25.0, MetricAggregator.aggregate(sample, AggregationType.AVG)!!, 0.001)
        assertEquals(10.0, MetricAggregator.aggregate(sample, AggregationType.MIN)!!, 0.001)
        assertEquals(40.0, MetricAggregator.aggregate(sample, AggregationType.MAX)!!, 0.001)
        assertEquals(40.0, MetricAggregator.aggregate(sample, AggregationType.LATEST)!!, 0.001)
        assertNull(MetricAggregator.aggregate(emptyList(), AggregationType.SUM))
    }

    @Test
    fun `widget config starts empty by default and round-trips through JSON`() {
        val emptyCfg = WidgetConfig(appWidgetId = 42)
        assertTrue(emptyCfg.tiles.isEmpty())

        val richState = PersistedAppState(
            settings = AppSettings(unitSystem = UnitSystem.IMPERIAL, syncIntervalMinutes = 60),
            widgetConfigs = mapOf(
                "42" to WidgetConfig(
                    appWidgetId = 42,
                    title = "Morning",
                    defaultTimeFrame = TimeFrameSpec(TimeFramePreset.LAST_7_DAYS),
                    tiles = listOf(
                        WidgetTileConfig(
                            id = "t1",
                            metric = MetricType.ACTIVITY_DISTANCE,
                            timeFrameOverride = TimeFrameSpec(TimeFramePreset.LAST_N_DAYS, rollingDays = 14),
                            aggregationOverride = AggregationType.SUM,
                            activityTypeKey = "running",
                            customLabel = "RUN KM",
                        ),
                        WidgetTileConfig(id = "t2", metric = MetricType.HRV_AVG),
                    ),
                )
            ),
            widgetStates = mapOf(
                "42" to WidgetRenderState(
                    appWidgetId = 42,
                    valuesByTileId = mapOf("t1" to TileValue("t1", numericValue = 42_195.0, subtitle = "Running • Last 14d")),
                    lastUpdatedEpochMillis = 1_767_110_400_000L,
                    isStale = false,
                    hasKeyConfigured = true,
                )
            ),
        )

        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val decoded = json.decodeFromString<PersistedAppState>(json.encodeToString(richState))
        assertEquals(UnitSystem.IMPERIAL, decoded.settings.unitSystem)
        assertEquals(60, decoded.settings.syncIntervalMinutes)
        assertEquals("Morning", decoded.configFor(42)?.title)
        assertEquals(2, decoded.configFor(42)?.tiles?.size)
        assertEquals("running", decoded.configFor(42)?.tiles?.first()?.activityTypeKey)
        assertEquals("RUN KM", decoded.configFor(42)?.tiles?.first()?.effectiveLabel())
        assertEquals(42_195.0, decoded.stateFor(42)?.valuesByTileId?.get("t1")?.numericValue!!, 0.01)
        assertFalse(decoded.stateFor(42)?.isStale == true)
    }
}
