package com.personal.garminglance.data

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

@Serializable
data class AppSettings(
    val unitSystem: UnitSystem = UnitSystem.SYSTEM,
    /** 0 means manual refresh only; otherwise one of 15, 30, 60, 180. */
    val syncIntervalMinutes: Int = 30,
    /** Window shown on Home & Health history selector (3, 7, or 14 days). */
    val recentTimelineDays: Int = 3,
    /** When true, widgets adopt Android 12+ Material You wallpaper palette. */
    val useWallpaperColors: Boolean = false,
    val goals: UserGoals = UserGoals(),
    val alerts: AlertSettings = AlertSettings(),
    val dataSources: DataSourceSettings = DataSourceSettings(),
) {
    companion object {
        val SYNC_INTERVAL_OPTIONS: List<Pair<Int, String>> = listOf(
            15 to "15 min",
            30 to "30 min",
            60 to "1 hour",
            180 to "3 hours",
            0 to "Manual only",
        )
        val TIMELINE_OPTIONS: List<Int> = listOf(3, 7, 14)
    }
}

@Serializable
data class ActivityTypeOption(
    val key: String,
    val label: String,
) {
    companion object {
        val ALL = ActivityTypeOption("all", "All Activities")
        val FALLBACK_LIST: List<ActivityTypeOption> = listOf(
            ALL,
            ActivityTypeOption("running", "Running"),
            ActivityTypeOption("trail_running", "Trail Running"),
            ActivityTypeOption("treadmill_running", "Treadmill"),
            ActivityTypeOption("cycling", "Cycling"),
            ActivityTypeOption("indoor_cycling", "Indoor Cycling"),
            ActivityTypeOption("walking", "Walking"),
            ActivityTypeOption("hiking", "Hiking"),
            ActivityTypeOption("lap_swimming", "Swimming"),
            ActivityTypeOption("strength_training", "Strength"),
            ActivityTypeOption("yoga", "Yoga"),
            ActivityTypeOption("hiit", "HIIT"),
            ActivityTypeOption("elliptical", "Elliptical"),
            ActivityTypeOption("rowing", "Rowing"),
        )
    }
}

@Serializable
data class WidgetTileConfig(
    val id: String = UUID.randomUUID().toString(),
    val metric: MetricType,
    /** Null means inherit the widget's defaultTimeFrame. */
    val timeFrameOverride: TimeFrameSpec? = null,
    /** Null means use the metric's defaultAggregation. */
    val aggregationOverride: AggregationType? = null,
    /** Used only when metric.supportsActivityFilter is true. */
    val activityTypeKey: String = ActivityTypeOption.ALL.key,
    val customLabel: String? = null,
) {
    fun effectiveTimeFrame(widgetDefault: TimeFrameSpec): TimeFrameSpec =
        timeFrameOverride ?: widgetDefault

    fun effectiveAggregation(): AggregationType =
        (aggregationOverride ?: metric.defaultAggregation).takeIf { it in metric.allowedAggregations }
            ?: metric.defaultAggregation

    fun effectiveLabel(): String =
        customLabel?.trim()?.takeIf { it.isNotEmpty() } ?: metric.shortLabel
}

@Serializable
data class WidgetConfig(
    val appWidgetId: Int,
    val title: String = "",
    val defaultTimeFrame: TimeFrameSpec = TimeFrameSpec(TimeFramePreset.TODAY),
    val tiles: List<WidgetTileConfig> = emptyList(),
) {
    companion object {
        const val MAX_TILES = 12

        fun starterTiles(): List<WidgetTileConfig> = listOf(
            WidgetTileConfig(
                metric = MetricType.SLEEP_SCORE,
                timeFrameOverride = TimeFrameSpec(TimeFramePreset.TODAY),
            ),
            WidgetTileConfig(
                metric = MetricType.DISTANCE,
                timeFrameOverride = TimeFrameSpec(TimeFramePreset.THIS_WEEK),
            ),
            WidgetTileConfig(
                metric = MetricType.STEPS,
                timeFrameOverride = TimeFrameSpec(TimeFramePreset.TODAY),
            ),
            WidgetTileConfig(
                metric = MetricType.BODY_BATTERY_LATEST,
                timeFrameOverride = TimeFrameSpec(TimeFramePreset.TODAY),
            ),
        )
    }
}

@Serializable
data class TileValue(
    val tileId: String,
    val numericValue: Double? = null,
    val secondaryNumericValue: Double? = null,
    val textValue: String? = null,
    val subtitle: String? = null,
    val progress: Float? = null,
    val resolvedRangeLabel: String = "",
    val sampleCount: Int = 0,
) {
    val hasValue: Boolean get() = numericValue != null || !textValue.isNullOrBlank()
}

@Serializable
data class WidgetRenderState(
    val appWidgetId: Int,
    val valuesByTileId: Map<String, TileValue> = emptyMap(),
    val lastUpdatedEpochMillis: Long? = null,
    val isStale: Boolean = false,
    val isRefreshing: Boolean = false,
    val needsNewKey: Boolean = false,
    val hasKeyConfigured: Boolean = false,
    val errorMessage: String? = null,
    /** Short indicator shown in widget header: "⌚" (watch bridge) or "☁" (Personal API). */
    val lastSourceBadge: String? = null,
) {
    val hasAnyValue: Boolean get() = valuesByTileId.values.any { it.hasValue }

    fun formattedLastUpdated(zoneId: ZoneId = ZoneId.systemDefault()): String {
        val millis = lastUpdatedEpochMillis ?: return "Never updated"
        val localTime = Instant.ofEpochMilli(millis).atZone(zoneId)
        val timeText = localTime.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))
        return if (isStale) "Old • $timeText" else "Updated $timeText"
    }
}

@Serializable
data class PersistedAppState(
    val settings: AppSettings = AppSettings(),
    val widgetConfigs: Map<String, WidgetConfig> = emptyMap(),
    val widgetStates: Map<String, WidgetRenderState> = emptyMap(),
    val activityTypes: List<ActivityTypeOption> = ActivityTypeOption.FALLBACK_LIST,
    val lastDiagnostics: List<EndpointDiagnostic> = emptyList(),
    val tokenExpiresAtEpochSeconds: Long? = null,
    val lastGlobalSyncEpochMillis: Long? = null,
    val richHealth: RichHealthCache = RichHealthCache(),
) {
    fun configFor(appWidgetId: Int): WidgetConfig? = widgetConfigs[appWidgetId.toString()]
    fun stateFor(appWidgetId: Int): WidgetRenderState? = widgetStates[appWidgetId.toString()]
}

sealed interface TileFetchOutcome {
    data class Success(
        val valuesByTileId: Map<String, TileValue>,
        val tokenExpiresAtEpochSeconds: Long,
        val diagnostics: List<EndpointDiagnostic>,
        val partialErrorMessage: String? = null,
    ) : TileFetchOutcome

    data class AuthError(
        val message: String,
        val diagnostics: List<EndpointDiagnostic>,
    ) : TileFetchOutcome

    data class TemporaryError(
        val message: String,
        val retryAfterSeconds: Long? = null,
        val diagnostics: List<EndpointDiagnostic> = emptyList(),
    ) : TileFetchOutcome
}
