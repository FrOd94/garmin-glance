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

    val appStateFlow: Flow<PersistedAppState> = stateStore.stateFlow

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
        if (apiKey.isNullOrBlank()) {
            return stateStore.update { current ->
                val updatedStates = current.widgetStates.toMutableMap()
                for (id in targetWidgetIds) {
                    val prev = updatedStates[id.toString()] ?: WidgetRenderState(id)
                    updatedStates[id.toString()] = prev.copy(
                        hasKeyConfigured = false,
                        needsNewKey = true,
                        isRefreshing = false,
                        errorMessage = "Paste your Garmin Personal API key to connect.",
                    )
                }
                current.copy(widgetStates = updatedStates)
            }
        }

        val configsToSync = targetWidgetIds.mapNotNull { id ->
            state.configFor(id)?.takeIf { it.tiles.isNotEmpty() }
        }
        if (configsToSync.isEmpty()) {
            return state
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
                        )
                    }
                    current.copy(
                        widgetStates = updatedStates,
                        lastDiagnostics = outcome.diagnostics,
                        tokenExpiresAtEpochSeconds = outcome.tokenExpiresAtEpochSeconds,
                        lastGlobalSyncEpochMillis = now,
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
}
