package com.personal.garminglance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.garminglance.data.AppSettings
import com.personal.garminglance.data.PersistedAppState
import com.personal.garminglance.data.TimeFrameSpec
import com.personal.garminglance.data.WidgetConfig
import com.personal.garminglance.data.WidgetTileConfig

private enum class AppTab(val label: String, val glyph: String) {
    HOME("Home", "⌂"),
    HEALTH("Health", "♥"),
    WIDGETS("Widgets", "▦"),
    SETTINGS("Settings", "⚙"),
}

@Composable
fun MainScreen(
    appState: PersistedAppState,
    activeWidgetIds: List<Int>,
    maskedKeyHint: String?,
    isTesting: Boolean,
    statusBanner: UiMessage?,
    explorerState: ExplorerUiState,
    onTestConnection: (String) -> Unit,
    onClearKey: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSyncIntervalChange: (Int) -> Unit,
    onSaveWidgetConfig: (WidgetConfig) -> Unit,
    onRefreshAllWidgets: () -> Unit,
    onFetchExplorer: (List<WidgetTileConfig>, TimeFrameSpec) -> Unit,
    onRequestHealthConnectPermissions: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onExportBackup: suspend () -> String,
    onImportBackup: suspend (String) -> Result<Int>,
) {
    var selectedTab by remember { mutableIntStateOf(if (maskedKeyHint == null) 3 else 0) }
    var editingWidgetId by remember { mutableStateOf<Int?>(null) }
    var showExplorerOverlay by remember { mutableStateOf(false) }

    editingWidgetId?.let { id ->
        val config = appState.configFor(id) ?: WidgetConfig(appWidgetId = id, tiles = emptyList())
        WidgetEditorScreen(
            initialConfig = config,
            existingRenderState = appState.stateFor(id),
            unitSystem = appState.settings.unitSystem,
            activityTypes = appState.activityTypes,
            dataSourceSettings = appState.settings.dataSources,
            onSave = { updated ->
                onSaveWidgetConfig(updated)
                editingWidgetId = null
            },
            onCancel = { editingWidgetId = null },
        )
        return
    }

    if (showExplorerOverlay) {
        Column(modifier = Modifier.fillMaxSize().background(AppColors.Background)) {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                TextButton(onClick = { showExplorerOverlay = false }, modifier = Modifier.align(Alignment.CenterStart)) {
                    Text("‹ Back to Health", color = AppColors.Distance, fontWeight = FontWeight.SemiBold)
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                ExplorerTab(
                    uiState = explorerState,
                    unitSystem = appState.settings.unitSystem,
                    activityTypes = appState.activityTypes,
                    dataSourceSettings = appState.settings.dataSources,
                    onFetch = onFetchExplorer,
                )
            }
        }
        return
    }

    Scaffold(
        containerColor = AppColors.Background,
        bottomBar = {
            NavigationBar(containerColor = AppColors.Surface, tonalElevation = 0.dp) {
                AppTab.entries.forEachIndexed { index, tab ->
                    val selected = selectedTab == index
                    NavigationBarItem(
                        selected = selected,
                        onClick = { selectedTab = index },
                        icon = {
                            Box(
                                modifier = Modifier
                                    .background(
                                        if (selected) AppColors.Distance.copy(alpha = 0.16f) else Color.Transparent,
                                        RoundedCornerShape(10.dp),
                                    )
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                            ) {
                                Text(tab.glyph, fontSize = 16.sp, color = if (selected) AppColors.Distance else AppColors.TextMuted)
                            }
                        },
                        label = {
                            Text(tab.label, fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedTextColor = AppColors.Distance,
                            unselectedTextColor = AppColors.TextMuted,
                            indicatorColor = Color.Transparent,
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (AppTab.entries[selectedTab]) {
                AppTab.HOME -> HomeTab(
                    richHealth = appState.richHealth,
                    settings = appState.settings,
                    hasApiKey = maskedKeyHint != null,
                    isSyncing = isTesting,
                    onSyncNow = onRefreshAllWidgets,
                    onOpenSettings = { selectedTab = 3 },
                    onOpenHealth = { selectedTab = 1 },
                )
                AppTab.HEALTH -> HealthTab(
                    richHealth = appState.richHealth,
                    settings = appState.settings,
                    onOpenExplorer = { showExplorerOverlay = true },
                )
                AppTab.WIDGETS -> WidgetsTab(
                    appState = appState,
                    activeCustomWidgetIds = activeWidgetIds,
                    onEditCustomWidget = { editingWidgetId = it },
                    onRefreshAll = onRefreshAllWidgets,
                    onToggleWallpaperColors = { enabled -> onUpdateSettings { it.copy(useWallpaperColors = enabled) } },
                )
                AppTab.SETTINGS -> SettingsTab(
                    settings = appState.settings,
                    richHealth = appState.richHealth,
                    maskedKeyHint = maskedKeyHint,
                    isTesting = isTesting,
                    statusBanner = statusBanner,
                    diagnostics = appState.lastDiagnostics,
                    onTestConnection = onTestConnection,
                    onClearKey = onClearKey,
                    onUpdateSettings = onUpdateSettings,
                    onSyncIntervalChange = onSyncIntervalChange,
                    onRequestHealthConnectPermissions = onRequestHealthConnectPermissions,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onExportBackup = onExportBackup,
                    onImportBackup = onImportBackup,
                )
            }
        }
    }
}
