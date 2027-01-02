package com.personal.garminglance.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseFeaturesAndPolicyTest {

    @Test
    fun switchMode_enteringHybridFromWatchOnly_enablesApiAndWatch() {
        val watchOnly = DataSourceSettings(
            mode = DataSourceMode.WATCH_ONLY,
            personalApiEnabled = false,
            healthConnectEnabled = true,
            watchBridgeEnabled = true,
        )
        val hybrid = DataSourcePolicy.switchMode(watchOnly, DataSourceMode.HYBRID)
        assertEquals(DataSourceMode.HYBRID, hybrid.mode)
        assertTrue(hybrid.personalApiEnabled)
        assertTrue(hybrid.watchBridgeEnabled)
        assertTrue(hybrid.healthConnectEnabled)
        assertTrue(hybrid.effectiveApiEnabled())
    }

    @Test
    fun switchMode_enteringHybridFromApiOnly_enablesApiAndWatch() {
        val apiOnly = DataSourceSettings(
            mode = DataSourceMode.API_ONLY,
            personalApiEnabled = true,
            healthConnectEnabled = false,
            watchBridgeEnabled = false,
        )
        val hybrid = DataSourcePolicy.switchMode(apiOnly, DataSourceMode.HYBRID)
        assertEquals(DataSourceMode.HYBRID, hybrid.mode)
        assertTrue(hybrid.personalApiEnabled)
        assertTrue(hybrid.watchBridgeEnabled)
    }

    @Test
    fun afterSavingNewApiKey_promotesWatchOnlyToHybridAndEnablesApi() {
        val watchOnly = DataSourceSettings(
            mode = DataSourceMode.WATCH_ONLY,
            personalApiEnabled = false,
            healthConnectEnabled = true,
            watchBridgeEnabled = true,
        )
        val updated = DataSourcePolicy.afterSavingNewApiKey(watchOnly)
        assertEquals(DataSourceMode.HYBRID, updated.mode)
        assertTrue(updated.effectiveApiEnabled())
        assertTrue(updated.effectiveWatchEnabled())
        assertTrue(updated.effectiveHcEnabled())
    }

    @Test
    fun summarize_reflectsActualHybridSwitches() {
        val onlyHc = DataSourceSettings(
            mode = DataSourceMode.HYBRID,
            personalApiEnabled = false,
            healthConnectEnabled = true,
            watchBridgeEnabled = false,
        )
        assertEquals("Mode: Hybrid • Health Connect", DataSourcePolicy.summarize(onlyHc))

        val none = onlyHc.copy(healthConnectEnabled = false)
        assertEquals("Mode: Hybrid • None enabled", DataSourcePolicy.summarize(none))
    }

    @Test
    fun evaluateApiSyncBanner_neverClaimsSuccessOnEmptyDiagnostics() {
        val empty = DataSourcePolicy.evaluateApiSyncBanner(emptyList())
        assertTrue(empty.isError)
        assertTrue(empty.message.contains("No API calls"))

        val authFail = DataSourcePolicy.evaluateApiSyncBanner(
            listOf(EndpointDiagnostic("Token exchange", 401, false, "Unauthorized"))
        )
        assertTrue(authFail.isError)
        assertTrue(authFail.message.contains("rejected"))

        val ok = DataSourcePolicy.evaluateApiSyncBanner(
            listOf(EndpointDiagnostic("dailySleep", 200, true, "ok"))
        )
        assertFalse(ok.isError)
        assertTrue(ok.message.contains("Connected"))
    }

    @Test
    fun backupRoundTrip_preservesSettingsAndWidgetsWithoutHealthCache() {
        val original = PersistedAppState(
            settings = AppSettings(
                unitSystem = UnitSystem.IMPERIAL,
                syncIntervalMinutes = 60,
                recentTimelineDays = 14,
                useWallpaperColors = true,
                goals = UserGoals(dailyStepsGoal = 12_000, dailyFloorsGoal = 15, sleepDurationSecondsGoal = 27_000L),
            ),
            widgetConfigs = mapOf(
                "42" to WidgetConfig(
                    appWidgetId = 42,
                    title = "Sleep",
                    tiles = listOf(WidgetTileConfig(id = "t1", metric = MetricType.SLEEP_SCORE)),
                )
            ),
            lastDiagnostics = listOf(EndpointDiagnostic("secret", 200, true, "should not export")),
        )

        val json = AppBackupManager.exportJson(original, exportedAtIso = "2027-01-02T00:00:00Z")
        assertFalse(json.contains("should not export"))
        assertFalse(json.contains("tokenExpiresAtEpochSeconds"))

        val parsed = AppBackupManager.parseBackup(json).getOrThrow()
        val merged = AppBackupManager.applyBackup(PersistedAppState(lastDiagnostics = original.lastDiagnostics), parsed)
        assertEquals(UnitSystem.IMPERIAL, merged.settings.unitSystem)
        assertEquals(12_000, merged.settings.goals.dailyStepsGoal)
        assertEquals("Sleep", merged.widgetConfigs["42"]?.title)
        assertEquals(1, merged.lastDiagnostics.size)
    }

    @Test
    fun parseBackup_rejectsUnsupportedFutureSchema() {
        val res = AppBackupManager.parseBackup("""{"schemaVersion": 99}""")
        assertTrue(res.isFailure)
    }

    @Test
    fun isNewerVersion_handlesSemverProperly() {
        assertTrue(UpdateChecker.isNewerVersion("v2.0.3", "2.0.2"))
        assertTrue(UpdateChecker.isNewerVersion("v2.1.0", "2.0.10"))
        assertTrue(UpdateChecker.isNewerVersion("3.0.0", "v2.9.9"))
        assertFalse(UpdateChecker.isNewerVersion("v2.0.2", "2.0.2"))
        assertFalse(UpdateChecker.isNewerVersion("v2.0.1", "2.0.2"))
        assertFalse(UpdateChecker.isNewerVersion("nightly", "2.0.2"))
    }
}
