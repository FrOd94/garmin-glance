package com.personal.garminglance.data

import android.content.Context
import com.personal.garminglance.security.SecureCredentialStore
import kotlinx.coroutines.flow.Flow

/**
 * Coordinates encrypted API key storage, Garmin Connect Personal API fetches,
 * and local snapshot caching.
 */
class GarminRepository(
    context: Context,
    private val apiClient: GarminApiClient = GarminApiClient(),
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
) {
    private val appContext = context.applicationContext
    private val credentialStore = SecureCredentialStore(appContext)
    private val snapshotStore = SnapshotStore(appContext)

    val snapshotFlow: Flow<DashboardSnapshot> = snapshotStore.snapshotFlow

    fun hasApiKey(): Boolean = credentialStore.hasApiKey()

    fun getMaskedKeyHint(): String? = credentialStore.getMaskedKeyHint()

    suspend fun saveApiKey(rawKey: String) {
        credentialStore.saveApiKey(rawKey)
        snapshotStore.update { current ->
            current.copy(
                hasKeyConfigured = true,
                needsNewKey = false,
                errorMessage = null,
            )
        }
    }

    suspend fun removeApiKey() {
        credentialStore.clearApiKey()
        snapshotStore.update {
            DashboardSnapshot(hasKeyConfigured = false)
        }
    }

    suspend fun refresh(markRefreshing: Boolean = true): DashboardSnapshot {
        val apiKey = credentialStore.getApiKey()
        if (apiKey.isNullOrBlank()) {
            return snapshotStore.update { current ->
                current.copy(
                    hasKeyConfigured = false,
                    needsNewKey = true,
                    isRefreshing = false,
                    errorMessage = "Paste your Garmin Personal API key to connect.",
                )
            }
        }

        if (markRefreshing) {
            snapshotStore.update { it.copy(isRefreshing = true) }
        }

        val cached = credentialStore.getBearerToken(apiKey)
        val result = apiClient.fetchDashboardMetrics(
            apiKey = apiKey,
            cachedToken = cached?.token,
            cachedExpiresAtEpochSeconds = cached?.expiresAtEpochSeconds,
            onTokenRefreshed = { newToken, newExpiry ->
                credentialStore.saveBearerToken(newToken, newExpiry, apiKey)
            },
        )

        return when (result) {
            is FetchResult.Success -> {
                snapshotStore.update {
                    DashboardSnapshot(
                        sleepScore = result.sleepScore,
                        sleepDurationSeconds = result.sleepDurationSeconds,
                        weeklyDistanceMeters = result.weeklyDistanceMeters,
                        stepsToday = result.stepsToday,
                        stepGoalToday = result.stepGoalToday,
                        bodyBatteryCurrent = result.bodyBatteryCurrent,
                        bodyBatteryMin = result.bodyBatteryMin,
                        bodyBatteryMax = result.bodyBatteryMax,
                        lastUpdatedEpochMillis = nowMillis(),
                        isStale = false,
                        isRefreshing = false,
                        needsNewKey = false,
                        hasKeyConfigured = true,
                        errorMessage = null,
                        tokenExpiresAtEpochSeconds = result.tokenExpiresAtEpochSeconds,
                        diagnostics = result.diagnostics,
                    )
                }
            }

            is FetchResult.AuthError -> {
                credentialStore.clearBearerToken()
                // Keep last saved values visible so the user doesn't lose context,
                // while clearly flagging them as old and prompting for a new key.
                snapshotStore.update { current ->
                    current.copy(
                        isStale = current.hasAnyMetric,
                        isRefreshing = false,
                        needsNewKey = true,
                        hasKeyConfigured = true,
                        errorMessage = result.message,
                        diagnostics = result.diagnostics,
                    )
                }
            }

            is FetchResult.TemporaryError -> {
                // Offline or temporary failure: preserve the last values and mark them as old.
                snapshotStore.update { current ->
                    current.copy(
                        isStale = current.hasAnyMetric,
                        isRefreshing = false,
                        needsNewKey = false,
                        hasKeyConfigured = true,
                        errorMessage = result.message,
                        diagnostics = result.diagnostics,
                    )
                }
            }
        }
    }
}
