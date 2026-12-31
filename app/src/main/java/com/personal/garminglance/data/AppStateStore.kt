package com.personal.garminglance.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.appStateDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "garmin_glance_app_state",
)

/**
 * Persists app settings, independent per-widget configurations, per-widget cached tile values,
 * fetched Garmin activity types, and redacted endpoint diagnostics.
 */
class AppStateStore(private val context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val stateFlow: Flow<PersistedAppState> = context.appStateDataStore.data.map { prefs ->
        val raw = prefs[KEY_STATE_JSON] ?: return@map PersistedAppState()
        runCatching { json.decodeFromString<PersistedAppState>(raw) }
            .getOrDefault(PersistedAppState())
    }

    suspend fun getState(): PersistedAppState = stateFlow.first()

    suspend fun update(transform: (PersistedAppState) -> PersistedAppState): PersistedAppState {
        var updated = PersistedAppState()
        context.appStateDataStore.edit { prefs ->
            val current = prefs[KEY_STATE_JSON]
                ?.let { raw -> runCatching { json.decodeFromString<PersistedAppState>(raw) }.getOrNull() }
                ?: PersistedAppState()
            updated = transform(current)
            prefs[KEY_STATE_JSON] = json.encodeToString(updated)
        }
        return updated
    }

    suspend fun saveWidgetConfig(config: WidgetConfig): PersistedAppState = update { current ->
        current.copy(
            widgetConfigs = current.widgetConfigs + (config.appWidgetId.toString() to config),
        )
    }

    suspend fun deleteWidgets(appWidgetIds: IntArray): PersistedAppState = update { current ->
        val ids = appWidgetIds.map { it.toString() }.toSet()
        current.copy(
            widgetConfigs = current.widgetConfigs - ids,
            widgetStates = current.widgetStates - ids,
        )
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings): PersistedAppState = update { current ->
        current.copy(settings = transform(current.settings))
    }

    private companion object {
        val KEY_STATE_JSON = stringPreferencesKey("state_json")
    }
}
