package com.personal.garminglance.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant

/**
 * Portable JSON backup containing user preferences and widget layouts.
 * Intentionally excludes encrypted API keys, cached tokens, and personal health history.
 */
@Serializable
data class GlanceBackup(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtIso: String = "",
    val settings: AppSettings = AppSettings(),
    val widgetConfigs: Map<String, WidgetConfig> = emptyMap(),
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

object AppBackupManager {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun exportJson(
        state: PersistedAppState,
        exportedAtIso: String = Instant.now().toString(),
    ): String {
        val payload = GlanceBackup(
            schemaVersion = GlanceBackup.CURRENT_SCHEMA_VERSION,
            exportedAtIso = exportedAtIso,
            settings = state.settings,
            widgetConfigs = state.widgetConfigs,
        )
        return json.encodeToString(payload)
    }

    fun parseBackup(rawJson: String): Result<GlanceBackup> = runCatching {
        require(rawJson.isNotBlank()) { "Backup file is empty." }
        val decoded = json.decodeFromString<GlanceBackup>(rawJson)
        require(decoded.schemaVersion in 1..GlanceBackup.CURRENT_SCHEMA_VERSION) {
            "Unsupported backup version: ${decoded.schemaVersion}"
        }
        decoded
    }

    /** Applies settings and merges saved widget layouts while keeping credentials & cached health data intact. */
    fun applyBackup(
        current: PersistedAppState,
        backup: GlanceBackup,
    ): PersistedAppState = current.copy(
        settings = backup.settings,
        widgetConfigs = current.widgetConfigs + backup.widgetConfigs,
    )
}
