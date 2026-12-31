package com.personal.garminglance.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.garminglance.data.PersistedAppState
import com.personal.garminglance.data.TimeFrameSpec
import com.personal.garminglance.data.UnitSystem
import com.personal.garminglance.data.WidgetConfig
import com.personal.garminglance.data.WidgetTileConfig
import com.personal.garminglance.widget.GarminGlanceWidgetReceiver

private enum class AppTab(val label: String) {
    WIDGETS("Widgets"),
    EXPLORER("Explorer"),
    SETTINGS("Settings"),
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
    onUnitSystemChange: (UnitSystem) -> Unit,
    onSyncIntervalChange: (Int) -> Unit,
    onSaveWidgetConfig: (WidgetConfig) -> Unit,
    onRefreshAllWidgets: () -> Unit,
    onFetchExplorer: (List<WidgetTileConfig>, TimeFrameSpec) -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(if (maskedKeyHint == null) 2 else 0) }
    var editingWidgetId by remember { mutableStateOf<Int?>(null) }

    editingWidgetId?.let { id ->
        val config = appState.configFor(id) ?: WidgetConfig(appWidgetId = id, tiles = emptyList())
        WidgetEditorScreen(
            initialConfig = config,
            existingRenderState = appState.stateFor(id),
            unitSystem = appState.settings.unitSystem,
            activityTypes = appState.activityTypes,
            onSave = { updated ->
                onSaveWidgetConfig(updated)
                editingWidgetId = null
            },
            onCancel = { editingWidgetId = null },
        )
        return
    }

    Scaffold(
        containerColor = AppColors.Background,
        bottomBar = {
            NavigationBar(
                containerColor = AppColors.Surface,
                tonalElevation = 0.dp,
            ) {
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
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = when (tab) {
                                        AppTab.WIDGETS -> "▦"
                                        AppTab.EXPLORER -> "⌕"
                                        AppTab.SETTINGS -> "⚙"
                                    },
                                    fontSize = 16.sp,
                                    color = if (selected) AppColors.Distance else AppColors.TextMuted,
                                )
                            }
                        },
                        label = {
                            Text(
                                text = tab.label,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (AppTab.entries[selectedTab]) {
                AppTab.WIDGETS -> WidgetsTab(
                    appState = appState,
                    activeWidgetIds = activeWidgetIds,
                    hasApiKey = maskedKeyHint != null,
                    onEditWidget = { editingWidgetId = it },
                    onRefreshAll = onRefreshAllWidgets,
                    onGoToSettings = { selectedTab = 2 },
                )
                AppTab.EXPLORER -> ExplorerTab(
                    uiState = explorerState,
                    unitSystem = appState.settings.unitSystem,
                    activityTypes = appState.activityTypes,
                    onFetch = onFetchExplorer,
                )
                AppTab.SETTINGS -> SettingsTab(
                    settings = appState.settings,
                    maskedKeyHint = maskedKeyHint,
                    isTesting = isTesting,
                    statusBanner = statusBanner,
                    diagnostics = appState.lastDiagnostics,
                    onTestConnection = onTestConnection,
                    onClearKey = onClearKey,
                    onUnitSystemChange = onUnitSystemChange,
                    onSyncIntervalChange = onSyncIntervalChange,
                )
            }
        }
    }
}

@Composable
private fun WidgetsTab(
    appState: PersistedAppState,
    activeWidgetIds: List<Int>,
    hasApiKey: Boolean,
    onEditWidget: (Int) -> Unit,
    onRefreshAll: () -> Unit,
    onGoToSettings: () -> Unit,
) {
    val context = LocalContext.current
    var showManualPinDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Garmin Glance",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary,
                )
                Text(
                    text = "Manage each placed widget's custom metrics & time frames.",
                    fontSize = 12.sp,
                    color = AppColors.TextSecondary,
                )
            }
            if (activeWidgetIds.isNotEmpty() && hasApiKey) {
                TextButton(onClick = onRefreshAll) {
                    Text("Sync All", color = AppColors.Distance, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (!hasApiKey) {
            Surface(
                color = AppColors.Warning.copy(alpha = 0.14f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, AppColors.Warning.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onGoToSettings),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Connect your Garmin Personal API Key",
                        color = AppColors.Warning,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                    )
                    Text(
                        text = "Tap here to paste your key in Settings so widgets & Explorer can sync.",
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        // Pin new widget button
        Button(
            onClick = {
                val manager = AppWidgetManager.getInstance(context)
                val provider = ComponentName(context, GarminGlanceWidgetReceiver::class.java)
                val requested = if (manager.isRequestPinAppWidgetSupported) {
                    runCatching { manager.requestPinAppWidget(provider, null, null) }.getOrDefault(false)
                } else false
                if (!requested) {
                    showManualPinDialog = true
                }
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = AppColors.Distance,
                contentColor = Color(0xFF05131E),
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text("+ Add New Widget to Home Screen", fontWeight = FontWeight.Bold)
        }

        if (activeWidgetIds.isEmpty()) {
            Surface(
                color = AppColors.Surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, AppColors.Border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "No widgets placed yet",
                        color = AppColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Tap the button above (or long-press your home screen → Widgets → Garmin Custom Grid). New widgets start empty until you pick their tiles.",
                        color = AppColors.TextMuted,
                        fontSize = 12.sp,
                    )
                }
            }
        } else {
            activeWidgetIds.forEach { widgetId ->
                val config = appState.configFor(widgetId)
                val renderState = appState.stateFor(widgetId)
                val title = config?.title?.takeIf { it.isNotBlank() } ?: "Widget #$widgetId"
                val tiles = config?.tiles.orEmpty()

                Surface(
                    color = AppColors.Surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, AppColors.Border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onEditWidget(widgetId) },
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(title, color = AppColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = buildString {
                                        append("${tiles.size} metric(s)")
                                        if (config != null) append(" • default ${config.defaultTimeFrame.shortLabel()}")
                                        if (renderState?.lastUpdatedEpochMillis != null) {
                                            append(" • ${renderState.formattedLastUpdated()}")
                                        }
                                    },
                                    color = if (renderState?.isStale == true) AppColors.Warning else AppColors.TextMuted,
                                    fontSize = 11.sp,
                                )
                            }
                            OutlinedButton(
                                onClick = { onEditWidget(widgetId) },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, AppColors.Distance),
                            ) {
                                Text("Configure", color = AppColors.Distance, fontSize = 12.sp)
                            }
                        }

                        if (tiles.isEmpty()) {
                            Text(
                                text = "Empty — tap Configure to choose custom metrics & time frames.",
                                color = AppColors.TextMuted,
                                fontSize = 12.sp,
                            )
                        } else {
                            val defaultTf = config!!.defaultTimeFrame
                            tiles.take(4).chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    pair.forEach { tile ->
                                        MetricPreviewTile(
                                            tile = tile,
                                            value = renderState?.valuesByTileId?.get(tile.id),
                                            unitSystem = appState.settings.unitSystem,
                                            defaultTimeFrame = defaultTf,
                                            isStale = renderState?.isStale == true,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (pair.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                            if (tiles.size > 4) {
                                Text(
                                    text = "+ ${tiles.size - 4} more scrollable tile(s) on widget",
                                    color = AppColors.Distance,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showManualPinDialog) {
        AlertDialog(
            onDismissRequest = { showManualPinDialog = false },
            containerColor = AppColors.Surface,
            title = { Text("Add Widget Manually", color = AppColors.TextPrimary) },
            text = {
                Text(
                    "Long-press an empty space on your home screen → tap Widgets → find Garmin Glance → drag Garmin Custom Grid onto your screen.",
                    color = AppColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = { showManualPinDialog = false }) {
                    Text("Got it", color = AppColors.Distance)
                }
            },
        )
    }
}
