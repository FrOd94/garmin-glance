package com.personal.garminglance.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Base64

class GarminApiClientTest {

    private lateinit var server: MockWebServer
    private val fixedNowSec = 1_767_110_400L // 2025-12-30T16:00:00Z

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
    fun `exchanges plain text JWT and parses all four verified metrics`() = runTest {
        val expectedExp = fixedNowSec + 86_400L
        val jwt = makeJwt(expectedExp)

        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "text/plain").setBody(jwt))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "calendarDate": "2026-12-30",
                  "sleepTimeSeconds": 26640,
                  "sleepScores": { "overall": { "value": 82 } }
                }
                """.trimIndent()
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": [
                    { "calendarDate": "2026-12-28", "movement": { "steps": { "value": 9100, "distanceInMeters": 7250.0 } } },
                    { "calendarDate": "2026-12-29", "movement": { "steps": { "value": 11200, "distanceInMeters": 9100.0 } } },
                    {
                      "calendarDate": "2026-12-30",
                      "movement": { "steps": { "value": 6420, "distanceInMeters": 4980.0 } },
                      "bodyBattery": { "minValue": 31, "maxValue": 92, "latestValue": 74 }
                    }
                  ]
                }
                """.trimIndent()
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                [
                  { "calendarDate": "2026-12-28", "totalSteps": 9100, "totalDistance": 7250.0, "stepGoal": 10000 },
                  { "calendarDate": "2026-12-29", "totalSteps": 11200, "totalDistance": 9100.0, "stepGoal": 10000 },
                  { "calendarDate": "2026-12-30", "totalSteps": 6420, "totalDistance": 4980.0, "stepGoal": 10000 }
                ]
                """.trimIndent()
            )
        )

        var savedToken: String? = null
        var savedExpiry: Long? = null
        val result = client().fetchDashboardMetrics(
            apiKey = "test-personal-key",
            cachedToken = null,
            cachedExpiresAtEpochSeconds = null,
            today = LocalDate.of(2026, 12, 30), // Wednesday -> Monday is 2026-12-28
            onTokenRefreshed = { t, e ->
                savedToken = t
                savedExpiry = e
            },
        )

        assertTrue(result is FetchResult.Success)
        val ok = result as FetchResult.Success
        assertEquals(jwt, savedToken)
        assertEquals(expectedExp, savedExpiry)
        assertEquals(82, ok.sleepScore)
        assertEquals(26_640L, ok.sleepDurationSeconds)
        assertEquals(21_330.0, ok.weeklyDistanceMeters!!, 0.01)
        assertEquals(6_420, ok.stepsToday)
        assertEquals(10_000, ok.stepGoalToday)
        assertEquals(74, ok.bodyBatteryCurrent)
        assertEquals(31, ok.bodyBatteryMin)
        assertEquals(92, ok.bodyBatteryMax)

        // Verify auth headers & Monday-to-today query ranges
        val r0 = server.takeRequest()
        assertEquals("POST", r0.method)
        assertEquals("/personalapitoken-service/personal-api/personal-api-key/token", r0.path)
        assertEquals("ApiKey test-personal-key", r0.getHeader("Authorization"))

        val r1 = server.takeRequest()
        assertEquals("/sleep-service/sleep/dailySleep?date=2026-12-30", r1.path)
        assertEquals("Bearer $jwt", r1.getHeader("Authorization"))

        val r2 = server.takeRequest()
        assertEquals("/usersummary-service/v2/dailysummaries?startDate=2026-12-28&endDate=2026-12-30", r2.path)

        val r3 = server.takeRequest()
        assertEquals("/usersummary-service/stats/steps/daily/2026-12-28/2026-12-30", r3.path)
    }

    @Test
    fun `missing watch data returns null and formats as double dash never zero`() = runTest {
        val jwt = makeJwt(fixedNowSec + 10_000L)
        server.enqueue(MockResponse().setResponseCode(204)) // No sleep synced
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":[]}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""[]"""))

        val result = client().fetchDashboardMetrics(
            apiKey = "test-key",
            cachedToken = jwt,
            cachedExpiresAtEpochSeconds = fixedNowSec + 10_000L,
            today = LocalDate.of(2026, 12, 30),
        )

        assertTrue(result is FetchResult.Success)
        val ok = result as FetchResult.Success
        assertNull(ok.sleepScore)
        assertNull(ok.sleepDurationSeconds)
        assertNull(ok.weeklyDistanceMeters)
        assertNull(ok.stepsToday)
        assertNull(ok.stepGoalToday)
        assertNull(ok.bodyBatteryCurrent)

        val snapshot = DashboardSnapshot(
            sleepScore = ok.sleepScore,
            sleepDurationSeconds = ok.sleepDurationSeconds,
            weeklyDistanceMeters = ok.weeklyDistanceMeters,
            stepsToday = ok.stepsToday,
            stepGoalToday = ok.stepGoalToday,
            bodyBatteryCurrent = ok.bodyBatteryCurrent,
        )
        assertEquals("--", snapshot.formattedSleepScore())
        assertEquals("--", snapshot.formattedSleepDuration())
        assertEquals("--", snapshot.formattedWeeklyDistanceKm())
        assertEquals("--", snapshot.formattedSteps())
        assertEquals("--", snapshot.formattedBodyBattery())
        assertFalse(snapshot.hasAnyMetric)
    }

    @Test
    fun `refreshes bearer token and retries once on 401 from data endpoint`() = runTest {
        val oldJwt = makeJwt(fixedNowSec + 10_000L)
        val freshJwt = makeJwt(fixedNowSec + 86_400L)

        // First data call rejects cached token with 401
        server.enqueue(MockResponse().setResponseCode(401))
        // App exchanges API key for fresh token
        server.enqueue(MockResponse().setResponseCode(200).setBody(freshJwt))
        // Retry succeeds
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"sleepTimeSeconds":25200,"sleepScores":{"overall":{"value":77}}}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":[]}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""[]"""))

        var refreshed = false
        val result = client().fetchDashboardMetrics(
            apiKey = "valid-key",
            cachedToken = oldJwt,
            cachedExpiresAtEpochSeconds = fixedNowSec + 10_000L,
            today = LocalDate.of(2026, 12, 30),
            onTokenRefreshed = { t, _ -> refreshed = (t == freshJwt) },
        )

        assertTrue(refreshed)
        assertTrue(result is FetchResult.Success)
        assertEquals(77, (result as FetchResult.Success).sleepScore)
    }

    @Test
    fun `rejected API key on token endpoint returns AuthError without leaking key`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("invalid secret key"))

        val result = client().fetchDashboardMetrics(
            apiKey = "super-secret-api-key",
            cachedToken = null,
            cachedExpiresAtEpochSeconds = null,
        )

        assertTrue(result is FetchResult.AuthError)
        val msg = (result as FetchResult.AuthError).message
        assertFalse(msg.contains("super-secret-api-key"))
        assertTrue(msg.contains("401"))
    }

    @Test
    fun `rate limit 429 returns TemporaryError with Retry-After`() = runTest {
        val jwt = makeJwt(fixedNowSec + 10_000L)
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "14"))

        val result = client().fetchDashboardMetrics(
            apiKey = "key",
            cachedToken = jwt,
            cachedExpiresAtEpochSeconds = fixedNowSec + 10_000L,
        )

        assertTrue(result is FetchResult.TemporaryError)
        assertEquals(14L, (result as FetchResult.TemporaryError).retryAfterSeconds)
    }

    @Test
    fun `formats snapshot values and stale label accurately`() {
        val snapshot = DashboardSnapshot(
            sleepScore = 88,
            sleepDurationSeconds = 26_640L,
            weeklyDistanceMeters = 24_349.0,
            stepsToday = 6_420,
            stepGoalToday = 10_000,
            bodyBatteryCurrent = 74,
            lastUpdatedEpochMillis = 1_767_110_400_000L,
            isStale = true,
        )

        assertEquals("88", snapshot.formattedSleepScore())
        assertEquals("7h 24m", snapshot.formattedSleepDuration())
        assertEquals("24.3", snapshot.formattedWeeklyDistanceKm())
        assertEquals("6,420", snapshot.formattedSteps())
        assertEquals("64% of 10,000", snapshot.formattedStepGoal())
        assertEquals(0.642f, snapshot.stepProgress, 0.001f)
        assertEquals("Old • 16:00", snapshot.formattedLastUpdated(ZoneOffset.UTC))
    }

    @Test
    fun `accepts JSON wrapped access_token response as fallback`() = runTest {
        val jwt = makeJwt(fixedNowSec + 86_400L)
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"access_token":"$jwt"}"""))

        val res = client().obtainToken("key")
        assertTrue(res.isSuccess)
        assertEquals(jwt, res.getOrNull()?.accessToken)
    }

    @Test
    fun `shouldRefreshToken triggers when less than one hour remains`() {
        assertTrue(JwtUtils.shouldRefreshToken(fixedNowSec + 3599L, fixedNowSec))
        assertFalse(JwtUtils.shouldRefreshToken(fixedNowSec + 3601L, fixedNowSec))
    }
}
