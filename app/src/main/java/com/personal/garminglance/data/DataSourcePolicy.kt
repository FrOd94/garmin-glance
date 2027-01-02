package com.personal.garminglance.data

/**
 * Pure, testable policy helpers for DataSourceSettings transitions and API sync feedback.
 */
object DataSourcePolicy {
    data class SyncBannerOutcome(
        val message: String,
        val isError: Boolean,
    )

    /**
     * Computes updated settings when switching to [targetMode] in the Data Sources dialog.
     * Entering [DataSourceMode.HYBRID] from another mode automatically re-enables both API
     * and Watch Bridge so users don't silently end up with disabled sources.
     */
    fun switchMode(
        current: DataSourceSettings,
        targetMode: DataSourceMode,
    ): DataSourceSettings = when (targetMode) {
        DataSourceMode.API_ONLY -> current.copy(
            mode = DataSourceMode.API_ONLY,
            personalApiEnabled = true,
            healthConnectEnabled = false,
            watchBridgeEnabled = false,
        )
        DataSourceMode.WATCH_ONLY -> current.copy(
            mode = DataSourceMode.WATCH_ONLY,
            personalApiEnabled = false,
            watchBridgeEnabled = true,
        )
        DataSourceMode.HYBRID -> {
            val enteringHybrid = current.mode != DataSourceMode.HYBRID
            current.copy(
                mode = DataSourceMode.HYBRID,
                personalApiEnabled = if (enteringHybrid) true else current.personalApiEnabled,
                watchBridgeEnabled = if (enteringHybrid) true else current.watchBridgeEnabled,
            )
        }
    }

    /**
     * Ensures Personal API syncing becomes active after the user pastes and saves a new API key,
     * promoting [DataSourceMode.WATCH_ONLY] to [DataSourceMode.HYBRID] while preserving Watch/HC.
     */
    fun afterSavingNewApiKey(current: DataSourceSettings): DataSourceSettings {
        if (current.effectiveApiEnabled()) return current
        return current.copy(
            mode = if (current.mode == DataSourceMode.WATCH_ONLY) DataSourceMode.HYBRID else current.mode,
            personalApiEnabled = true,
            watchBridgeEnabled = if (current.mode == DataSourceMode.WATCH_ONLY) true else current.watchBridgeEnabled,
        )
    }

    /** Accurate one-line summary for Settings → Data Sources. */
    fun summarize(ds: DataSourceSettings): String {
        if (ds.mode != DataSourceMode.HYBRID) {
            return "Mode: ${ds.mode.label} • ${ds.mode.description}"
        }
        val active = buildList {
            if (ds.watchBridgeEnabled) add("Watch")
            if (ds.personalApiEnabled) add("API")
            if (ds.healthConnectEnabled) add("Health Connect")
        }
        val detail = if (active.isEmpty()) "None enabled" else active.joinToString(" + ")
        return "Mode: Hybrid • $detail"
    }

    /** Evaluates endpoint diagnostics into a user-facing banner without false positives. */
    fun evaluateApiSyncBanner(diagnostics: List<EndpointDiagnostic>): SyncBannerOutcome {
        val anyAuthFail = diagnostics.any { !it.ok && (it.statusCode == 401 || it.statusCode == 403) }
        val anyFail = diagnostics.any { !it.ok }
        return when {
            diagnostics.isEmpty() -> SyncBannerOutcome(
                "No API calls were executed. Check Data Sources and try again.",
                isError = true,
            )
            anyAuthFail -> SyncBannerOutcome(
                "API key rejected by Garmin. Please generate and paste a new key.",
                isError = true,
            )
            anyFail && diagnostics.none { it.ok && it.name != "Cached token" && it.name != "Token exchange" } -> SyncBannerOutcome(
                "Connection check failed. See diagnostics below.",
                isError = true,
            )
            anyFail -> SyncBannerOutcome(
                "Connected! Some endpoints returned warnings (see diagnostics).",
                isError = false,
            )
            else -> SyncBannerOutcome(
                "Connected to Garmin! Sync completed.",
                isError = false,
            )
        }
    }
}
