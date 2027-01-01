package com.personal.garminglance.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.concurrent.TimeUnit

data class TokenExchangeResult(
    val accessToken: String,
    val expiresAtEpochSeconds: Long,
    val statusCode: Int,
)

/**
 * Direct client for the official Garmin Connect Personal API (`https://personal.connectapi.garmin.com`).
 *
 * Security invariants:
 * - Never attaches an HTTP logging interceptor.
 * - Never includes API keys, bearer tokens, or raw response values in errors or diagnostics.
 * - Rejects HTTP redirects so credentials cannot be forwarded to another origin.
 */
class GarminApiClient(
    private val baseUrl: HttpUrl = DEFAULT_BASE_URL.toHttpUrl(),
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val clockEpochSeconds: () -> Long = { System.currentTimeMillis() / 1000L },
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun obtainToken(apiKey: String): Result<TokenExchangeResult> = withContext(Dispatchers.IO) {
        val cleanedKey = apiKey.trim()
        if (cleanedKey.isEmpty()) {
            return@withContext Result.failure(ApiAuthException("API key is empty.", 401))
        }

        val url = baseUrl.newBuilder()
            .addPathSegments("personalapitoken-service/personal-api/personal-api-key/token")
            .build()

        val emptyBody = ByteArray(0).toRequestBody("application/json".toMediaTypeOrNull())
        val request = Request.Builder()
            .url(url)
            .post(emptyBody)
            .header("Authorization", "ApiKey $cleanedKey")
            .header("Accept", "*/*")
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                val code = response.code
                if (code == 401 || code == 403) {
                    return@withContext Result.failure(
                        ApiAuthException(
                            "Garmin rejected your API key (HTTP $code). It may be expired, revoked, or mistyped.",
                            code,
                        )
                    )
                }
                if (code == 429) {
                    val retryAfter = response.header("Retry-After")?.toLongOrNull()
                    return@withContext Result.failure(
                        ApiTemporaryException("Garmin rate limit hit (HTTP 429). Try again shortly.", code, retryAfter)
                    )
                }
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        ApiTemporaryException("Token request failed (HTTP $code).", code)
                    )
                }

                val rawBody = response.body?.string()?.trim().orEmpty()
                if (rawBody.isEmpty()) {
                    return@withContext Result.failure(
                        ApiTemporaryException("Garmin returned an empty token response.", code)
                    )
                }

                val token = extractTokenString(rawBody)
                if (token.isNullOrBlank()) {
                    return@withContext Result.failure(
                        ApiTemporaryException("Could not read bearer token from Garmin response.", code)
                    )
                }

                val expiresAt = JwtUtils.extractExpiryEpochSeconds(token)
                    ?: (clockEpochSeconds() + FALLBACK_TOKEN_TTL_SECONDS)

                Result.success(
                    TokenExchangeResult(
                        accessToken = token,
                        expiresAtEpochSeconds = expiresAt,
                        statusCode = code,
                    )
                )
            }
        } catch (e: IOException) {
            Result.failure(ApiTemporaryException("Could not reach Garmin (check internet connection).", null))
        }
    }

    suspend fun fetchForTiles(
        apiKey: String,
        cachedToken: String?,
        cachedExpiresAtEpochSeconds: Long?,
        tileRequests: List<TileFetchRequest>,
        unitSystem: UnitSystem = UnitSystem.METRIC,
        today: LocalDate = LocalDate.now(),
        richHealth: RichHealthCache? = null,
        goals: UserGoals = UserGoals(),
        dataSources: DataSourceSettings = DataSourceSettings(),
        onTokenRefreshed: (token: String, expiresAtEpochSeconds: Long) -> Unit = { _, _ -> },
    ): TileFetchOutcome = withContext(Dispatchers.IO) {
        val diagnostics = mutableListOf<EndpointDiagnostic>()
        val plan = FetchPlanner.plan(tileRequests, today)

        if (plan.isEmpty()) {
            val localValues = tileRequests.associate { req ->
                req.tile.id to MetricAggregator.computeTileValue(
                    tile = req.tile,
                    widgetDefaultTimeFrame = req.widgetDefaultTimeFrame,
                    bundle = ParsedGarminDataBundle(),
                    unitSystem = unitSystem,
                    today = today,
                    richHealth = richHealth,
                    goals = goals,
                    dataSources = dataSources,
                )
            }
            return@withContext TileFetchOutcome.Success(
                valuesByTileId = localValues,
                tokenExpiresAtEpochSeconds = cachedExpiresAtEpochSeconds ?: 0L,
                diagnostics = listOf(
                    EndpointDiagnostic("Local / Watch sources", null, true, "Computed without API HTTP call")
                ),
            )
        }

        val tokenState = ensureValidToken(apiKey, cachedToken, cachedExpiresAtEpochSeconds, diagnostics, onTokenRefreshed)
            ?: return@withContext buildLastTokenFailure(diagnostics)

        var activeToken = tokenState.first
        var activeExpiry = tokenState.second

        var attempt = executePlannedRequests(activeToken, plan)
        if (attempt.gotUnauthorized) {
            val refreshRes = obtainToken(apiKey)
            val exchanged = refreshRes.getOrElse { err ->
                return@withContext mapTokenErrorToTileOutcome(err, diagnostics)
            }
            activeToken = exchanged.accessToken
            activeExpiry = exchanged.expiresAtEpochSeconds
            onTokenRefreshed(activeToken, activeExpiry)
            diagnostics += EndpointDiagnostic("Token refresh (after 401)", exchanged.statusCode, true, "Issued fresh bearer token")
            attempt = executePlannedRequests(activeToken, plan)
        }

        diagnostics.addAll(attempt.diagnostics)

        if (attempt.gotUnauthorized) {
            return@withContext TileFetchOutcome.AuthError(
                message = "Garmin rejected your API key even after refreshing the token. Please add a new API key.",
                diagnostics = diagnostics,
            )
        }

        if (attempt.successCount == 0 && attempt.fatalError != null) {
            return@withContext TileFetchOutcome.TemporaryError(
                message = attempt.fatalError.message ?: "Request to Garmin failed.",
                retryAfterSeconds = (attempt.fatalError as? ApiTemporaryException)?.retryAfterSeconds,
                diagnostics = diagnostics,
            )
        }

        val values = tileRequests.associate { req ->
            req.tile.id to MetricAggregator.computeTileValue(
                tile = req.tile,
                widgetDefaultTimeFrame = req.widgetDefaultTimeFrame,
                bundle = attempt.bundle,
                unitSystem = unitSystem,
                today = today,
                richHealth = richHealth,
                goals = goals,
                dataSources = dataSources,
            )
        }

        TileFetchOutcome.Success(
            valuesByTileId = values,
            tokenExpiresAtEpochSeconds = activeExpiry,
            diagnostics = diagnostics,
            partialErrorMessage = if (attempt.rateLimited) {
                "Some endpoints hit Garmin's rate limit (429)."
            } else null,
        )
    }

    suspend fun fetchRichBundle(
        apiKey: String,
        cachedToken: String?,
        cachedExpiresAtEpochSeconds: Long?,
        daysBack: Int = 7,
        today: LocalDate = LocalDate.now(),
        onTokenRefreshed: (token: String, expiresAtEpochSeconds: Long) -> Unit = { _, _ -> },
    ): RichBundleOutcome = withContext(Dispatchers.IO) {
        val diagnostics = mutableListOf<EndpointDiagnostic>()
        val start = today.minusDays((daysBack - 1).coerceAtLeast(0).toLong())
        val range = DateRange.of(start, today)
        val endOnly = DateRange.of(today, today)

        val tokenState = ensureValidToken(apiKey, cachedToken, cachedExpiresAtEpochSeconds, diagnostics, onTokenRefreshed)
            ?: return@withContext RichBundleOutcome.AuthOrTempError(
                isAuth = diagnostics.lastOrNull()?.statusCode in setOf(401, 403),
                message = diagnostics.lastOrNull()?.detail ?: "Could not reach Garmin.",
                diagnostics = diagnostics,
            )

        var activeToken = tokenState.first
        var activeExpiry = tokenState.second

        val plan = listOf(
            EndpointRequest(MetricEndpoint.SLEEP_DAILY, endOnly),
            EndpointRequest(MetricEndpoint.SLEEP_SUMMARIES, range),
            EndpointRequest(MetricEndpoint.DAILY_SUMMARIES, range),
            EndpointRequest(MetricEndpoint.STEPS_DAILY, range),
            EndpointRequest(MetricEndpoint.STRESS_DAILY, range),
            EndpointRequest(MetricEndpoint.HYDRATION_DAILY, range),
            EndpointRequest(MetricEndpoint.BODY_BATTERY_REPORTS, range),
            EndpointRequest(MetricEndpoint.HEART_RATE_DAILY, endOnly),
            EndpointRequest(MetricEndpoint.SPO2_DAILY, endOnly),
            EndpointRequest(MetricEndpoint.HRV_DAILY, range),
            EndpointRequest(MetricEndpoint.VO2_MAX_DAILY, DateRange.of(today.minusDays(29), today)),
            EndpointRequest(MetricEndpoint.FITNESS_AGE, endOnly),
            EndpointRequest(MetricEndpoint.ACTIVITIES_SEARCH, DateRange.of(today.minusDays(13), today)),
        )

        var attempt = executePlannedRequests(activeToken, plan)
        if (attempt.gotUnauthorized) {
            val refreshRes = obtainToken(apiKey)
            val exchanged = refreshRes.getOrElse { err ->
                return@withContext RichBundleOutcome.AuthOrTempError(
                    isAuth = err is ApiAuthException,
                    message = err.message ?: "Auth error.",
                    diagnostics = diagnostics,
                )
            }
            activeToken = exchanged.accessToken
            activeExpiry = exchanged.expiresAtEpochSeconds
            onTokenRefreshed(activeToken, activeExpiry)
            diagnostics += EndpointDiagnostic("Token refresh (after 401)", exchanged.statusCode, true, "Issued fresh bearer token")
            attempt = executePlannedRequests(activeToken, plan)
        }

        diagnostics.addAll(attempt.diagnostics)
        if (attempt.gotUnauthorized) {
            return@withContext RichBundleOutcome.AuthOrTempError(
                isAuth = true,
                message = "Garmin rejected your API key even after refreshing the token.",
                diagnostics = diagnostics,
            )
        }
        if (attempt.successCount == 0 && attempt.fatalError != null) {
            return@withContext RichBundleOutcome.AuthOrTempError(
                isAuth = false,
                message = attempt.fatalError.message ?: "Request to Garmin failed.",
                diagnostics = diagnostics,
            )
        }

        RichBundleOutcome.Success(
            bundle = attempt.bundle,
            tokenExpiresAtEpochSeconds = activeExpiry,
            diagnostics = diagnostics,
        )
    }

    sealed interface RichBundleOutcome {
        data class Success(
            val bundle: ParsedGarminDataBundle,
            val tokenExpiresAtEpochSeconds: Long,
            val diagnostics: List<EndpointDiagnostic>,
        ) : RichBundleOutcome

        data class AuthOrTempError(
            val isAuth: Boolean,
            val message: String,
            val diagnostics: List<EndpointDiagnostic>,
        ) : RichBundleOutcome
    }

    suspend fun fetchActivityTypes(
        apiKey: String,
        cachedToken: String?,
        cachedExpiresAtEpochSeconds: Long?,
        onTokenRefreshed: (token: String, expiresAtEpochSeconds: Long) -> Unit = { _, _ -> },
    ): List<ActivityTypeOption>? = withContext(Dispatchers.IO) {
        val diagnostics = mutableListOf<EndpointDiagnostic>()
        val tokenState = ensureValidToken(apiKey, cachedToken, cachedExpiresAtEpochSeconds, diagnostics, onTokenRefreshed)
            ?: return@withContext null

        val url = baseUrl.newBuilder()
            .addPathSegments("activity-service/activity/activityTypes/simple")
            .build()

        when (val res = getJson(url, tokenState.first)) {
            is HttpJsonResult.Ok -> parseActivityTypes(res.element)
            else -> null
        }
    }

    suspend fun fetchDashboardMetrics(
        apiKey: String,
        cachedToken: String?,
        cachedExpiresAtEpochSeconds: Long?,
        today: LocalDate = LocalDate.now(),
        onTokenRefreshed: (token: String, expiresAtEpochSeconds: Long) -> Unit = { _, _ -> },
    ): FetchResult = withContext(Dispatchers.IO) {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val diagnostics = mutableListOf<EndpointDiagnostic>()
        val tokenState = ensureValidToken(apiKey, cachedToken, cachedExpiresAtEpochSeconds, diagnostics, onTokenRefreshed)
            ?: return@withContext buildLegacyTokenFailure(diagnostics)

        var activeToken = tokenState.first
        var activeExpiry = tokenState.second

        val legacyPlan = listOf(
            EndpointRequest(MetricEndpoint.SLEEP_DAILY, DateRange.of(today, today)),
            EndpointRequest(MetricEndpoint.DAILY_SUMMARIES, DateRange.of(monday, today)),
            EndpointRequest(MetricEndpoint.STEPS_DAILY, DateRange.of(monday, today)),
        )

        var attempt = executePlannedRequests(activeToken, legacyPlan)
        if (attempt.gotUnauthorized) {
            val refreshRes = obtainToken(apiKey)
            val exchanged = refreshRes.getOrElse { err ->
                return@withContext mapTokenError(err, diagnostics)
            }
            activeToken = exchanged.accessToken
            activeExpiry = exchanged.expiresAtEpochSeconds
            onTokenRefreshed(activeToken, activeExpiry)
            diagnostics += EndpointDiagnostic("Token refresh (after 401)", exchanged.statusCode, true, "Issued fresh bearer token")
            attempt = executePlannedRequests(activeToken, legacyPlan)
        }

        diagnostics.addAll(attempt.diagnostics)

        if (attempt.gotUnauthorized) {
            return@withContext FetchResult.AuthError(
                message = "Garmin rejected your API key even after refreshing the token. Please add a new API key.",
                diagnostics = diagnostics,
            )
        }
        if (attempt.successCount == 0 && attempt.fatalError != null) {
            return@withContext FetchResult.TemporaryError(
                message = attempt.fatalError.message ?: "Request to Garmin failed.",
                retryAfterSeconds = (attempt.fatalError as? ApiTemporaryException)?.retryAfterSeconds,
                diagnostics = diagnostics,
            )
        }

        val bundle = attempt.bundle
        val sleepToday = bundle.sleepDaily[today]
        val distSum = generateDateSequence(monday, today)
            .mapNotNull { bundle.dailySummaries[it]?.distanceMeters }
            .takeIf { it.isNotEmpty() }?.sum()
            ?: generateDateSequence(monday, today)
                .mapNotNull { bundle.stepStats[it]?.totalDistanceMeters }
                .takeIf { it.isNotEmpty() }?.sum()

        val summaryToday = bundle.dailySummaries[today]
        val statsToday = bundle.stepStats[today]

        FetchResult.Success(
            sleepScore = sleepToday?.score,
            sleepDurationSeconds = sleepToday?.durationSeconds,
            weeklyDistanceMeters = distSum,
            stepsToday = summaryToday?.steps ?: statsToday?.totalSteps,
            stepGoalToday = statsToday?.stepGoal,
            bodyBatteryCurrent = summaryToday?.bodyBatteryLatest,
            bodyBatteryMin = summaryToday?.bodyBatteryMin,
            bodyBatteryMax = summaryToday?.bodyBatteryMax,
            tokenExpiresAtEpochSeconds = activeExpiry,
            diagnostics = diagnostics,
        )
    }

    private data class PlanExecutionResult(
        val bundle: ParsedGarminDataBundle,
        val diagnostics: List<EndpointDiagnostic>,
        val successCount: Int,
        val gotUnauthorized: Boolean = false,
        val rateLimited: Boolean = false,
        val fatalError: Exception? = null,
    )

    private fun executePlannedRequests(
        token: String,
        plan: List<EndpointRequest>,
    ): PlanExecutionResult {
        val bundle = ParsedGarminDataBundle()
        val diagnostics = mutableListOf<EndpointDiagnostic>()
        var successCount = 0
        var rateLimited = false
        var firstError: Exception? = null

        for (req in plan) {
            val diagName = if (req.range.isSingleDay) {
                "${req.endpoint.displayName} (${req.range.endDateIso})"
            } else {
                "${req.endpoint.displayName} (${req.range.startDateIso}..${req.range.endDateIso})"
            }

            if (req.endpoint == MetricEndpoint.ACTIVITIES_SEARCH) {
                val res = fetchActivitiesPaged(token, req.range, bundle)
                diagnostics += res.diagnostic
                if (res.gotUnauthorized) {
                    return PlanExecutionResult(bundle, diagnostics, successCount, gotUnauthorized = true)
                }
                if (res.ok) successCount++ else {
                    if (res.isRateLimit) rateLimited = true
                    if (firstError == null && res.error != null) firstError = res.error
                }
                continue
            }

            val url = buildUrl(req)
            when (val res = getJson(url, token)) {
                is HttpJsonResult.Unauthorized -> {
                    diagnostics += EndpointDiagnostic(diagName, res.code, false, "HTTP ${res.code} unauthorized")
                    return PlanExecutionResult(bundle, diagnostics, successCount, gotUnauthorized = true)
                }
                is HttpJsonResult.Failure -> {
                    if (res.code == 429) rateLimited = true
                    if (firstError == null) {
                        firstError = ApiTemporaryException(res.message, res.code, res.retryAfterSeconds)
                    }
                    diagnostics += EndpointDiagnostic(diagName, res.code, false, res.message)
                }
                is HttpJsonResult.NoContent -> {
                    successCount++
                    diagnostics += EndpointDiagnostic(diagName, res.code, true, "No data synced for period")
                }
                is HttpJsonResult.Ok -> {
                    successCount++
                    val parseDetail = parseEndpointPayload(req, res.element, bundle)
                    diagnostics += EndpointDiagnostic(diagName, res.code, true, parseDetail)
                }
            }
        }

        return PlanExecutionResult(
            bundle = bundle,
            diagnostics = diagnostics,
            successCount = successCount,
            rateLimited = rateLimited,
            fatalError = firstError,
        )
    }

    private fun buildUrl(req: EndpointRequest): HttpUrl {
        val s = req.range.startDateIso
        val e = req.range.endDateIso
        val b = baseUrl.newBuilder()
        return when (req.endpoint) {
            MetricEndpoint.SLEEP_DAILY -> b.addPathSegments("sleep-service/sleep/dailySleep")
                .addQueryParameter("date", e).build()
            MetricEndpoint.SLEEP_SUMMARIES -> b.addPathSegments("sleep-service/sleep/dailySleepSummariesByDate")
                .addQueryParameter("startDate", s)
                .addQueryParameter("endDate", e).build()
            MetricEndpoint.DAILY_SUMMARIES -> b.addPathSegments("usersummary-service/v2/dailysummaries")
                .addQueryParameter("startDate", s)
                .addQueryParameter("endDate", e).build()
            MetricEndpoint.STEPS_DAILY -> b.addPathSegments("usersummary-service/stats/steps/daily/$s/$e").build()
            MetricEndpoint.STRESS_DAILY -> b.addPathSegments("usersummary-service/stats/stress/daily/$s/$e").build()
            MetricEndpoint.HYDRATION_DAILY -> b.addPathSegments("usersummary-service/stats/hydration/daily/$s/$e").build()
            MetricEndpoint.BODY_BATTERY_REPORTS -> b.addPathSegments("wellness-service/wellness/bodyBattery/reports/daily")
                .addQueryParameter("startDate", s)
                .addQueryParameter("endDate", e).build()
            MetricEndpoint.HEART_RATE_DAILY -> b.addPathSegments("wellness-service/wellness/dailyHeartRate")
                .addQueryParameter("date", e).build()
            MetricEndpoint.SPO2_DAILY -> b.addPathSegments("wellness-service/wellness/daily/spo2acclimation/$e").build()
            MetricEndpoint.HRV_DAILY -> b.addPathSegments("hrv-service/hrv/daily/$s/$e").build()
            MetricEndpoint.VO2_MAX_DAILY -> b.addPathSegments("metrics-service/metrics/maxmet/daily/$s/$e").build()
            MetricEndpoint.FITNESS_AGE -> b.addPathSegments("fitnessage-service/fitnessage/v2/$e").build()
            MetricEndpoint.ACTIVITIES_SEARCH -> b.addPathSegments("activitylist-service/activities/search/activities")
                .addQueryParameter("startDate", s)
                .addQueryParameter("endDate", e)
                .addQueryParameter("start", "0")
                .addQueryParameter("limit", ACTIVITY_PAGE_SIZE.toString()).build()
            MetricEndpoint.WEIGHT_RANGE -> b.addPathSegments("weight-service/weight/range/$s/$e").build()
            MetricEndpoint.WEIGHT_GOAL -> b.addPathSegments("goal-service/goal/user/effective/weightgoal/$s/$e").build()
            MetricEndpoint.NUTRITION_LOGS -> b.addPathSegments("nutrition-service/food/logs/$e").build()
            MetricEndpoint.MENSTRUAL_SUMMARY -> b.addPathSegments("periodichealth-service/menstrualcycle/summary/$e").build()
            MetricEndpoint.MENSTRUAL_DAYVIEW -> b.addPathSegments("periodichealth-service/menstrualcycle/dayview/$e").build()
            MetricEndpoint.WATCH_BRIDGE,
            MetricEndpoint.COMPUTED -> error("Local endpoint ${req.endpoint} should never be requested over HTTP")
        }
    }

    private fun parseEndpointPayload(
        req: EndpointRequest,
        element: JsonElement,
        bundle: ParsedGarminDataBundle,
    ): String = when (req.endpoint) {
        MetricEndpoint.SLEEP_DAILY -> parseSleepDaily(req.range.endDate, element, bundle)
        MetricEndpoint.SLEEP_SUMMARIES -> parseSleepSummaries(element, bundle)
        MetricEndpoint.DAILY_SUMMARIES -> parseDailySummaries(element, bundle)
        MetricEndpoint.STEPS_DAILY -> parseStepStats(element, bundle)
        MetricEndpoint.STRESS_DAILY -> parseStressStats(element, bundle)
        MetricEndpoint.HYDRATION_DAILY -> parseHydrationStats(element, bundle)
        MetricEndpoint.BODY_BATTERY_REPORTS -> parseBodyBatteryReports(element, bundle)
        MetricEndpoint.HEART_RATE_DAILY -> parseHeartRateDaily(req.range.endDate, element, bundle)
        MetricEndpoint.SPO2_DAILY -> parseSpo2Daily(req.range.endDate, element, bundle)
        MetricEndpoint.HRV_DAILY -> parseHrvDaily(element, bundle)
        MetricEndpoint.VO2_MAX_DAILY -> parseVo2Daily(element, bundle)
        MetricEndpoint.FITNESS_AGE -> parseFitnessAge(req.range.endDate, element, bundle)
        MetricEndpoint.ACTIVITIES_SEARCH -> "Handled via paged loader"
        MetricEndpoint.WEIGHT_RANGE -> parseWeightRange(element, bundle)
        MetricEndpoint.WEIGHT_GOAL -> parseWeightGoal(element, bundle)
        MetricEndpoint.NUTRITION_LOGS -> parseNutritionLogs(req.range.endDate, element, bundle)
        MetricEndpoint.MENSTRUAL_SUMMARY -> parseMenstrualSummary(req.range.endDate, element, bundle)
        MetricEndpoint.MENSTRUAL_DAYVIEW -> parseMenstrualDayView(req.range.endDate, element, bundle)
        MetricEndpoint.WATCH_BRIDGE,
        MetricEndpoint.COMPUTED -> "Local source"
    }

    private fun parseSleepDaily(date: LocalDate, element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val obj = element as? JsonObject ?: return "Unexpected JSON shape"
        val score = obj["sleepScores"].asObjectOrNull()?.get("overall").asObjectOrNull()?.get("value").asIntOrNull()?.takeIf { it in 0..100 }
            ?: obj["overallSleepScore"].asObjectOrNull()?.get("value").asIntOrNull()?.takeIf { it in 0..100 }
            ?: obj["sleepScore"].asIntOrNull()?.takeIf { it in 0..100 }
        val total = obj["sleepTimeSeconds"].asLongOrNull()?.takeIf { it >= 0L }
            ?: obj["totalSleepSeconds"].asLongOrNull()?.takeIf { it >= 0L }
        val deep = obj["deepSleepSeconds"].asLongOrNull()?.takeIf { it >= 0L }
        val light = obj["lightSleepSeconds"].asLongOrNull()?.takeIf { it >= 0L }
        val rem = obj["remSleepSeconds"].asLongOrNull()?.takeIf { it >= 0L }
        val awake = obj["awakeSleepSeconds"].asLongOrNull()?.takeIf { it >= 0L }

        val calDate = obj["calendarDate"].asLocalDateOrNull() ?: date
        bundle.sleepDaily[calDate] = SleepRecord(calDate, score, total, deep, light, rem, awake)

        val matched = buildList {
            if (score != null) add("score")
            if (total != null) add("sleepTimeSeconds")
            if (deep != null) add("deep")
            if (light != null) add("light")
            if (rem != null) add("rem")
            if (awake != null) add("awake")
        }
        return formatDiagnosticDetail(matched, obj)
    }

    private fun parseSleepSummaries(element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val arr = extractArrayEnvelope(element, "sleepSummaries", "data") ?: return "Unexpected JSON shape"
        val matched = mutableSetOf<String>()
        var sampleObj: JsonObject? = null
        for (item in arr) {
            val obj = item as? JsonObject ?: continue
            if (sampleObj == null) sampleObj = obj
            val date = obj["calendarDate"].asLocalDateOrNull() ?: obj["date"].asLocalDateOrNull() ?: continue
            val score = obj["sleepScores"].asObjectOrNull()?.get("overall").asObjectOrNull()?.get("value").asIntOrNull()?.takeIf { it in 0..100 }
                ?: obj["overallSleepScore"].asObjectOrNull()?.get("value").asIntOrNull()?.takeIf { it in 0..100 }
                ?: obj["sleepScore"].asIntOrNull()?.takeIf { it in 0..100 }
            val total = obj["sleepTimeSeconds"].asLongOrNull()?.takeIf { it >= 0L }
                ?: obj["durationInSeconds"].asLongOrNull()?.takeIf { it >= 0L }
            val deep = obj["deepSleepSeconds"].asLongOrNull()?.takeIf { it >= 0L }
            val light = obj["lightSleepSeconds"].asLongOrNull()?.takeIf { it >= 0L }
            val rem = obj["remSleepSeconds"].asLongOrNull()?.takeIf { it >= 0L }
            val awake = obj["awakeSleepSeconds"].asLongOrNull()?.takeIf { it >= 0L }
            if (score != null) matched += "score"
            if (total != null) matched += "sleepTimeSeconds"
            if (deep != null) matched += "deep"
            if (light != null) matched += "light"
            if (rem != null) matched += "rem"
            if (awake != null) matched += "awake"
            bundle.sleepSummaries[date] = SleepRecord(date, score, total, deep, light, rem, awake)
        }
        return "${arr.size} day(s) • " + formatDiagnosticDetail(matched.toList(), sampleObj)
    }

    private fun parseDailySummaries(element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val arr = extractArrayEnvelope(element, "data") ?: return "Unexpected JSON shape"
        val matched = mutableSetOf<String>()
        var sampleObj: JsonObject? = null
        for (item in arr) {
            val obj = item as? JsonObject ?: continue
            if (sampleObj == null) sampleObj = obj
            val date = obj["calendarDate"].asLocalDateOrNull() ?: continue

            val movementSteps = obj["movement"].asObjectOrNull()?.get("steps").asObjectOrNull()
            val steps = movementSteps?.get("value").asIntOrNull()?.takeIf { it >= 0 }
                ?: obj["totalSteps"].asIntOrNull()?.takeIf { it >= 0 }
            val dist = movementSteps?.get("distanceInMeters").asDoubleOrNull()?.takeIf { it >= 0.0 }
                ?: obj["totalDistanceMeters"].asDoubleOrNull()?.takeIf { it >= 0.0 }

            val calObj = obj["calories"].asObjectOrNull()
            val totalCal = calObj?.get("totalKilocalories").asDoubleOrNull()?.takeIf { it >= 0.0 }
                ?: calObj?.get("total").asDoubleOrNull()?.takeIf { it >= 0.0 }
                ?: obj["totalKilocalories"].asDoubleOrNull()?.takeIf { it >= 0.0 }
            val activeCal = calObj?.get("activeKilocalories").asDoubleOrNull()?.takeIf { it >= 0.0 }
                ?: calObj?.get("active").asDoubleOrNull()?.takeIf { it >= 0.0 }
                ?: obj["activeKilocalories"].asDoubleOrNull()?.takeIf { it >= 0.0 }

            val stressObj = obj["stress"].asObjectOrNull()
            val stressAvg = stressObj?.get("averageLevel").asDoubleOrNull()?.takeIf { it in 0.0..100.0 }
                ?: stressObj?.get("avgValue").asDoubleOrNull()?.takeIf { it in 0.0..100.0 }
                ?: obj["averageStressLevel"].asDoubleOrNull()?.takeIf { it in 0.0..100.0 }
            val stressMax = stressObj?.get("maxLevel").asDoubleOrNull()?.takeIf { it in 0.0..100.0 }
                ?: stressObj?.get("maxValue").asDoubleOrNull()?.takeIf { it in 0.0..100.0 }
                ?: obj["maxStressLevel"].asDoubleOrNull()?.takeIf { it in 0.0..100.0 }

            val bbObj = obj["bodyBattery"].asObjectOrNull()
            val bbLatest = bbObj?.get("latestValue").asIntOrNull()?.takeIf { it in 0..100 }
                ?: bbObj?.get("mostRecentValue").asIntOrNull()?.takeIf { it in 0..100 }
            val bbMin = bbObj?.get("minValue").asIntOrNull()?.takeIf { it in 0..100 }
            val bbMax = bbObj?.get("maxValue").asIntOrNull()?.takeIf { it in 0..100 }
            val bbCharged = bbObj?.get("chargedValue").asIntOrNull()?.takeIf { it >= 0 }
                ?: bbObj?.get("charged").asIntOrNull()?.takeIf { it >= 0 }
            val bbDrained = bbObj?.get("drainedValue").asIntOrNull()?.takeIf { it >= 0 }
                ?: bbObj?.get("drained").asIntOrNull()?.takeIf { it >= 0 }

            val hrObj = obj["heartRate"].asObjectOrNull()
            val rhr = hrObj?.get("restingHeartRate").asIntOrNull()?.takeIf { it in 20..240 }
                ?: hrObj?.get("restingValue").asIntOrNull()?.takeIf { it in 20..240 }
                ?: obj["restingHeartRate"].asIntOrNull()?.takeIf { it in 20..240 }
            val minHr = hrObj?.get("minHeartRate").asIntOrNull()?.takeIf { it in 20..240 }
                ?: hrObj?.get("minValue").asIntOrNull()?.takeIf { it in 20..240 }
            val maxHr = hrObj?.get("maxHeartRate").asIntOrNull()?.takeIf { it in 20..240 }
                ?: hrObj?.get("maxValue").asIntOrNull()?.takeIf { it in 20..240 }

            if (steps != null) matched += "steps"
            if (dist != null) matched += "distanceInMeters"
            if (totalCal != null) matched += "totalCalories"
            if (activeCal != null) matched += "activeCalories"
            if (stressAvg != null) matched += "stressAvg"
            if (stressMax != null) matched += "stressMax"
            if (bbLatest != null) matched += "bodyBattery.latest"
            if (rhr != null) matched += "restingHr"

            bundle.dailySummaries[date] = DailySummaryRecord(
                date = date,
                steps = steps,
                distanceMeters = dist,
                totalCalories = totalCal,
                activeCalories = activeCal,
                stressAvg = stressAvg,
                stressMax = stressMax,
                bodyBatteryLatest = bbLatest,
                bodyBatteryMin = bbMin,
                bodyBatteryMax = bbMax,
                bodyBatteryCharged = bbCharged,
                bodyBatteryDrained = bbDrained,
                restingHr = rhr,
                minHr = minHr,
                maxHr = maxHr,
            )
        }
        return "${arr.size} day(s) • " + formatDiagnosticDetail(matched.toList(), sampleObj)
    }

    private fun parseStepStats(element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val arr = extractArrayEnvelope(element, "data") ?: return "Unexpected JSON shape"
        val matched = mutableSetOf<String>()
        var sampleObj: JsonObject? = null
        for (item in arr) {
            val obj = item as? JsonObject ?: continue
            if (sampleObj == null) sampleObj = obj
            val date = obj["calendarDate"].asLocalDateOrNull() ?: continue
            val steps = obj["totalSteps"].asIntOrNull()?.takeIf { it >= 0 }
            val dist = obj["totalDistance"].asDoubleOrNull()?.takeIf { it >= 0.0 }
            val goal = obj["stepGoal"].asIntOrNull()?.takeIf { it > 0 }
            if (steps != null) matched += "totalSteps"
            if (dist != null) matched += "totalDistance"
            if (goal != null) matched += "stepGoal"
            bundle.stepStats[date] = StepStatsRecord(date, steps, dist, goal)
        }
        return "${arr.size} day(s) • " + formatDiagnosticDetail(matched.toList(), sampleObj)
    }

    private fun parseStressStats(element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val arr = extractArrayEnvelope(element, "data") ?: return "Unexpected JSON shape"
        val matched = mutableSetOf<String>()
        var sampleObj: JsonObject? = null
        for (item in arr) {
            val obj = item as? JsonObject ?: continue
            if (sampleObj == null) sampleObj = obj
            val date = obj["calendarDate"].asLocalDateOrNull() ?: continue
            val avg = obj["overallStressLevel"].asDoubleOrNull()?.takeIf { it in 0.0..100.0 }
                ?: obj["avgStressLevel"].asDoubleOrNull()?.takeIf { it in 0.0..100.0 }
                ?: obj["averageStressLevel"].asDoubleOrNull()?.takeIf { it in 0.0..100.0 }
            val max = obj["maxStressLevel"].asDoubleOrNull()?.takeIf { it in 0.0..100.0 }
            if (avg != null) matched += "avgStress"
            if (max != null) matched += "maxStress"
            bundle.stressStats[date] = StressRecord(date, avg, max)
        }
        return "${arr.size} day(s) • " + formatDiagnosticDetail(matched.toList(), sampleObj)
    }

    private fun parseHydrationStats(element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val arr = extractArrayEnvelope(element, "data") ?: return "Unexpected JSON shape"
        val matched = mutableSetOf<String>()
        var sampleObj: JsonObject? = null
        for (item in arr) {
            val obj = item as? JsonObject ?: continue
            if (sampleObj == null) sampleObj = obj
            val date = obj["calendarDate"].asLocalDateOrNull() ?: continue
            val valueMl = obj["valueInML"].asDoubleOrNull()?.takeIf { it >= 0.0 }
                ?: obj["valueInMl"].asDoubleOrNull()?.takeIf { it >= 0.0 }
                ?: obj["totalIntakeInML"].asDoubleOrNull()?.takeIf { it >= 0.0 }
            val goalMl = obj["goalInML"].asDoubleOrNull()?.takeIf { it > 0.0 }
                ?: obj["goalInMl"].asDoubleOrNull()?.takeIf { it > 0.0 }
            if (valueMl != null) matched += "valueInML"
            if (goalMl != null) matched += "goalInML"
            bundle.hydrationStats[date] = HydrationRecord(date, valueMl, goalMl)
        }
        return "${arr.size} day(s) • " + formatDiagnosticDetail(matched.toList(), sampleObj)
    }

    private fun parseBodyBatteryReports(element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val arr = extractArrayEnvelope(element, "data") ?: return "Unexpected JSON shape"
        val matched = mutableSetOf<String>()
        var sampleObj: JsonObject? = null
        for (item in arr) {
            val obj = item as? JsonObject ?: continue
            if (sampleObj == null) sampleObj = obj
            val date = obj["date"].asLocalDateOrNull() ?: obj["calendarDate"].asLocalDateOrNull() ?: continue
            val charged = obj["charged"].asIntOrNull()?.takeIf { it >= 0 }
                ?: obj["bodyBatteryChargedValue"].asIntOrNull()?.takeIf { it >= 0 }
            val drained = obj["drained"].asIntOrNull()?.takeIf { it >= 0 }
                ?: obj["bodyBatteryDrainedValue"].asIntOrNull()?.takeIf { it >= 0 }
            var latest: Int? = null
            var minVal: Int? = null
            var maxVal: Int? = null
            val valuesArray = obj["bodyBatteryValuesArray"] as? JsonArray
            if (valuesArray != null && valuesArray.isNotEmpty()) {
                val readings = valuesArray.mapNotNull { entry ->
                    when (entry) {
                        is JsonArray -> entry.getOrNull(1).asIntOrNull()
                        is JsonObject -> entry["value"].asIntOrNull()
                        else -> null
                    }
                }.filter { it in 0..100 }
                if (readings.isNotEmpty()) {
                    latest = readings.last()
                    minVal = readings.minOrNull()
                    maxVal = readings.maxOrNull()
                }
            }
            if (latest == null) latest = obj["latestValue"].asIntOrNull()?.takeIf { it in 0..100 }
            if (minVal == null) minVal = obj["minValue"].asIntOrNull()?.takeIf { it in 0..100 }
            if (maxVal == null) maxVal = obj["maxValue"].asIntOrNull()?.takeIf { it in 0..100 }
            if (charged != null) matched += "charged"
            if (drained != null) matched += "drained"
            if (latest != null) matched += "latest"
            bundle.bodyBatteryReports[date] = BodyBatteryReportRecord(date, latest, minVal, maxVal, charged, drained)
        }
        return "${arr.size} day(s) • " + formatDiagnosticDetail(matched.toList(), sampleObj)
    }

    private fun parseHeartRateDaily(date: LocalDate, element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val obj = element as? JsonObject ?: return "Unexpected JSON shape"
        val rhr = obj["restingHeartRate"].asIntOrNull()?.takeIf { it in 20..240 }
            ?: obj["lastSevenDaysAvgRestingHeartRate"].asIntOrNull()?.takeIf { it in 20..240 }
        val minHr = obj["minHeartRate"].asIntOrNull()?.takeIf { it in 20..240 }
        val maxHr = obj["maxHeartRate"].asIntOrNull()?.takeIf { it in 20..240 }
        val calDate = obj["calendarDate"].asLocalDateOrNull() ?: date
        bundle.heartRateDaily[calDate] = HeartRateDailyRecord(calDate, rhr, minHr, maxHr)
        val matched = buildList {
            if (rhr != null) add("restingHeartRate")
            if (minHr != null) add("minHeartRate")
            if (maxHr != null) add("maxHeartRate")
        }
        return formatDiagnosticDetail(matched, obj)
    }

    private fun parseSpo2Daily(date: LocalDate, element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val obj = element as? JsonObject ?: return "Unexpected JSON shape"
        val avg = obj["averageSpO2"].asDoubleOrNull()?.takeIf { it in 50.0..100.0 }
            ?: obj["avgSpo2"].asDoubleOrNull()?.takeIf { it in 50.0..100.0 }
            ?: obj["averageSpo2"].asDoubleOrNull()?.takeIf { it in 50.0..100.0 }
        val low = obj["lowestSpO2"].asDoubleOrNull()?.takeIf { it in 50.0..100.0 }
            ?: obj["minSpo2"].asDoubleOrNull()?.takeIf { it in 50.0..100.0 }
        val calDate = obj["calendarDate"].asLocalDateOrNull() ?: date
        bundle.spo2Daily[calDate] = Spo2Record(calDate, avg, low)
        val matched = buildList {
            if (avg != null) add("averageSpO2")
            if (low != null) add("lowestSpO2")
        }
        return formatDiagnosticDetail(matched, obj)
    }

    private fun parseHrvDaily(element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val arr = extractArrayEnvelope(element, "hrvSummaries", "data") ?: return "Unexpected JSON shape"
        val matched = mutableSetOf<String>()
        var sampleObj: JsonObject? = null
        for (item in arr) {
            val obj = item as? JsonObject ?: continue
            if (sampleObj == null) sampleObj = obj
            val date = obj["calendarDate"].asLocalDateOrNull() ?: continue
            val lastNight = obj["lastNightAvg"].asDoubleOrNull()?.takeIf { it > 0.0 }
                ?: obj["hrvValue"].asDoubleOrNull()?.takeIf { it > 0.0 }
            val weekly = obj["weeklyAvg"].asDoubleOrNull()?.takeIf { it > 0.0 }
            val status = obj["status"].asStringOrNull()
            if (lastNight != null) matched += "lastNightAvg"
            if (weekly != null) matched += "weeklyAvg"
            if (status != null) matched += "status"
            bundle.hrvDaily[date] = HrvRecord(date, lastNight, weekly, status)
        }
        return "${arr.size} day(s) • " + formatDiagnosticDetail(matched.toList(), sampleObj)
    }

    private fun parseVo2Daily(element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val arr = extractArrayEnvelope(element, "data") ?: return "Unexpected JSON shape"
        val matched = mutableSetOf<String>()
        var sampleObj: JsonObject? = null
        for (item in arr) {
            val obj = item as? JsonObject ?: continue
            if (sampleObj == null) sampleObj = obj
            val generic = obj["generic"].asObjectOrNull()
            val cycling = obj["cycling"].asObjectOrNull()
            val date = generic?.get("calendarDate").asLocalDateOrNull()
                ?: cycling?.get("calendarDate").asLocalDateOrNull()
                ?: obj["calendarDate"].asLocalDateOrNull()
                ?: continue
            val vo2 = generic?.get("vo2MaxPreciseValue").asDoubleOrNull()?.takeIf { it > 0.0 }
                ?: generic?.get("vo2MaxValue").asDoubleOrNull()?.takeIf { it > 0.0 }
                ?: cycling?.get("vo2MaxPreciseValue").asDoubleOrNull()?.takeIf { it > 0.0 }
                ?: cycling?.get("vo2MaxValue").asDoubleOrNull()?.takeIf { it > 0.0 }
                ?: obj["vo2MaxValue"].asDoubleOrNull()?.takeIf { it > 0.0 }
            if (vo2 != null) {
                matched += "vo2Max"
                bundle.vo2Daily[date] = Vo2Record(date, vo2)
            }
        }
        return "${arr.size} entry(s) • " + formatDiagnosticDetail(matched.toList(), sampleObj)
    }

    private fun parseFitnessAge(date: LocalDate, element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val obj = element as? JsonObject ?: return "Unexpected JSON shape"
        val fitAge = obj["fitnessAge"].asDoubleOrNull()?.takeIf { it > 0.0 }
        val chrono = obj["chronologicalAge"].asDoubleOrNull()?.takeIf { it > 0.0 }
        val calDate = obj["calendarDate"].asLocalDateOrNull() ?: date
        bundle.fitnessAgeDaily[calDate] = FitnessAgeRecord(calDate, fitAge, chrono)
        val matched = buildList {
            if (fitAge != null) add("fitnessAge")
            if (chrono != null) add("chronologicalAge")
        }
        return formatDiagnosticDetail(matched, obj)
    }

    private data class PagedFetchResult(
        val diagnostic: EndpointDiagnostic,
        val ok: Boolean,
        val gotUnauthorized: Boolean = false,
        val isRateLimit: Boolean = false,
        val retryAfterSeconds: Long? = null,
        val error: Exception? = null,
    )

    private fun fetchActivitiesPaged(
        token: String,
        range: DateRange,
        bundle: ParsedGarminDataBundle,
    ): PagedFetchResult {
        val diagName = "${MetricEndpoint.ACTIVITIES_SEARCH.displayName} (${range.startDateIso}..${range.endDateIso})"
        val seenIds = bundle.activities.mapNotNull { it.id }.toMutableSet()
        val matched = mutableSetOf<String>()
        var sampleObj: JsonObject? = null
        var loaded = 0
        var lastCode: Int? = null

        for (page in 0 until MAX_ACTIVITY_PAGES) {
            val url = baseUrl.newBuilder()
                .addPathSegments("activitylist-service/activities/search/activities")
                .addQueryParameter("startDate", range.startDateIso)
                .addQueryParameter("endDate", range.endDateIso)
                .addQueryParameter("start", (page * ACTIVITY_PAGE_SIZE).toString())
                .addQueryParameter("limit", ACTIVITY_PAGE_SIZE.toString())
                .build()

            when (val res = getJson(url, token)) {
                is HttpJsonResult.Unauthorized -> {
                    return PagedFetchResult(
                        EndpointDiagnostic(diagName, res.code, false, "HTTP ${res.code} unauthorized"),
                        ok = false,
                        gotUnauthorized = true,
                    )
                }
                is HttpJsonResult.Failure -> {
                    if (page == 0) {
                        return PagedFetchResult(
                            EndpointDiagnostic(diagName, res.code, false, res.message),
                            ok = false,
                            isRateLimit = res.code == 429,
                            retryAfterSeconds = res.retryAfterSeconds,
                            error = ApiTemporaryException(res.message, res.code, res.retryAfterSeconds),
                        )
                    }
                    break
                }
                is HttpJsonResult.NoContent -> {
                    lastCode = res.code
                    break
                }
                is HttpJsonResult.Ok -> {
                    lastCode = res.code
                    val arr = extractArrayEnvelope(res.element, "data", "activities")
                        ?: return PagedFetchResult(
                            EndpointDiagnostic(diagName, res.code, false, "Unexpected JSON shape"),
                            ok = true,
                        )
                    if (arr.isEmpty()) break

                    for (item in arr) {
                        val obj = item as? JsonObject ?: continue
                        if (sampleObj == null) sampleObj = obj
                        val id = obj["activityId"].asLongOrNull()
                        if (id != null && !seenIds.add(id)) continue

                        val date = obj["startTimeLocal"].asStringOrNull()?.take(10)?.let {
                            runCatching { LocalDate.parse(it) }.getOrNull()
                        } ?: obj["beginTimestamp"].asLongOrNull()?.let {
                            Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
                        } ?: continue

                        val typeKey = obj["activityType"].asObjectOrNull()?.get("typeKey").asStringOrNull()
                            ?: obj["activityType"].asStringOrNull()
                            ?: "other"
                        val dist = obj["distance"].asDoubleOrNull()?.takeIf { it >= 0.0 }
                        val dur = obj["duration"].asDoubleOrNull()?.takeIf { it >= 0.0 }
                        val elev = obj["elevationGain"].asDoubleOrNull()?.takeIf { it >= 0.0 }
                        val cal = obj["calories"].asDoubleOrNull()?.takeIf { it >= 0.0 }

                        matched += "typeKey"
                        if (dist != null) matched += "distance"
                        if (dur != null) matched += "duration"
                        if (elev != null) matched += "elevationGain"
                        if (cal != null) matched += "calories"

                        bundle.activities += ActivityRecord(id, date, typeKey, dist, dur, elev, cal)
                        loaded++
                    }

                    if (arr.size < ACTIVITY_PAGE_SIZE) break
                }
            }
        }

        return PagedFetchResult(
            diagnostic = EndpointDiagnostic(diagName, lastCode, true, "$loaded activity(s) • " + formatDiagnosticDetail(matched.toList(), sampleObj)),
            ok = true,
        )
    }

    private fun parseWeightRange(element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val obj = element as? JsonObject
        val arr = if (obj != null) {
            obj["dailyWeightSummaries"] as? JsonArray
                ?: obj["dateWeightList"] as? JsonArray
                ?: obj["data"] as? JsonArray
        } else {
            element as? JsonArray
        } ?: return "Unexpected JSON shape"

        val matched = mutableSetOf<String>()
        var sampleObj: JsonObject? = null
        var count = 0
        for (item in arr) {
            val dayObj = item as? JsonObject ?: continue
            if (sampleObj == null) sampleObj = dayObj
            val date = dayObj["summaryDate"].asLocalDateOrNull()
                ?: dayObj["calendarDate"].asLocalDateOrNull()
                ?: dayObj["date"].asLocalDateOrNull()
                ?: continue
            val latest = dayObj["latestWeight"].asObjectOrNull() ?: dayObj
            val weightGrams = latest["weight"].asDoubleOrNull()?.takeIf { it > 0.0 }
            val bodyFat = latest["bodyFat"].asDoubleOrNull()?.takeIf { it in 0.0..100.0 }
            val bmi = latest["bmi"].asDoubleOrNull()?.takeIf { it > 0.0 }
            if (weightGrams != null) matched += "weight"
            if (bodyFat != null) matched += "bodyFat"
            if (bmi != null) matched += "bmi"
            if (weightGrams != null || bodyFat != null || bmi != null) {
                bundle.weights += WeightRecord(date, weightGrams, bodyFat, bmi)
                count++
            }
        }
        return "$count entry(s) • " + formatDiagnosticDetail(matched.toList(), sampleObj)
    }

    private fun parseWeightGoal(element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val obj = when (element) {
            is JsonObject -> element
            is JsonArray -> element.lastOrNull() as? JsonObject
            else -> null
        } ?: return "No active weight goal"
        val goalGrams = obj["goalValue"].asDoubleOrNull()?.takeIf { it > 0.0 }
            ?: obj["weightGoal"].asDoubleOrNull()?.takeIf { it > 0.0 }
            ?: obj["targetWeight"].asDoubleOrNull()?.takeIf { it > 0.0 }
        if (goalGrams != null) {
            bundle.weightGoal = WeightGoalRecord(goalGrams)
        }
        val matched = if (goalGrams != null) listOf("goalValue") else emptyList()
        return formatDiagnosticDetail(matched, obj)
    }

    private fun parseNutritionLogs(date: LocalDate, element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val obj = element as? JsonObject
        val arr = if (obj != null) {
            obj["foodLogs"] as? JsonArray ?: obj["entries"] as? JsonArray ?: obj["data"] as? JsonArray
        } else {
            element as? JsonArray
        }

        val summaryObj = obj?.get("summary").asObjectOrNull() ?: obj
        var calories = summaryObj?.get("calories").asDoubleOrNull()
            ?: summaryObj?.get("totalCalories").asDoubleOrNull()
        var protein = summaryObj?.get("protein").asDoubleOrNull()
            ?: summaryObj?.get("proteinGrams").asDoubleOrNull()
        var carbs = summaryObj?.get("carbs").asDoubleOrNull()
            ?: summaryObj?.get("carbohydrates").asDoubleOrNull()
        var fat = summaryObj?.get("fat").asDoubleOrNull()
            ?: summaryObj?.get("fatGrams").asDoubleOrNull()
        val count = arr?.size

        if (arr != null && arr.isNotEmpty() && calories == null) {
            var sumCal = 0.0
            var sumP = 0.0
            var sumC = 0.0
            var sumF = 0.0
            var anyCal = false
            for (item in arr) {
                val entry = item as? JsonObject ?: continue
                entry["calories"].asDoubleOrNull()?.let { sumCal += it; anyCal = true }
                entry["protein"].asDoubleOrNull()?.let { sumP += it }
                entry["carbs"].asDoubleOrNull()?.let { sumC += it }
                entry["fat"].asDoubleOrNull()?.let { sumF += it }
            }
            if (anyCal) {
                calories = sumCal
                protein = sumP
                carbs = sumC
                fat = sumF
            }
        }

        bundle.nutritionDaily[date] = NutritionRecord(date, calories, protein, carbs, fat, count)
        val matched = buildList {
            if (calories != null) add("calories")
            if (protein != null) add("protein")
            if (carbs != null) add("carbs")
            if (fat != null) add("fat")
            if (count != null) add("entries")
        }
        return formatDiagnosticDetail(matched, obj)
    }

    private fun parseMenstrualSummary(date: LocalDate, element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val obj = element as? JsonObject ?: return "Unexpected JSON shape"
        val day = obj["dayInCycle"].asIntOrNull()
            ?: obj["currentDayInCycle"].asIntOrNull()
            ?: obj["cycleDay"].asIntOrNull()
        val phase = obj["currentPhase"].asStringOrNull()
            ?: obj["phase"].asStringOrNull()
        val length = obj["cycleLength"].asIntOrNull()
            ?: obj["avgCycleLength"].asIntOrNull()
        val daysUntil = obj["daysUntilNextPeriod"].asIntOrNull()
            ?: obj["nextPeriodDays"].asIntOrNull()
        val existing = bundle.cycleDaily[date]
        bundle.cycleDaily[date] = CycleRecord(
            date = date,
            cycleDay = day ?: existing?.cycleDay,
            phase = phase ?: existing?.phase,
            cycleLengthDays = length ?: existing?.cycleLengthDays,
            daysUntilNextPeriod = daysUntil ?: existing?.daysUntilNextPeriod,
        )
        val matched = buildList {
            if (day != null) add("cycleDay")
            if (phase != null) add("phase")
            if (length != null) add("cycleLength")
            if (daysUntil != null) add("daysUntilNextPeriod")
        }
        return formatDiagnosticDetail(matched, obj)
    }

    private fun parseMenstrualDayView(date: LocalDate, element: JsonElement, bundle: ParsedGarminDataBundle): String {
        val obj = element as? JsonObject ?: return "Unexpected JSON shape"
        val daySummary = obj["daySummary"].asObjectOrNull() ?: obj
        val day = daySummary["dayInCycle"].asIntOrNull() ?: daySummary["cycleDay"].asIntOrNull()
        val phase = daySummary["phase"].asStringOrNull() ?: daySummary["currentPhase"].asStringOrNull()
        val existing = bundle.cycleDaily[date]
        bundle.cycleDaily[date] = CycleRecord(
            date = date,
            cycleDay = existing?.cycleDay ?: day,
            phase = existing?.phase ?: phase,
            cycleLengthDays = existing?.cycleLengthDays,
            daysUntilNextPeriod = existing?.daysUntilNextPeriod,
        )
        val matched = buildList {
            if (day != null) add("cycleDay")
            if (phase != null) add("phase")
        }
        return formatDiagnosticDetail(matched, obj)
    }

    private fun parseActivityTypes(element: JsonElement): List<ActivityTypeOption> {
        val arr = extractArrayEnvelope(element, "data") ?: return ActivityTypeOption.FALLBACK_LIST
        val parsed = mutableListOf(ActivityTypeOption.ALL)
        val seen = mutableSetOf(ActivityTypeOption.ALL.key)
        for (item in arr) {
            val obj = item as? JsonObject ?: continue
            val key = obj["typeKey"].asStringOrNull()?.trim()?.lowercase(Locale.US) ?: continue
            if (!seen.add(key)) continue
            val label = key.replace("_", " ")
                .split(" ")
                .joinToString(" ") { part -> part.replaceFirstChar { it.titlecase(Locale.US) } }
            parsed += ActivityTypeOption(key, label)
        }
        return if (parsed.size > 1) parsed else ActivityTypeOption.FALLBACK_LIST
    }

    private fun formatDiagnosticDetail(matched: List<String>, sampleObj: JsonObject?): String {
        if (matched.isNotEmpty()) {
            return "Matched: ${matched.joinToString()}"
        }
        val keys = sampleObj?.keys?.take(8)?.joinToString()
        return if (!keys.isNullOrEmpty()) {
            "No target fields • keys: [$keys]"
        } else {
            "No target fields present"
        }
    }

    private suspend fun ensureValidToken(
        apiKey: String,
        cachedToken: String?,
        cachedExpiresAtEpochSeconds: Long?,
        diagnostics: MutableList<EndpointDiagnostic>,
        onTokenRefreshed: (token: String, expiresAtEpochSeconds: Long) -> Unit,
    ): Pair<String, Long>? {
        val nowSec = clockEpochSeconds()
        if (cachedToken.isNullOrBlank() || JwtUtils.shouldRefreshToken(cachedExpiresAtEpochSeconds ?: 0L, nowSec)) {
            val exchanged = obtainToken(apiKey).getOrElse { err ->
                when (err) {
                    is ApiAuthException -> diagnostics += EndpointDiagnostic("Token exchange", err.statusCode, false, err.message ?: "Rejected")
                    is ApiTemporaryException -> diagnostics += EndpointDiagnostic("Token exchange", err.statusCode, false, err.message ?: "Failed")
                    else -> diagnostics += EndpointDiagnostic("Token exchange", null, false, "Unexpected error")
                }
                return null
            }
            onTokenRefreshed(exchanged.accessToken, exchanged.expiresAtEpochSeconds)
            val minsLeft = ((exchanged.expiresAtEpochSeconds - clockEpochSeconds()).coerceAtLeast(0L)) / 60L
            diagnostics += EndpointDiagnostic("Token exchange", exchanged.statusCode, true, "OK • valid ${minsLeft / 60}h ${minsLeft % 60}m")
            return exchanged.accessToken to exchanged.expiresAtEpochSeconds
        }
        val minsLeft = ((cachedExpiresAtEpochSeconds!! - nowSec).coerceAtLeast(0L)) / 60L
        diagnostics += EndpointDiagnostic("Cached token", 200, true, "Reused • ${minsLeft / 60}h ${minsLeft % 60}m left")
        return cachedToken to cachedExpiresAtEpochSeconds
    }

    private fun buildLastTokenFailure(diagnostics: List<EndpointDiagnostic>): TileFetchOutcome {
        val last = diagnostics.lastOrNull()
        return if (last?.statusCode == 401 || last?.statusCode == 403) {
            TileFetchOutcome.AuthError(last.detail.ifBlank { "Garmin rejected your API key." }, diagnostics)
        } else {
            TileFetchOutcome.TemporaryError(last?.detail?.ifBlank { "Could not reach Garmin." } ?: "Could not reach Garmin.", diagnostics = diagnostics)
        }
    }

    private fun buildLegacyTokenFailure(diagnostics: List<EndpointDiagnostic>): FetchResult {
        val last = diagnostics.lastOrNull()
        return if (last?.statusCode == 401 || last?.statusCode == 403) {
            FetchResult.AuthError(last.detail.ifBlank { "Garmin rejected your API key." }, diagnostics)
        } else {
            FetchResult.TemporaryError(last?.detail?.ifBlank { "Could not reach Garmin." } ?: "Could not reach Garmin.", diagnostics = diagnostics)
        }
    }

    private sealed interface HttpJsonResult {
        data class Ok(val code: Int, val element: JsonElement) : HttpJsonResult
        data class NoContent(val code: Int) : HttpJsonResult
        data class Unauthorized(val code: Int) : HttpJsonResult
        data class Failure(
            val code: Int?,
            val message: String,
            val retryAfterSeconds: Long? = null,
        ) : HttpJsonResult
    }

    private fun getJson(url: HttpUrl, bearerToken: String): HttpJsonResult {
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Authorization", "Bearer $bearerToken")
            .header("Accept", "application/json")
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                val code = response.code
                when {
                    code == 401 -> HttpJsonResult.Unauthorized(code)
                    code == 403 -> HttpJsonResult.Failure(code, "Access denied by Garmin (HTTP 403).")
                    code == 404 -> HttpJsonResult.Failure(code, "Endpoint not found / unavailable (HTTP 404).")
                    code == 204 -> HttpJsonResult.NoContent(code)
                    code == 429 -> {
                        val retryAfter = response.header("Retry-After")?.toLongOrNull()
                        HttpJsonResult.Failure(code, "Rate limited by Garmin (HTTP 429).", retryAfter)
                    }
                    !response.isSuccessful -> HttpJsonResult.Failure(code, "Garmin returned HTTP $code.")
                    else -> {
                        val body = response.body?.string()?.trim().orEmpty()
                        if (body.isEmpty() || body == "null") {
                            HttpJsonResult.NoContent(code)
                        } else {
                            val parsed = runCatching { json.parseToJsonElement(body) }.getOrNull()
                            if (parsed == null) {
                                HttpJsonResult.Failure(code, "Invalid JSON received from Garmin.")
                            } else {
                                HttpJsonResult.Ok(code, parsed)
                            }
                        }
                    }
                }
            }
        } catch (e: IOException) {
            HttpJsonResult.Failure(null, "Offline or connection timed out.")
        }
    }

    private fun extractTokenString(rawBody: String): String? {
        if (rawBody.startsWith("{")) {
            val obj = runCatching { json.parseToJsonElement(rawBody).jsonObject }.getOrNull()
            return obj?.get("access_token").asStringOrNull()
                ?: obj?.get("token").asStringOrNull()
        }
        return rawBody.removeSurrounding("\"").trim().takeIf { it.isNotEmpty() }
    }

    private fun extractArrayEnvelope(element: JsonElement, vararg envelopeKeys: String): JsonArray? {
        return when (element) {
            is JsonArray -> element
            is JsonObject -> {
                for (k in envelopeKeys) {
                    val arr = element[k] as? JsonArray
                    if (arr != null) return arr
                }
                null
            }
            else -> null
        }
    }

    private fun mapTokenError(error: Throwable, diagnostics: MutableList<EndpointDiagnostic>): FetchResult {
        return when (error) {
            is ApiAuthException -> {
                diagnostics += EndpointDiagnostic("Token exchange", error.statusCode, false, error.message ?: "Rejected")
                FetchResult.AuthError(error.message ?: "Your Garmin API key was rejected.", diagnostics)
            }
            is ApiTemporaryException -> {
                diagnostics += EndpointDiagnostic("Token exchange", error.statusCode, false, error.message ?: "Failed")
                FetchResult.TemporaryError(error.message ?: "Could not reach Garmin.", error.retryAfterSeconds, diagnostics)
            }
            else -> {
                diagnostics += EndpointDiagnostic("Token exchange", null, false, "Unexpected error")
                FetchResult.TemporaryError("Could not connect to Garmin.", diagnostics = diagnostics)
            }
        }
    }

    private fun mapTokenErrorToTileOutcome(error: Throwable, diagnostics: MutableList<EndpointDiagnostic>): TileFetchOutcome {
        return when (error) {
            is ApiAuthException -> {
                diagnostics += EndpointDiagnostic("Token exchange", error.statusCode, false, error.message ?: "Rejected")
                TileFetchOutcome.AuthError(error.message ?: "Your Garmin API key was rejected.", diagnostics)
            }
            is ApiTemporaryException -> {
                diagnostics += EndpointDiagnostic("Token exchange", error.statusCode, false, error.message ?: "Failed")
                TileFetchOutcome.TemporaryError(error.message ?: "Could not reach Garmin.", error.retryAfterSeconds, diagnostics)
            }
            else -> {
                diagnostics += EndpointDiagnostic("Token exchange", null, false, "Unexpected error")
                TileFetchOutcome.TemporaryError("Could not connect to Garmin.", diagnostics = diagnostics)
            }
        }
    }

    private fun generateDateSequence(start: LocalDate, end: LocalDate): List<LocalDate> {
        val out = mutableListOf<LocalDate>()
        var c = start
        while (!c.isAfter(end)) {
            out += c
            c = c.plusDays(1)
        }
        return out
    }

    private fun JsonElement?.asObjectOrNull(): JsonObject? = this as? JsonObject

    private fun JsonElement?.asStringOrNull(): String? =
        if (this == null || this is JsonNull) null else runCatching { jsonPrimitive.content }.getOrNull()

    private fun JsonElement?.asIntOrNull(): Int? =
        if (this == null || this is JsonNull) null else runCatching { jsonPrimitive.intOrNull }.getOrNull()

    private fun JsonElement?.asLongOrNull(): Long? =
        if (this == null || this is JsonNull) null else runCatching { jsonPrimitive.longOrNull }.getOrNull()

    private fun JsonElement?.asDoubleOrNull(): Double? =
        if (this == null || this is JsonNull) null else runCatching { jsonPrimitive.doubleOrNull }.getOrNull()

    private fun JsonElement?.asLocalDateOrNull(): LocalDate? =
        asStringOrNull()?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    companion object {
        const val DEFAULT_BASE_URL = "https://personal.connectapi.garmin.com"
        private const val FALLBACK_TOKEN_TTL_SECONDS = 24L * 60L * 60L
        private const val ACTIVITY_PAGE_SIZE = 100
        private const val MAX_ACTIVITY_PAGES = 5

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}

class ApiAuthException(message: String, val statusCode: Int) : Exception(message)

class ApiTemporaryException(
    message: String,
    val statusCode: Int?,
    val retryAfterSeconds: Long? = null,
) : Exception(message)
