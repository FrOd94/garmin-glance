package com.personal.garminglance

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.garminglance.data.HealthConnectSource
import com.personal.garminglance.ui.GarminGlanceTheme
import com.personal.garminglance.ui.MainScreen
import com.personal.garminglance.ui.MainViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    private val healthConnectLauncher = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) {
        viewModel.onHealthConnectPermissionsUpdated()
    }

    private val notificationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Alert evaluation checks permission automatically */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color(0xFF090C12).toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color(0xFF090C12).toArgb()),
        )

        setContent {
            GarminGlanceTheme {
                val appState by viewModel.appState.collectAsStateWithLifecycle()
                val activeWidgetIds by viewModel.activeWidgetIds.collectAsStateWithLifecycle()
                val maskedKeyHint by viewModel.maskedKeyHint.collectAsStateWithLifecycle()
                val isTesting by viewModel.isTesting.collectAsStateWithLifecycle()
                val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
                val explorerState by viewModel.explorerState.collectAsStateWithLifecycle()

                Box(modifier = Modifier.safeDrawingPadding()) {
                    MainScreen(
                        appState = appState,
                        activeWidgetIds = activeWidgetIds,
                        maskedKeyHint = maskedKeyHint,
                        isTesting = isTesting,
                        statusBanner = statusBanner,
                        explorerState = explorerState,
                        onTestConnection = viewModel::saveAndTestConnection,
                        onClearKey = viewModel::clearSavedKey,
                        onUpdateSettings = viewModel::updateSettings,
                        onSyncIntervalChange = viewModel::updateSyncInterval,
                        onSaveWidgetConfig = viewModel::saveWidgetConfig,
                        onRefreshAllWidgets = viewModel::refreshAllWidgetsNow,
                        onFetchExplorer = viewModel::fetchExplorer,
                        onRequestHealthConnectPermissions = {
                            runCatching {
                                healthConnectLauncher.launch(HealthConnectSource.REQUIRED_READ_PERMISSIONS)
                            }
                        },
                        onRequestNotificationPermission = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                runCatching {
                                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                        },
                        onExportBackup = viewModel::exportBackupJson,
                        onImportBackup = viewModel::importBackupJson,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPlacedWidgetIds()
    }
}
