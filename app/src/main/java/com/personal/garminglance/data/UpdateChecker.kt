package com.personal.garminglance.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class UpdateAvailable(
        val latestVersion: String,
        val releaseUrl: String,
        val apkDownloadUrl: String?,
        val notesPreview: String?,
    ) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

/**
 * Lightweight GitHub Releases update checker for sideloaded APKs.
 * Only runs when triggered by the user from Settings — no background polling or telemetry.
 */
object UpdateChecker {
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/FrOd94/garmin-glance/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/FrOd94/garmin-glance/releases/latest"

    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    /** Returns true if [latestTag] (e.g. "v2.1.0") is strictly newer than [currentVersion] (e.g. "2.0.2"). */
    fun isNewerVersion(latestTag: String, currentVersion: String): Boolean {
        val latest = parseSemver(latestTag) ?: return false
        val current = parseSemver(currentVersion) ?: return false
        for (i in 0 until maxOf(latest.size, current.size)) {
            val l = latest.getOrElse(i) { 0 }
            val c = current.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    internal fun parseSemver(raw: String): List<Int>? {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V").substringBefore("-").substringBefore("+")
        if (cleaned.isEmpty()) return null
        val parts = cleaned.split(".")
        val ints = parts.map { it.toIntOrNull() ?: return null }
        return ints.takeIf { it.isNotEmpty() }
    }

    suspend fun checkLatestRelease(currentVersion: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(LATEST_RELEASE_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "GarminGlance-Android")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext UpdateCheckResult.Error("GitHub returned HTTP ${resp.code}.")
                }
                val body = resp.body?.string().orEmpty()
                val obj = json.parseToJsonElement(body).jsonObject
                val tag = obj["tag_name"]?.jsonPrimitive?.content.orEmpty()
                val htmlUrl = obj["html_url"]?.jsonPrimitive?.content ?: RELEASES_PAGE_URL
                val notes = obj["body"]?.jsonPrimitive?.content
                    ?.lines()
                    ?.firstOrNull { it.isNotBlank() && !it.startsWith("#") }
                    ?.trim()
                val apkUrl = obj["assets"]?.jsonArray
                    ?.mapNotNull { it.jsonObject }
                    ?.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".apk", ignoreCase = true) == true }
                    ?.get("browser_download_url")?.jsonPrimitive?.content

                if (tag.isNotBlank() && isNewerVersion(tag, currentVersion)) {
                    UpdateCheckResult.UpdateAvailable(
                        latestVersion = tag.removePrefix("v").removePrefix("V"),
                        releaseUrl = htmlUrl,
                        apkDownloadUrl = apkUrl,
                        notesPreview = notes,
                    )
                } else {
                    UpdateCheckResult.UpToDate(currentVersion)
                }
            }
        }.getOrElse { err ->
            UpdateCheckResult.Error(err.message ?: "Could not reach GitHub Releases.")
        }
    }
}
