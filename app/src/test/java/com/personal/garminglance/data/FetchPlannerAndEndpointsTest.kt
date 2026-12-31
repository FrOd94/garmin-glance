package com.personal.garminglance.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.util.Base64

class FetchPlannerAndEndpointsTest {

    private lateinit var server: MockWebServer
    private val fixedNowSec = 1_767_110_400L
    private val today = LocalDate.of(2026, 12, 30) // Wednesday

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun makeJwt(expEpochSeconds: Long): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"RS256","typ":"JWT"}""".toByteArray())
        val payload = enc.encodeToString("""{"exp":$expEpochSeconds}""".toByteArray())
        return "$header.$payload.sig"
    }

    private fun client(): GarminApiClient = GarminApiClient(
        baseUrl = server.url("/"),
        clockEpochSeconds = { fixedNowSec },
    )

    @Test
    fun `planner deduplicates and merges overlapping ranges across widgets`() {
        val requests = listOf(
            // Widget 1: steps today + distance this week
            TileFetchRequest(WidgetTileConfig(id = "1", metric = MetricType.STEPS), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "2", metric = MetricType.DISTANCE), TimeFrameSpec(TimeFramePreset.THIS_WEEK)),
            // Widget 2: active calories last 7 days + body battery today
            TileFetchRequest(WidgetTileConfig(id = "3", metric = MetricType.ACTIVE_CALORIES), TimeFrameSpec(TimeFramePreset.LAST_7_DAYS)),
            TileFetchRequest(WidgetTileConfig(id = "4", metric = MetricType.BODY_BATTERY_LATEST), TimeFrameSpec(TimeFramePreset.TODAY)),
            // Two widgets requesting SpO2 today -> single call!
            TileFetchRequest(WidgetTileConfig(id = "5", metric = MetricType.SPO2_AVG), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "6", metric = MetricType.SPO2_AVG), TimeFrameSpec(TimeFramePreset.TODAY)),
        )

        val plan = FetchPlanner.plan(requests, today)
        val dailySumCalls = plan.filter { it.endpoint == MetricEndpoint.DAILY_SUMMARIES }
        assertEquals("Overlapping DAILY_SUMMARIES ranges should merge into 1 call", 1, dailySumCalls.size)
        assertEquals("2026-12-24", dailySumCalls.first().range.startDateIso)
        assertEquals("2026-12-30", dailySumCalls.first().range.endDateIso)

        val spo2Calls = plan.filter { it.endpoint == MetricEndpoint.SPO2_DAILY }
        assertEquals("Duplicate single-day SpO2 calls should deduplicate to 1", 1, spo2Calls.size)
    }

    @Test
    fun `fetches and aggregates all 7 categories with activity filters and redacted diagnostics`() = runTest {
        val jwt = makeJwt(fixedNowSec + 86_400L)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path.orEmpty()
                return when {
                    p.startsWith("/sleep-service/sleep/dailySleep?") -> ok("""
                        {
                          "calendarDate": "2026-12-30",
                          "sleepScores": { "overall": { "value": 85 } },
                          "sleepTimeSeconds": 27000,
                          "deepSleepSeconds": 5400,
                          "lightSleepSeconds": 15000,
                          "remSleepSeconds": 6600,
                          "awakeSleepSeconds": 900
                        }
                    """.trimIndent())
                    p.startsWith("/usersummary-service/v2/dailysummaries") -> ok("""
                        {
                          "data": [
                            {
                              "calendarDate": "2026-12-29",
                              "movement": { "steps": { "value": 10000, "distanceInMeters": 8000.0 } },
                              "calories": { "totalKilocalories": 2500.0, "activeKilocalories": 600.0 },
                              "heartRate": { "restingHeartRate": 52 },
                              "bodyBattery": { "latestValue": 65, "minValue": 25, "maxValue": 90 }
                            },
                            {
                              "calendarDate": "2026-12-30",
                              "movement": { "steps": { "value": 5000, "distanceInMeters": 4000.0 } },
                              "calories": { "totalKilocalories": 1800.0, "activeKilocalories": 300.0 },
                              "heartRate": { "restingHeartRate": 50 },
                              "bodyBattery": { "latestValue": 72, "minValue": 30, "maxValue": 95 }
                            }
                          ]
                        }
                    """.trimIndent())
                    p.startsWith("/usersummary-service/stats/steps/daily") -> ok("""
                        [
                          { "calendarDate": "2026-12-29", "totalSteps": 10000, "totalDistance": 8000.0, "stepGoal": 10000 },
                          { "calendarDate": "2026-12-30", "totalSteps": 5000, "totalDistance": 4000.0, "stepGoal": 10000 }
                        ]
                    """.trimIndent())
                    p.startsWith("/usersummary-service/stats/stress/daily") -> ok("""
                        [
                          { "calendarDate": "2026-12-30", "overallStressLevel": 28, "maxStressLevel": 67 }
                        ]
                    """.trimIndent())
                    p.startsWith("/usersummary-service/stats/hydration/daily") -> ok("""
                        [
                          { "calendarDate": "2026-12-30", "valueInML": 1750.0, "goalInML": 2500.0 }
                        ]
                    """.trimIndent())
                    p.startsWith("/wellness-service/wellness/bodyBattery/reports/daily") -> ok("""
                        [
                          { "date": "2026-12-30", "charged": 60, "drained": 45 }
                        ]
                    """.trimIndent())
                    p.startsWith("/wellness-service/wellness/dailyHeartRate") -> ok("""
                        { "calendarDate": "2026-12-30", "restingHeartRate": 50, "minHeartRate": 44, "maxHeartRate": 152 }
                    """.trimIndent())
                    p.startsWith("/wellness-service/wellness/daily/spo2acclimation") -> ok("""
                        { "calendarDate": "2026-12-30", "averageSpO2": 97.0, "lowestSpO2": 93.0 }
                    """.trimIndent())
                    p.startsWith("/hrv-service/hrv/daily") -> ok("""
                        {
                          "hrvSummaries": [
                            { "calendarDate": "2026-12-29", "lastNightAvg": 58.0, "status": "BALANCED" },
                            { "calendarDate": "2026-12-30", "lastNightAvg": 64.0, "status": "BALANCED" }
                          ]
                        }
                    """.trimIndent())
                    p.startsWith("/metrics-service/metrics/maxmet/daily") -> ok("""
                        [
                          { "generic": { "calendarDate": "2026-12-30", "vo2MaxPreciseValue": 51.4 } }
                        ]
                    """.trimIndent())
                    p.startsWith("/fitnessage-service/fitnessage/v2") -> ok("""
                        { "calendarDate": "2026-12-30", "fitnessAge": 24.0, "chronologicalAge": 29.0 }
                    """.trimIndent())
                    p.startsWith("/activitylist-service/activities/search/activities") -> ok("""
                        [
                          { "activityId": 1, "startTimeLocal": "2026-12-29 07:00:00", "activityType": { "typeKey": "running" }, "distance": 10000.0, "duration": 3000.0, "elevationGain": 120.0, "calories": 650.0 },
                          { "activityId": 2, "startTimeLocal": "2026-12-30 18:00:00", "activityType": { "typeKey": "cycling" }, "distance": 25000.0, "duration": 4200.0, "elevationGain": 310.0, "calories": 800.0 }
                        ]
                    """.trimIndent())
                    p.startsWith("/weight-service/weight/range") -> ok("""
                        {
                          "dailyWeightSummaries": [
                            { "summaryDate": "2026-12-30", "latestWeight": { "weight": 74500.0, "bodyFat": 15.2, "bmi": 22.4 } }
                          ]
                        }
                    """.trimIndent())
                    p.startsWith("/goal-service/goal/user/effective/weightgoal") -> ok("""
                        { "goalValue": 72000.0 }
                    """.trimIndent())
                    p.startsWith("/nutrition-service/food/logs") -> ok("""
                        { "summary": { "calories": 2150.0, "protein": 140.0, "carbs": 220.0, "fat": 70.0 }, "foodLogs": [{},{},{}] }
                    """.trimIndent())
                    p.startsWith("/periodichealth-service/menstrualcycle/summary") -> ok("""
                        { "dayInCycle": 12, "currentPhase": "FOLLICULAR", "cycleLength": 28, "daysUntilNextPeriod": 16 }
                    """.trimIndent())
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val tiles = listOf(
            TileFetchRequest(WidgetTileConfig(id = "sleep", metric = MetricType.SLEEP_SCORE), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "deep", metric = MetricType.SLEEP_DEEP), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "steps", metric = MetricType.STEPS), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "dist", metric = MetricType.DISTANCE, timeFrameOverride = TimeFrameSpec(TimeFramePreset.LAST_N_DAYS, rollingDays = 2)), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "stress", metric = MetricType.STRESS_AVG), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "hydro", metric = MetricType.HYDRATION), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "bb_chg", metric = MetricType.BODY_BATTERY_CHARGED), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "min_hr", metric = MetricType.MIN_HR), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "spo2", metric = MetricType.SPO2_AVG), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "hrv", metric = MetricType.HRV_AVG, timeFrameOverride = TimeFrameSpec(TimeFramePreset.LAST_N_DAYS, rollingDays = 2), aggregationOverride = AggregationType.AVG), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "hrv_st", metric = MetricType.HRV_STATUS), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "vo2", metric = MetricType.VO2_MAX), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "fit_age", metric = MetricType.FITNESS_AGE), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "run_dist", metric = MetricType.ACTIVITY_DISTANCE, timeFrameOverride = TimeFrameSpec(TimeFramePreset.LAST_N_DAYS, rollingDays = 2), activityTypeKey = "running"), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "all_cnt", metric = MetricType.ACTIVITY_COUNT, timeFrameOverride = TimeFrameSpec(TimeFramePreset.LAST_N_DAYS, rollingDays = 2)), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "weight", metric = MetricType.WEIGHT), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "w_goal", metric = MetricType.WEIGHT_GOAL_DIFF), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "kcal", metric = MetricType.NUTRITION_CALORIES), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "c_day", metric = MetricType.CYCLE_DAY), TimeFrameSpec(TimeFramePreset.TODAY)),
            TileFetchRequest(WidgetTileConfig(id = "c_phase", metric = MetricType.CYCLE_PHASE), TimeFrameSpec(TimeFramePreset.TODAY)),
        )

        val outcome = client().fetchForTiles(
            apiKey = "secret-test-key",
            cachedToken = jwt,
            cachedExpiresAtEpochSeconds = fixedNowSec + 10_000L,
            tileRequests = tiles,
            unitSystem = UnitSystem.METRIC,
            today = today,
        )

        assertTrue(outcome is TileFetchOutcome.Success)
        val ok = outcome as TileFetchOutcome.Success
        val v = ok.valuesByTileId

        assertEquals(85.0, v["sleep"]!!.numericValue!!, 0.01)
        assertEquals(5400.0, v["deep"]!!.numericValue!!, 0.01)
        assertEquals(5000.0, v["steps"]!!.numericValue!!, 0.01)
        assertEquals(0.5f, v["steps"]!!.progress!!, 0.01f)
        assertEquals(12000.0, v["dist"]!!.numericValue!!, 0.01)
        assertEquals(28.0, v["stress"]!!.numericValue!!, 0.01)
        assertEquals(1750.0, v["hydro"]!!.numericValue!!, 0.01)
        assertEquals(0.7f, v["hydro"]!!.progress!!, 0.01f)
        assertEquals(60.0, v["bb_chg"]!!.numericValue!!, 0.01)
        assertEquals(44.0, v["min_hr"]!!.numericValue!!, 0.01)
        assertEquals(97.0, v["spo2"]!!.numericValue!!, 0.01)
        assertEquals(61.0, v["hrv"]!!.numericValue!!, 0.01) // avg of 58 and 64
        assertEquals("BALANCED", v["hrv_st"]!!.textValue)
        assertEquals(51.4, v["vo2"]!!.numericValue!!, 0.01)
        assertEquals(24.0, v["fit_age"]!!.numericValue!!, 0.01)
        assertEquals(10000.0, v["run_dist"]!!.numericValue!!, 0.01) // only running, excludes cycling
        assertEquals(2.0, v["all_cnt"]!!.numericValue!!, 0.01)
        assertEquals(74500.0, v["weight"]!!.numericValue!!, 0.01)
        assertEquals(2500.0, v["w_goal"]!!.numericValue!!, 0.01)
        assertEquals(2150.0, v["kcal"]!!.numericValue!!, 0.01)
        assertEquals(12.0, v["c_day"]!!.numericValue!!, 0.01)
        assertEquals("FOLLICULAR", v["c_phase"]!!.textValue)

        // Diagnostics never leak secrets or raw values
        val allDiagText = ok.diagnostics.joinToString("\n") { "${it.name}: ${it.detail}" }
        assertFalse(allDiagText.contains("secret-test-key"))
        assertFalse(allDiagText.contains(jwt))
        assertFalse(allDiagText.contains("74500"))
    }

    @Test
    fun `partial endpoint failure isolates missing endpoints without failing valid tiles`() = runTest {
        val jwt = makeJwt(fixedNowSec + 86_400L)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path.orEmpty()
                return when {
                    p.startsWith("/usersummary-service/v2/dailysummaries") -> ok("""
                        { "data": [{ "calendarDate": "2026-12-30", "movement": { "steps": { "value": 4321 } } }] }
                    """.trimIndent())
                    p.startsWith("/usersummary-service/stats/steps/daily") -> ok("""
                        [{ "calendarDate": "2026-12-30", "totalSteps": 4321, "stepGoal": 8000 }]
                    """.trimIndent())
                    p.startsWith("/nutrition-service/food/logs") -> MockResponse().setResponseCode(404)
                    p.startsWith("/periodichealth-service") -> MockResponse().setResponseCode(403)
                    else -> MockResponse().setResponseCode(204)
                }
            }
        }

        val outcome = client().fetchForTiles(
            apiKey = "k",
            cachedToken = jwt,
            cachedExpiresAtEpochSeconds = fixedNowSec + 10_000L,
            tileRequests = listOf(
                TileFetchRequest(WidgetTileConfig(id = "s", metric = MetricType.STEPS), TimeFrameSpec(TimeFramePreset.TODAY)),
                TileFetchRequest(WidgetTileConfig(id = "n", metric = MetricType.NUTRITION_CALORIES), TimeFrameSpec(TimeFramePreset.TODAY)),
                TileFetchRequest(WidgetTileConfig(id = "c", metric = MetricType.CYCLE_DAY), TimeFrameSpec(TimeFramePreset.TODAY)),
            ),
            today = today,
        )

        assertTrue(outcome is TileFetchOutcome.Success)
        val ok = outcome as TileFetchOutcome.Success
        assertEquals(4321.0, ok.valuesByTileId["s"]!!.numericValue!!, 0.01)
        assertEquals("--", MetricFormatter.format(MetricType.NUTRITION_CALORIES, ok.valuesByTileId["n"]!!.numericValue, null, UnitSystem.METRIC).value)
        assertEquals("--", MetricFormatter.format(MetricType.CYCLE_DAY, ok.valuesByTileId["c"]!!.numericValue, null, UnitSystem.METRIC).value)
        assertNotNull(ok.diagnostics.find { it.name.contains("nutrition") && it.statusCode == 404 })
        assertNotNull(ok.diagnostics.find { it.name.contains("menstrualcycle") && it.statusCode == 403 })
    }

    @Test
    fun `activity types endpoint parses Garmin types cleanly`() = runTest {
        val jwt = makeJwt(fixedNowSec + 86_400L)
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """[{"typeKey":"running"},{"typeKey":"trail_running"},{"typeKey":"cycling"}]"""
            )
        )
        val types = client().fetchActivityTypes("k", jwt, fixedNowSec + 10_000L)
        assertNotNull(types)
        assertEquals(4, types!!.size) // All + 3
        assertEquals("all", types[0].key)
        assertEquals("Trail Running", types[2].label)
    }

    private fun ok(body: String): MockResponse =
        MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(body)
}
