package com.personal.garminglance.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.personal.garminglance.data.AppSettings
import com.personal.garminglance.data.GarminRepository
import com.personal.garminglance.data.PersistedAppState
import com.personal.garminglance.data.TimeFrameSpec
import com.personal.garminglance.data.TileFetchOutcome
import com.personal.garminglance.data.WidgetConfig
import com.personal.garminglance.data.WidgetTileConfig
import com.personal.garminglance.widget.RichWidgetsUpdater
import com.personal.garminglance.worker.GarminSyncWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class UiMessage(
    val text: String,
    val isError: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = GarminRepository(application)

    val appState: StateFlow<PersistedAppState> = repository.appStateFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PersistedAppState(),
    )

    private val _maskedKeyHint = MutableStateFlow(repository.getMaskedKeyHint())
    val maskedKeyHint: StateFlow<String?> = _maskedKeyHint.asStateFlow()

    private val _isTesting = MutableStateFlow(false)
    val isTesting: StateFlow<Boolean> = _isTesting.asStateFlow()

    private val _statusBanner = MutableStateFlow<UiMessage?>(null)
    val statusBanner: StateFlow<UiMessage?> = _statusBanner.asStateFlow()

    private val _explorerState = MutableStateFlow(ExplorerUiState())
    val explorerState: StateFlow<ExplorerUiState> = _explorerState.asStateFlow()

    private val _activeWidgetIds = MutableStateFlow<List<Int>>(emptyList())
    val activeWidgetIds: StateFlow<List<Int>> = _activeWidgetIds.asStateFlow()

    init {
        refreshPlacedWidgetIds()
    }

    fun refreshPlacedWidgetIds() {
        _activeWidgetIds.value = GarminSyncWorker.activeWidgetIds(getApplication())
    }

    fun saveAndTestConnection(rawKeyInput: String) {
        viewModelScope.launch {
            val trimmed = rawKeyInput.trim()
            if (trimmed.isNotEmpty()) {
                runCatching { repository.saveApiKey(trimmed) }.onFailure {
                    _statusBanner.value = UiMessage("Could not save API key securely.", isError = true)
                    return@launch
                }
                _maskedKeyHint.value = repository.getMaskedKeyHint()
                // Saving a new Personal API key should immediately enable API syncing (preserving Watch/HC).
                val currentSources = repository.getState().settings.dataSources
                if (!currentSources.effectiveApiEnabled()) {
                    repository.updateSettings { s ->
                        s.copy(
                            dataSources = s.dataSources.copy(
                                mode = if (s.dataSources.mode == com.personal.garminglance.data.DataSourceMode.WATCH_ONLY) {
                                    com.personal.garminglance.data.DataSourceMode.HYBRID
                                } else {
                                    s.dataSources.mode
                                },
                                personalApiEnabled = true,
                                watchBridgeEnabled = true,
                            )
                        )
                    }
                }
                GarminSyncWorker.scheduleFromSettings(getApplication(), forceUpdate = true)
            } else if (!repository.hasApiKey()) {
                _statusBanner.value = UiMessage("Paste your Garmin Personal API key first.", isError = true)
                return@launch
            }

            // Never falsely report API sync success when Personal API is switched off in Data Sources.
            if (!repository.getState().settings.dataSources.effectiveApiEnabled()) {
                _statusBanner.value = UiMessage(
                    "Personal API is turned off in Data Sources. Switch to Hybrid or enable Garmin Personal API to sync Sleep Score & API metrics.",
                    isError = true,
                )
                return@launch
            }

            _isTesting.value = true
            _statusBanner.value = null

            val placedIds = GarminSyncWorker.activeWidgetIds(getApplication())
            _activeWidgetIds.value = placedIds
            val timeline = repository.getState().settings.recentTimelineDays
            val updated = repository.refreshRichHealth(daysBack = timeline.coerceAtLeast(7))
            if (placedIds.isNotEmpty()) {
                repository.refreshWidgets(placedIds, markRefreshing = true)
            }
            repository.refreshActivityTypesIfNeeded()
            RichWidgetsUpdater.updateAll(getApplication())

            _isTesting.value = false
            val diags = updated.lastDiagnostics
            val anyAuthFail = diags.any { !it.ok && (it.statusCode == 401 || it.statusCode == 403) }
            val anyFail = diags.any { !it.ok }
            _statusBanner.value = when {
                diags.isEmpty() -> UiMessage("No API calls were executed. Check Data Sources and try again.", isError = true)
                anyAuthFail -> UiMessage("API key rejected by Garmin. Please generate and paste a new key.", isError = true)
                anyFail && diags.none { it.ok && it.name != "Cached token" && it.name != "Token exchange" } ->
                    UiMessage("Connection check failed. See diagnostics below.", isError = true)
                anyFail -> UiMessage("Connected! Some endpoints returned warnings (see diagnostics).", isError = false)
                else -> UiMessage("Connected to Garmin! Sync completed.", isError = false)
            }
        }
    }

    fun clearSavedKey() {
        viewModelScope.launch {
            repository.removeApiKey()
            _maskedKeyHint.value = null
            _statusBanner.value = UiMessage("API key removed from this device.", isError = false)
            RichWidgetsUpdater.updateAll(getApplication())
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            val updated = repository.updateSettings(transform)
            GarminSyncWorker.scheduleFromSettings(getApplication(), forceUpdate = true)
            val placedIds = GarminSyncWorker.activeWidgetIds(getApplication())
            if (placedIds.isNotEmpty()) {
                repository.refreshWidgets(placedIds, markRefreshing = false)
            }
            RichWidgetsUpdater.updateAll(getApplication())
        }
    }

    fun updateSyncInterval(intervalMinutes: Int) {
        viewModelScope.launch {
            val updated = repository.updateSettings { it.copy(syncIntervalMinutes = intervalMinutes) }
            val requireNetwork = updated.settings.dataSources.mode == com.personal.garminglance.data.DataSourceMode.API_ONLY
            GarminSyncWorker.schedulePeriodic(getApplication(), intervalMinutes, forceUpdate = true, requireNetwork = requireNetwork)
        }
    }

    fun saveWidgetConfig(config: WidgetConfig) {
        viewModelScope.launch {
            repository.saveWidgetConfig(config)
            RichWidgetsUpdater.updateAll(getApplication())
            if (config.tiles.isNotEmpty()) {
                repository.refreshWidgets(listOf(config.appWidgetId), markRefreshing = true)
                RichWidgetsUpdater.updateAll(getApplication())
            }
        }
    }

    fun refreshAllWidgetsNow() {
        viewModelScope.launch {
            _isTesting.value = true
            val placedIds = GarminSyncWorker.activeWidgetIds(getApplication())
            _activeWidgetIds.value = placedIds
            val timeline = repository.getState().settings.recentTimelineDays
            repository.refreshRichHealth(daysBack = timeline.coerceAtLeast(7))
            if (placedIds.isNotEmpty()) {
                repository.refreshWidgets(placedIds, markRefreshing = true)
            }
            RichWidgetsUpdater.updateAll(getApplication())
            _isTesting.value = false
        }
    }

    fun onHealthConnectPermissionsUpdated() {
        refreshAllWidgetsNow()
    }

    fun fetchExplorer(tiles: List<WidgetTileConfig>, timeFrame: TimeFrameSpec) {
        viewModelScope.launch {
            _explorerState.value = _explorerState.value.copy(
                isLoading = true,
                errorMessage = null,
                lastTimeFrame = timeFrame,
            )
            when (val outcome = repository.fetchExplorerMetrics(tiles, timeFrame)) {
                is TileFetchOutcome.Success -> {
                    val pairs = tiles.mapNotNull { t ->
                        outcome.valuesByTileId[t.id]?.let { t to it }
                    }
                    _explorerState.value = ExplorerUiState(
                        isLoading = false,
                        lastResults = pairs,
                        lastTimeFrame = timeFrame,
                        errorMessage = outcome.partialErrorMessage,
                        diagnostics = outcome.diagnostics,
                    )
                }
                is TileFetchOutcome.AuthError -> {
                    _explorerState.value = ExplorerUiState(
                        isLoading = false,
                        lastResults = emptyList(),
                        lastTimeFrame = timeFrame,
                        errorMessage = outcome.message,
                        diagnostics = outcome.diagnostics,
                    )
                }
                is TileFetchOutcome.TemporaryError -> {
                    _explorerState.value = ExplorerUiState(
                        isLoading = false,
                        lastResults = _explorerState.value.lastResults,
                        lastTimeFrame = timeFrame,
                        errorMessage = outcome.message,
                        diagnostics = outcome.diagnostics,
                    )
                }
            }
        }
    }
}
