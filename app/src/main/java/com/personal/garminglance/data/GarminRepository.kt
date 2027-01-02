package com.personal.garminglance.data

import android.content.Context
import com.personal.garminglance.security.SecureCredentialStore
import kotlinx.coroutines.flow.Flow

/**
 * Coordinates encrypted API key storage, deduplicated Garmin Connect Personal API fetches,
 * per-widget configs/states, settings, and on-demand Explorer queries.
 */
class GarminRepository(
    context: Context,
    private val apiClient: GarminApiClient = GarminApiClient(),
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
) {
    private val appContext = context.applicationContext
    private val credentialStore = SecureCredentialStore(appContext)
    private val stateStore = AppStateStore(appContext)
    private val legacySnapshotStore = SnapshotStore(appContext)
    private val healthConnectSource = HealthConnectSource(appContext)

    val appStateFlow: Flow<PersistedAppState> = stateStore.stateFlow

    suspend fun healthConnectAvailable(): Boolean = healthConnectSource.isAvailable()

    suspend fun healthConnectGranted(): Boolean = healthConnectSource.hasPermissions()

    /**
     * Merges Garmin Personal API + Health Connect (Garmin-filtered) + last Connect IQ watch snapshot
     * into [RichHealthCache] powering Home, Health, Quick Settings Tile, alerts, and all 14 visual widgets.
     */
    suspend fun refreshRichHealth(daysBack: Int = 7): PersistedAppState {
        val state = stateStore.getState()
        val today = java.time.LocalDate.now()
        val dates = (0L until daysBack.coerceIn(3, 14).toLong()).map { today.minusDays(it) }

        var apiBundle: ParsedGarminDataBundle? = null
        var newDiagnostics: List<EndpointDiagnostic>? = null
        var tokenExpiry = state.tokenExpiresAtEpochSeconds
        var errorMsg: String? = null

        val apiKey = credentialStore.getApiKey()
        if (state.settings.dataSources.effectiveApiEnabled() && !apiKey.isNullOrBlank()) {
            val cached = credentialStore.getBearerToken(apiKey)
            when (
                val outcome = apiClient.fetchRichBundle(
                    apiKey = apiKey,
                    cachedToken = cached?.token,
                    cachedExpiresAtEpochSeconds = cached?.expiresAtEpochSeconds,
                    daysBack = daysBack,
                    today = today,
                    onTokenRefreshed = { t, e -> credentialStore.saveBearerToken(t, e, apiKey) },
                )
            ) {
                is GarminApiClient.RichBundleOutcome.Success -> {
                    apiBundle = outcome.bundle
                    tokenExpiry = outcome.tokenExpiresAtEpochSeconds
                    newDiagnostics = outcome.diagnostics
                }
                is GarminApiClient.RichBundleOutcome.AuthOrTempError -> {
                    if (outcome.isAuth) credentialStore.clearBearerToken()
                    errorMsg = outcome.message
                    newDiagnostics = outcome.diagnostics
                }
            }
        }

        val hcResult = if (state.settings.dataSources.effectiveHcEnabled()) {
            healthConnectSource.readRecent(daysBack = daysBack, today = today)
        } else {
            HealthConnectReadResult(
                available = healthConnectSource.isAvailable(),
                granted = false,
            )
        }

        val apiWorkouts = apiBundle?.activities
            ?.sortedByDescending { it.date }
            ?.take(20)
            ?.mapIndexed { idx, act ->
                val prettyType = act.typeKey.replace("_", " ")
                    .split(" ")
                    .joinToString(" ") { p -> p.replaceFirstChar { it.titlecase(java.util.Locale.US) } }
                WorkoutSummary(
                    id = act.id?.toString() ?: "api_${act.date}_$idx",
                    title = prettyType,
                    typeKey = act.typeKey,
                    dateIso = act.date.toString(),
                    distanceMeters = act.distanceMeters,
                    durationSeconds = act.durationSeconds,
                    calories = act.calories,
                    elevationMeters = act.elevationGainMeters,
                    source = DataSourceKind.PERSONAL_API,
                )
            }.orEmpty()

        val combinedWorkouts = (apiWorkouts + hcResult.workouts)
            .distinctBy { "${it.dateIso}_${it.typeKey}_${it.durationSeconds?.toInt()}" }
            .sortedByDescending { it.dateIso }
            .take(20)

        val gotAnyData = apiBundle != null || hcResult.days.isNotEmpty() || state.richHealth.lastWatchSnapshot != null
        val now = nowMillis()

        val updated = stateStore.update { current ->
            val apiUpdatedAt = if (apiBundle != null) now else current.richHealth.lastApiUpdatedEpochMillis
            val merged = if (gotAnyData) {
                SourcePriorityMerger.mergeDays(
                    dates = dates,
                    apiBundle = apiBundle,
                    healthConnectDays = hcResult.days,
                    watchSnapshot = current.richHealth.lastWatchSnapshot,
                    goals = current.settings.goals,
                    today = today,
                    settings = current.settings.dataSources,
                    apiUpdatedAtMillis = apiUpdatedAt,
                )
            } else current.richHealth.daysByIso

            val nextCache = current.richHealth.copy(
                daysByIso = current.richHealth.daysByIso + merged,
                recentWorkouts = if (combinedWorkouts.isNotEmpty()) combinedWorkouts else current.richHealth.recentWorkouts,
                healthConnectAvailable = hcResult.available,
                healthConnectGranted = hcResult.granted,
                lastUpdatedEpochMillis = if (apiBundle != null || hcResult.days.isNotEmpty()) now else current.richHealth.lastUpdatedEpochMillis,
                lastApiUpdatedEpochMillis = apiUpdatedAt,
                lastError = errorMsg,
                isStale = errorMsg != null && current.richHealth.daysByIso.isNotEmpty(),
            )
            current.copy(
                richHealth = nextCache,
                tokenExpiresAtEpochSeconds = tokenExpiry,
                lastDiagnostics = newDiagnostics ?: current.lastDiagnostics,
                lastGlobalSyncEpochMillis = if (gotAnyData) now else current.lastGlobalSyncEpochMillis,
            )
        }

        // Evaluate optional alerts safely
        runCatching {
            com.personal.garminglance.notifications.WatchAlertNotifier.evaluateAndNotify(
                context = appContext,
                todayMetrics = updated.richHealth.today(),
                lastUpdatedEpochMillis = updated.richHealth.lastUpdatedEpochMillis,
                nowMillis = now,
            )
        }

        return updated
    }

    fun hasApiKey(): Boolean = credentialStore.hasApiKey()

    fun getMaskedKeyHint(): String? = credentialStore.getMaskedKeyHint()

    suspend fun getState(): PersistedAppState = stateStore.getState()

    suspend fun saveApiKey(rawKey: String) {
        credentialStore.saveApiKey(rawKey)
        stateStore.update { current ->
            current.copy(
                widgetStates = current.widgetStates.mapValues { (_, s) ->
                    s.copy(hasKeyConfigured = true, needsNewKey = false, errorMessage = null)
                }
            )
        }
        legacySnapshotStore.update {
            it.copy(hasKeyConfigured = true, needsNewKey = false, errorMessage = null)
        }
    }

    suspend fun removeApiKey() {
        credentialStore.clearApiKey()
        stateStore.update { current ->
            current.copy(
                tokenExpiresAtEpochSeconds = null,
                widgetStates = current.widgetStates.mapValues { (id, _) ->
                    WidgetRenderState(appWidgetId = id.toIntOrNull() ?: 0, hasKeyConfigured = false)
                }
            )
        }
        legacySnapshotStore.update { DashboardSnapshot(hasKeyConfigured = false) }
    }

    suspend fun saveWidgetConfig(config: WidgetConfig): PersistedAppState =
        stateStore.saveWidgetConfig(config)

    suspend fun deleteWidgets(appWidgetIds: IntArray): PersistedAppState =
        stateStore.deleteWidgets(appWidgetIds)

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings): PersistedAppState =
        stateStore.updateSettings(transform)

    suspend fun refreshActivityTypesIfNeeded(): List<ActivityTypeOption> {
        val state = stateStore.getState()
        val apiKey = credentialStore.getApiKey() ?: return state.activityTypes
        val cached = credentialStore.getBearerToken(apiKey)
        val fetched = apiClient.fetchActivityTypes(
            apiKey = apiKey,
            cachedToken = cached?.token,
            cachedExpiresAtEpochSeconds = cached?.expiresAtEpochSeconds,
            onTokenRefreshed = { newToken, newExpiry ->
                credentialStore.saveBearerToken(newToken, newExpiry, apiKey)
            },
        )
        if (!fetched.isNullOrEmpty()) {
            stateStore.update { it.copy(activityTypes = fetched) }
            return fetched
        }
        return state.activityTypes
    }

    /**
     * Tests the saved API key against Garmin and refreshes all configured widgets
     * (or runs a lightweight sleep probe if no widgets have tiles yet).
     */
    suspend fun testConnectionAndRefresh(activeWidgetIds: List<Int>): PersistedAppState {
        val state = stateStore.getState()
        val hasTiles = activeWidgetIds.any { id -> state.configFor(id)?.tiles?.isNotEmpty() == true }
        if (hasTiles) {
            return refreshWidgets(activeWidgetIds, markRefreshing = true)
        }

        val apiKey = credentialStore.getApiKey()
            ?: return stateStore.update {
                it.copy(
                    lastDiagnostics = listOf(
                        EndpointDiagnostic("API key", null, false, "Paste your Garmin Personal API key to connect.")
                    )
                )
            }

        val cached = credentialStore.getBearerToken(apiKey)
        val probe = apiClient.fetchDashboardMetrics(
            apiKey = apiKey,
            cachedToken = cached?.token,
            cachedExpiresAtEpochSeconds = cached?.expiresAtEpochSeconds,
            onTokenRefreshed = { t, e -> credentialStore.saveBearerToken(t, e, apiKey) },
        )

        return when (probe) {
            is FetchResult.Success -> {
                legacySnapshotStore.update {
                    DashboardSnapshot(
                        sleepScore = probe.sleepScore,
                        sleepDurationSeconds = probe.sleepDurationSeconds,
                        weeklyDistanceMeters = probe.weeklyDistanceMeters,
                        stepsToday = probe.stepsToday,
                        stepGoalToday = probe.stepGoalToday,
                        bodyBatteryCurrent = probe.bodyBatteryCurrent,
                        bodyBatteryMin = probe.bodyBatteryMin,
                        bodyBatteryMax = probe.bodyBatteryMax,
                        lastUpdatedEpochMillis = nowMillis(),
                        isStale = false,
                        isRefreshing = false,
                        needsNewKey = false,
                        hasKeyConfigured = true,
                        tokenExpiresAtEpochSeconds = probe.tokenExpiresAtEpochSeconds,
                        diagnostics = probe.diagnostics,
                    )
                }
                stateStore.update {
                    it.copy(
                        lastDiagnostics = probe.diagnostics,
                        tokenExpiresAtEpochSeconds = probe.tokenExpiresAtEpochSeconds,
                        lastGlobalSyncEpochMillis = nowMillis(),
                    )
                }
            }
            is FetchResult.AuthError -> {
                credentialStore.clearBearerToken()
                stateStore.update { it.copy(lastDiagnostics = probe.diagnostics) }
            }
            is FetchResult.TemporaryError -> {
                stateStore.update { it.copy(lastDiagnostics = probe.diagnostics) }
            }
        }
    }

    /**
     * Fetches deduplicated endpoints for the specified active widgets in one batched pass.
     */
    suspend fun refreshWidgets(
        targetWidgetIds: List<Int>,
        markRefreshing: Boolean = true,
    ): PersistedAppState {
        val state = stateStore.getState()
        val apiKey = credentialStore.getApiKey()
        val apiEnabled = state.settings.dataSources.effectiveApiEnabled()
        val configsToSync = targetWidgetIds.mapNotNull { id ->
            state.configFor(id)?.takeIf { it.tiles.isNotEmpty() }
        }
        if (configsToSync.isEmpty()) {
            return state
        }

        // Watch-only mode or missing API key: populate all Custom Grid widgets cleanly from Watch Bridge + Health Connect!
        if (!apiEnabled || apiKey.isNullOrBlank()) {
            val now = nowMillis()
            return stateStore.update { current ->
                val updatedStates = current.widgetStates.toMutableMap()
                for (cfg in configsToSync) {
                    val values = cfg.tiles.associate { tile ->
                        tile.id to MetricAggregator.computeFromRichCache(
                            tile = tile,
                            widgetDefaultTimeFrame = cfg.defaultTimeFrame,
                            richHealth = current.richHealth,
                            goals = current.settings.goals,
                            dataSources = current.settings.dataSources,
                        )
                    }
                    updatedStates[cfg.appWidgetId.toString()] = WidgetRenderState(
                        appWidgetId = cfg.appWidgetId,
                        valuesByTileId = values,
                        lastUpdatedEpochMillis = current.richHealth.lastUpdatedEpochMillis ?: if (values.values.any { it.hasValue }) now else null,
                        isStale = false,
                        isRefreshing = false,
                        needsNewKey = apiEnabled && apiKey.isNullOrBlank(),
                        hasKeyConfigured = !apiKey.isNullOrBlank(),
                        errorMessage = if (apiEnabled && apiKey.isNullOrBlank()) "Paste your Garmin Personal API key or switch to Watch Only." else null,
                        lastSourceBadge = if (current.richHealth.lastWatchSnapshot != null) "⌚" else null,
                    )
                }
                current.copy(widgetStates = updatedStates)
            }
        }

        if (markRefreshing) {
            stateStore.update { current ->
                val updatedStates = current.widgetStates.toMutableMap()
                for (cfg in configsToSync) {
                    val prev = updatedStates[cfg.appWidgetId.toString()] ?: WidgetRenderState(cfg.appWidgetId)
                    updatedStates[cfg.appWidgetId.toString()] = prev.copy(isRefreshing = true, hasKeyConfigured = true)
                }
                current.copy(widgetStates = updatedStates)
            }
        }

        val allTileRequests = configsToSync.flatMap { cfg ->
            cfg.tiles.map { tile -> TileFetchRequest(tile, cfg.defaultTimeFrame) }
        }

        val cached = credentialStore.getBearerToken(apiKey)
        val outcome = apiClient.fetchForTiles(
            apiKey = apiKey,
            cachedToken = cached?.token,
            cachedExpiresAtEpochSeconds = cached?.expiresAtEpochSeconds,
            tileRequests = allTileRequests,
            unitSystem = state.settings.unitSystem,
            richHealth = state.richHealth,
            goals = state.settings.goals,
            dataSources = state.settings.dataSources,
            onTokenRefreshed = { newToken, newExpiry ->
                credentialStore.saveBearerToken(newToken, newExpiry, apiKey)
            },
        )

        val now = nowMillis()
        return when (outcome) {
            is TileFetchOutcome.Success -> {
                stateStore.update { current ->
                    val updatedStates = current.widgetStates.toMutableMap()
                    for (cfg in configsToSync) {
                        val widgetValues = cfg.tiles.mapNotNull { tile ->
                            outcome.valuesByTileId[tile.id]?.let { tile.id to it }
                        }.toMap()
                        updatedStates[cfg.appWidgetId.toString()] = WidgetRenderState(
                            appWidgetId = cfg.appWidgetId,
                            valuesByTileId = widgetValues,
                            lastUpdatedEpochMillis = now,
                            isStale = outcome.partialErrorMessage != null,
                            isRefreshing = false,
                            needsNewKey = false,
                            hasKeyConfigured = true,
                            errorMessage = outcome.partialErrorMessage,
                            lastSourceBadge = if (
                                current.settings.dataSources.effectiveWatchEnabled() &&
                                SourcePriorityMerger.shouldPreferWatch(current.richHealth.lastWatchSnapshot?.receivedAtEpochMillis, now)
                            ) "⌚" else "☁",
                        )
                    }
                    current.copy(
                        widgetStates = updatedStates,
                        lastDiagnostics = outcome.diagnostics,
                        tokenExpiresAtEpochSeconds = outcome.tokenExpiresAtEpochSeconds,
                        lastGlobalSyncEpochMillis = now,
                        richHealth = current.richHealth.copy(lastApiUpdatedEpochMillis = now),
                    )
                }
            }
            is TileFetchOutcome.AuthError -> {
                credentialStore.clearBearerToken()
                stateStore.update { current ->
                    val updatedStates = current.widgetStates.toMutableMap()
                    for (cfg in configsToSync) {
                        val prev = updatedStates[cfg.appWidgetId.toString()] ?: WidgetRenderState(cfg.appWidgetId)
                        updatedStates[cfg.appWidgetId.toString()] = prev.copy(
                            isStale = prev.hasAnyValue,
                            isRefreshing = false,
                            needsNewKey = true,
                            hasKeyConfigured = true,
                            errorMessage = outcome.message,
                        )
                    }
                    current.copy(widgetStates = updatedStates, lastDiagnostics = outcome.diagnostics)
                }
            }
            is TileFetchOutcome.TemporaryError -> {
                stateStore.update { current ->
                    val updatedStates = current.widgetStates.toMutableMap()
                    for (cfg in configsToSync) {
                        val prev = updatedStates[cfg.appWidgetId.toString()] ?: WidgetRenderState(cfg.appWidgetId)
                        updatedStates[cfg.appWidgetId.toString()] = prev.copy(
                            isStale = prev.hasAnyValue,
                            isRefreshing = false,
                            needsNewKey = false,
                            hasKeyConfigured = true,
                            errorMessage = outcome.message,
                        )
                    }
                    current.copy(widgetStates = updatedStates, lastDiagnostics = outcome.diagnostics)
                }
            }
        }
    }

    /**
     * Ad-hoc query used by the in-app Data Explorer tab.
     */
    suspend fun fetchExplorerMetrics(
        tiles: List<WidgetTileConfig>,
        timeFrame: TimeFrameSpec,
    ): TileFetchOutcome {
        val state = stateStore.getState()
        val apiKey = credentialStore.getApiKey()
            ?: return TileFetchOutcome.AuthError(
                message = "Save your Garmin Personal API key in Settings first.",
                diagnostics = emptyList(),
            )
        val cached = credentialStore.getBearerToken(apiKey)
        val reqs = tiles.map { TileFetchRequest(it, timeFrame) }
        val outcome = apiClient.fetchForTiles(
            apiKey = apiKey,
            cachedToken = cached?.token,
            cachedExpiresAtEpochSeconds = cached?.expiresAtEpochSeconds,
            tileRequests = reqs,
            unitSystem = state.settings.unitSystem,
            onTokenRefreshed = { t, e -> credentialStore.saveBearerToken(t, e, apiKey) },
        )
        val diags = when (outcome) {
            is TileFetchOutcome.Success -> outcome.diagnostics
            is TileFetchOutcome.AuthError -> {
                credentialStore.clearBearerToken()
                outcome.diagnostics
            }
            is TileFetchOutcome.TemporaryError -> outcome.diagnostics
        }
        stateStore.update { it.copy(lastDiagnostics = diags) }
        return outcome
    }

    suspend fun exportBackupJson(): String = AppBackupManager.exportJson(stateStore.getState())

    suspend fun importBackupJson(rawJson: String): Result<Int> =
        AppBackupManager.parseBackup(rawJson).map { backup ->
            stateStore.update { current -> AppBackupManager.applyBackup(current, backup) }
            backup.widgetConfigs.size
        }
}
