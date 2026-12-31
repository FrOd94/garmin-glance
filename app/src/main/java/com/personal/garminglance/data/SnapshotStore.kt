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

private val Context.snapshotDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "garmin_snapshot_store",
)

/**
 * Stores the non-secret latest metric snapshot so both the Compose screen and the
 * Glance home screen widget stay in sync and retain old values when offline.
 */
class SnapshotStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    val snapshotFlow: Flow<DashboardSnapshot> = context.snapshotDataStore.data.map { prefs ->
        val raw = prefs[KEY_SNAPSHOT_JSON] ?: return@map DashboardSnapshot()
        runCatching { json.decodeFromString<DashboardSnapshot>(raw) }
            .getOrDefault(DashboardSnapshot())
    }

    suspend fun getSnapshot(): DashboardSnapshot = snapshotFlow.first()

    suspend fun update(transform: (DashboardSnapshot) -> DashboardSnapshot): DashboardSnapshot {
        var updated = DashboardSnapshot()
        context.snapshotDataStore.edit { prefs ->
            val current = prefs[KEY_SNAPSHOT_JSON]
                ?.let { raw -> runCatching { json.decodeFromString<DashboardSnapshot>(raw) }.getOrNull() }
                ?: DashboardSnapshot()
            updated = transform(current)
            prefs[KEY_SNAPSHOT_JSON] = json.encodeToString(updated)
        }
        return updated
    }

    private companion object {
        val KEY_SNAPSHOT_JSON = stringPreferencesKey("snapshot_json")
    }
}
