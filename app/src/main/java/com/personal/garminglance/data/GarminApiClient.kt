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
import kotlinx.serialization.json.jsonArray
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
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit

data class TokenExchangeResult(
    val accessToken: String,
    val expiresAtEpochSeconds: Long,
    val statusCode: Int,
)

/**
 * Direct client for the official Garmin Connect Personal API.
 *
 * Security invariants:
 * - Never attaches an HTTP logging interceptor.
 * - Never includes API keys, bearer tokens, or raw response bodies in errors or diagnostics.
 * - Rejects HTTP redirects so credentials cannot be forwarded to another origin.
 *
 * Endpoints verified against:
 * - developer.garmin.com/gc-developer-program/personal/personal-api/
 * - github.com/garmin/connect-personal-api-python
 * - Verified Personal API schemas for sleep, v2/dailysummaries, and stats/steps/daily
 */
class GarminApiClient(
    private val baseUrl: HttpUrl = DEFAULT_BASE_URL.toHttpUrl(),
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val clockEpochSeconds: () -> Long = { System.currentTimeMillis() / 1000L },
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Exchanges a Personal API key for a 24-hour bearer JWT.
     *
     * Note: Garmin returns the JWT as plain text (`text/plain`), though this parser also
     * gracefully extracts `access_token` if wrapped in JSON.
     */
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

    /**
     * Fetches all 4 metrics for the widget using 3 lightweight Personal API GET calls:
     * 1. GET /sleep-service/sleep/dailySleep?date={today}
     * 2. GET /usersummary-service/v2/dailysummaries?startDate={monday}&endDate={today}
     * 3. GET /usersummary-service/stats/steps/daily/{monday}/{today}
     *
     * Automatically reuses [cachedToken] when valid (>1 hour remaining), obtains a new token
     * when needed, and retries once if Garmin returns HTTP 401 on a data call.
     */
    suspend fun fetchDashboardMetrics(
        apiKey: String,
        cachedToken: String?,
        cachedExpiresAtEpochSeconds: Long?,
        today: LocalDate = LocalDate.now(),
        onTokenRefreshed: (token: String, expiresAtEpochSeconds: Long) -> Unit = { _, _ -> },
    ): FetchResult = withContext(Dispatchers.IO) {
        val diagnostics = mutableListOf<EndpointDiagnostic>()
        val nowSec = clockEpochSeconds()

        var activeToken = cachedToken
        var activeExpiry = cachedExpiresAtEpochSeconds ?: 0L

        if (activeToken.isNullOrBlank() || JwtUtils.shouldRefreshToken(activeExpiry, nowSec)) {
            val tokenRes = obtainToken(apiKey)
            val exchanged = tokenRes.getOrElse { err ->
                return@withContext mapTokenError(err, diagnostics)
            }
            activeToken = exchanged.accessToken
            activeExpiry = exchanged.expiresAtEpochSeconds
            onTokenRefreshed(activeToken, activeExpiry)
            val minsLeft = ((activeExpiry - clockEpochSeconds()).coerceAtLeast(0L)) / 60L
            diagnostics += EndpointDiagnostic(
                name = "Token exchange",
                statusCode = exchanged.statusCode,
                ok = true,
                detail = "OK • token valid for ${minsLeft / 60}h ${minsLeft % 60}m",
            )
        } else {
            val minsLeft = ((activeExpiry - nowSec).coerceAtLeast(0L)) / 60L
            diagnostics += EndpointDiagnostic(
                name = "Cached token",
                statusCode = 200,
                ok = true,
                detail = "Reused • ${minsLeft / 60}h ${minsLeft % 60}m left",
            )
        }

        // First attempt with active token; if any data call gets HTTP 401, refresh token once and retry.
        val firstAttempt = executeMetricCalls(activeToken, today)
        val attempt = if (firstAttempt.gotUnauthorized) {
            val refreshRes = obtainToken(apiKey)
            val exchanged = refreshRes.getOrElse { err ->
                return@withContext mapTokenError(err, diagnostics)
            }
            activeToken = exchanged.accessToken
            activeExpiry = exchanged.expiresAtEpochSeconds
            onTokenRefreshed(activeToken, activeExpiry)
            diagnostics += EndpointDiagnostic(
                name = "Token refresh (after 401)",
                statusCode = exchanged.statusCode,
                ok = true,
                detail = "Issued fresh bearer token",
            )
            executeMetricCalls(activeToken, today)
        } else {
            firstAttempt
        }

        diagnostics.addAll(attempt.diagnostics)

        if (attempt.gotUnauthorized) {
            return@withContext FetchResult.AuthError(
                message = "Garmin rejected your API key even after refreshing the token. Please add a new API key.",
                diagnostics = diagnostics,
            )
        }

        val fatalError = attempt.fatalError
        if (fatalError != null) {
            return@withContext FetchResult.TemporaryError(
                message = fatalError.message ?: "Request to Garmin failed.",
                retryAfterSeconds = (fatalError as? ApiTemporaryException)?.retryAfterSeconds,
                diagnostics = diagnostics,
            )
        }

        FetchResult.Success(
            sleepScore = attempt.sleepScore,
            sleepDurationSeconds = attempt.sleepDurationSeconds,
            weeklyDistanceMeters = attempt.weeklyDistanceMeters,
            stepsToday = attempt.stepsToday,
            stepGoalToday = attempt.stepGoalToday,
            bodyBatteryCurrent = attempt.bodyBatteryCurrent,
            bodyBatteryMin = attempt.bodyBatteryMin,
            bodyBatteryMax = attempt.bodyBatteryMax,
            tokenExpiresAtEpochSeconds = activeExpiry,
            diagnostics = diagnostics,
        )
    }

    private data class MetricAttempt(
        val sleepScore: Int? = null,
        val sleepDurationSeconds: Long? = null,
        val weeklyDistanceMeters: Double? = null,
        val stepsToday: Int? = null,
        val stepGoalToday: Int? = null,
        val bodyBatteryCurrent: Int? = null,
        val bodyBatteryMin: Int? = null,
        val bodyBatteryMax: Int? = null,
        val gotUnauthorized: Boolean = false,
        val fatalError: Exception? = null,
        val diagnostics: List<EndpointDiagnostic> = emptyList(),
    )

    private fun executeMetricCalls(token: String, today: LocalDate): MetricAttempt {
        val diagnostics = mutableListOf<EndpointDiagnostic>()
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val todayStr = today.format(DATE_FMT)
        val mondayStr = monday.format(DATE_FMT)

        // 1. Sleep for last night (associated with today's calendarDate in Garmin Connect)
        val sleepUrl = baseUrl.newBuilder()
            .addPathSegments("sleep-service/sleep/dailySleep")
            .addQueryParameter("date", todayStr)
            .build()

        var sleepScore: Int? = null
        var sleepDurationSeconds: Long? = null

        when (val sleepRes = getJson(sleepUrl, token)) {
            is HttpJsonResult.Unauthorized -> {
                diagnostics += EndpointDiagnostic("dailySleep", sleepRes.code, false, "HTTP ${sleepRes.code} unauthorized")
                return MetricAttempt(gotUnauthorized = true, diagnostics = diagnostics)
            }
            is HttpJsonResult.Failure -> {
                diagnostics += EndpointDiagnostic("dailySleep", sleepRes.code, false, sleepRes.message)
                return MetricAttempt(fatalError = ApiTemporaryException(sleepRes.message, sleepRes.code, sleepRes.retryAfterSeconds), diagnostics = diagnostics)
            }
            is HttpJsonResult.NoContent -> {
                diagnostics += EndpointDiagnostic("dailySleep", sleepRes.code, true, "No sleep data synced for $todayStr")
            }
            is HttpJsonResult.Ok -> {
                val obj = sleepRes.element as? JsonObject
                if (obj == null) {
                    diagnostics += EndpointDiagnostic("dailySleep", sleepRes.code, false, "Unexpected JSON shape")
                } else {
                    sleepScore = obj["sleepScores"]
                        .asObjectOrNull()
                        ?.get("overall")
                        .asObjectOrNull()
                        ?.get("value")
                        .asIntOrNull()
                        ?.takeIf { it in 0..100 }
                    sleepDurationSeconds = obj["sleepTimeSeconds"]
                        .asLongOrNull()
                        ?.takeIf { it >= 0L }

                    val matched = buildList {
                        if (sleepScore != null) add("sleepScores.overall.value")
                        if (sleepDurationSeconds != null) add("sleepTimeSeconds")
                    }
                    diagnostics += EndpointDiagnostic(
                        name = "dailySleep",
                        statusCode = sleepRes.code,
                        ok = true,
                        detail = if (matched.isEmpty()) "Synced empty/no night data" else "Matched: ${matched.joinToString()}",
                    )
                }
            }
        }

        // 2. Daily summaries from Monday..today (distance + steps + Body Battery)
        val summariesUrl = baseUrl.newBuilder()
            .addPathSegments("usersummary-service/v2/dailysummaries")
            .addQueryParameter("startDate", mondayStr)
            .addQueryParameter("endDate", todayStr)
            .build()

        var summariesWeeklyDistanceMeters: Double? = null
        var stepsFromSummaries: Int? = null
        var bodyBatteryCurrent: Int? = null
        var bodyBatteryMin: Int? = null
        var bodyBatteryMax: Int? = null

        when (val sumRes = getJson(summariesUrl, token)) {
            is HttpJsonResult.Unauthorized -> {
                diagnostics += EndpointDiagnostic("v2/dailysummaries", sumRes.code, false, "HTTP ${sumRes.code} unauthorized")
                return MetricAttempt(gotUnauthorized = true, diagnostics = diagnostics)
            }
            is HttpJsonResult.Failure -> {
                diagnostics += EndpointDiagnostic("v2/dailysummaries", sumRes.code, false, sumRes.message)
                return MetricAttempt(fatalError = ApiTemporaryException(sumRes.message, sumRes.code, sumRes.retryAfterSeconds), diagnostics = diagnostics)
            }
            is HttpJsonResult.NoContent -> {
                diagnostics += EndpointDiagnostic("v2/dailysummaries", sumRes.code, true, "No daily summaries for $mondayStr..$todayStr")
            }
            is HttpJsonResult.Ok -> {
                val daysArray = extractArrayEnvelope(sumRes.element)
                if (daysArray == null) {
                    diagnostics += EndpointDiagnostic("v2/dailysummaries", sumRes.code, false, "Unexpected JSON shape")
                } else {
                    var distanceSum = 0.0
                    var distanceDaysCount = 0
                    val matched = mutableSetOf<String>()

                    for (item in daysArray) {
                        val dayObj = item as? JsonObject ?: continue
                        val dateStr = dayObj["calendarDate"].asStringOrNull()
                        val dayDist = dayObj["movement"]
                            .asObjectOrNull()
                            ?.get("steps")
                            .asObjectOrNull()
                            ?.get("distanceInMeters")
                            .asDoubleOrNull()
                        if (dayDist != null && dayDist >= 0.0) {
                            distanceSum += dayDist
                            distanceDaysCount++
                            matched += "movement.steps.distanceInMeters"
                        }

                        if (dateStr == todayStr) {
                            val stepsVal = dayObj["movement"]
                                .asObjectOrNull()
                                ?.get("steps")
                                .asObjectOrNull()
                                ?.get("value")
                                .asIntOrNull()
                            if (stepsVal != null && stepsVal >= 0) {
                                stepsFromSummaries = stepsVal
                                matched += "movement.steps.value"
                            }

                            val bbObj = dayObj["bodyBattery"].asObjectOrNull()
                            val latestBb = bbObj?.get("latestValue").asIntOrNull()?.takeIf { it in 0..100 }
                            val minBb = bbObj?.get("minValue").asIntOrNull()?.takeIf { it in 0..100 }
                            val maxBb = bbObj?.get("maxValue").asIntOrNull()?.takeIf { it in 0..100 }
                            if (latestBb != null) {
                                bodyBatteryCurrent = latestBb
                                matched += "bodyBattery.latestValue"
                            }
                            bodyBatteryMin = minBb
                            bodyBatteryMax = maxBb
                        }
                    }

                    if (distanceDaysCount > 0) {
                        summariesWeeklyDistanceMeters = distanceSum
                    }

                    diagnostics += EndpointDiagnostic(
                        name = "v2/dailysummaries",
                        statusCode = sumRes.code,
                        ok = true,
                        detail = "${daysArray.size} day(s) • " +
                            if (matched.isEmpty()) "no target fields present" else "Matched: ${matched.joinToString()}",
                    )
                }
            }
        }

        // 3. Daily steps stats from Monday..today (stepGoal + steps/distance verification)
        val stepsUrl = baseUrl.newBuilder()
            .addPathSegments("usersummary-service/stats/steps/daily/$mondayStr/$todayStr")
            .build()

        var stepsFromStats: Int? = null
        var stepGoalToday: Int? = null
        var statsWeeklyDistanceMeters: Double? = null

        when (val stepsRes = getJson(stepsUrl, token)) {
            is HttpJsonResult.Unauthorized -> {
                diagnostics += EndpointDiagnostic("stats/steps/daily", stepsRes.code, false, "HTTP ${stepsRes.code} unauthorized")
                return MetricAttempt(gotUnauthorized = true, diagnostics = diagnostics)
            }
            is HttpJsonResult.Failure -> {
                // Non-fatal if we already got distance/steps/bodyBattery from v2/dailysummaries;
                // still record clearly in diagnostics.
                diagnostics += EndpointDiagnostic("stats/steps/daily", stepsRes.code, false, stepsRes.message)
                if (summariesWeeklyDistanceMeters == null && stepsFromSummaries == null && bodyBatteryCurrent == null) {
                    return MetricAttempt(
                        fatalError = ApiTemporaryException(stepsRes.message, stepsRes.code, stepsRes.retryAfterSeconds),
                        diagnostics = diagnostics,
                    )
                }
            }
            is HttpJsonResult.NoContent -> {
                diagnostics += EndpointDiagnostic("stats/steps/daily", stepsRes.code, true, "No step stats for $mondayStr..$todayStr")
            }
            is HttpJsonResult.Ok -> {
                val arr = extractArrayEnvelope(stepsRes.element)
                if (arr == null) {
                    diagnostics += EndpointDiagnostic("stats/steps/daily", stepsRes.code, false, "Unexpected JSON shape")
                } else {
                    var distanceSum = 0.0
                    var distanceDaysCount = 0
                    val matched = mutableSetOf<String>()

                    for (item in arr) {
                        val dayObj = item as? JsonObject ?: continue
                        val dateStr = dayObj["calendarDate"].asStringOrNull()
                        val d = dayObj["totalDistance"].asDoubleOrNull()
                        if (d != null && d >= 0.0) {
                            distanceSum += d
                            distanceDaysCount++
                            matched += "totalDistance"
                        }
                        if (dateStr == todayStr) {
                            val s = dayObj["totalSteps"].asIntOrNull()?.takeIf { it >= 0 }
                            val g = dayObj["stepGoal"].asIntOrNull()?.takeIf { it > 0 }
                            if (s != null) {
                                stepsFromStats = s
                                matched += "totalSteps"
                            }
                            if (g != null) {
                                stepGoalToday = g
                                matched += "stepGoal"
                            }
                        }
                    }

                    if (distanceDaysCount > 0) {
                        statsWeeklyDistanceMeters = distanceSum
                    }

                    diagnostics += EndpointDiagnostic(
                        name = "stats/steps/daily",
                        statusCode = stepsRes.code,
                        ok = true,
                        detail = "${arr.size} day(s) • " +
                            if (matched.isEmpty()) "no target fields present" else "Matched: ${matched.joinToString()}",
                    )
                }
            }
        }

        return MetricAttempt(
            sleepScore = sleepScore,
            sleepDurationSeconds = sleepDurationSeconds,
            weeklyDistanceMeters = summariesWeeklyDistanceMeters ?: statsWeeklyDistanceMeters,
            stepsToday = stepsFromSummaries ?: stepsFromStats,
            stepGoalToday = stepGoalToday,
            bodyBatteryCurrent = bodyBatteryCurrent,
            bodyBatteryMin = bodyBatteryMin,
            bodyBatteryMax = bodyBatteryMax,
            diagnostics = diagnostics,
        )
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

    private fun extractArrayEnvelope(element: JsonElement): JsonArray? {
        return when (element) {
            is JsonArray -> element
            is JsonObject -> element["data"] as? JsonArray
            else -> null
        }
    }

    private fun mapTokenError(error: Throwable, diagnostics: MutableList<EndpointDiagnostic>): FetchResult {
        return when (error) {
            is ApiAuthException -> {
                diagnostics += EndpointDiagnostic("Token exchange", error.statusCode, false, error.message ?: "Rejected")
                FetchResult.AuthError(
                    message = error.message ?: "Your Garmin API key was rejected. Please add a new key.",
                    diagnostics = diagnostics,
                )
            }
            is ApiTemporaryException -> {
                diagnostics += EndpointDiagnostic("Token exchange", error.statusCode, false, error.message ?: "Failed")
                FetchResult.TemporaryError(
                    message = error.message ?: "Could not reach Garmin.",
                    retryAfterSeconds = error.retryAfterSeconds,
                    diagnostics = diagnostics,
                )
            }
            else -> {
                diagnostics += EndpointDiagnostic("Token exchange", null, false, "Unexpected error")
                FetchResult.TemporaryError("Could not connect to Garmin.", diagnostics = diagnostics)
            }
        }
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

    companion object {
        const val DEFAULT_BASE_URL = "https://personal.connectapi.garmin.com"
        private const val FALLBACK_TOKEN_TTL_SECONDS = 24L * 60L * 60L
        private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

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
