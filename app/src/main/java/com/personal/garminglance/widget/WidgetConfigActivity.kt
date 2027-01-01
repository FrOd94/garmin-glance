package com.personal.garminglance.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.personal.garminglance.data.ActivityTypeOption
import com.personal.garminglance.data.GarminRepository
import com.personal.garminglance.data.PersistedAppState
import com.personal.garminglance.data.WidgetConfig
import com.personal.garminglance.ui.GarminGlanceTheme
import com.personal.garminglance.ui.WidgetEditorScreen
import com.personal.garminglance.worker.GarminSyncWorker
import kotlinx.coroutines.launch

/**
 * Android widget configuration activity launched when placing a new widget or
 * tapping the widget's edit button. Newly placed widgets start empty until the
 * user selects tiles here.
 */
class WidgetConfigActivity : ComponentActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Cancel placement if the user backs out before saving a new widget.
        setResult(RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color(0xFF090C12).toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color(0xFF090C12).toArgb()),
        )

        val repository = GarminRepository(applicationContext)

        setContent {
            GarminGlanceTheme {
                val scope = rememberCoroutineScope()
                var appState by remember { mutableStateOf<PersistedAppState?>(null) }
                var activityTypes by remember { mutableStateOf(ActivityTypeOption.FALLBACK_LIST) }

                LaunchedEffect(appWidgetId) {
                    val loaded = repository.getState()
                    appState = loaded
                    activityTypes = loaded.activityTypes
                    // Best-effort refresh of Garmin activity types list
                    activityTypes = repository.refreshActivityTypesIfNeeded()
                }

                val loaded = appState
                if (loaded != null) {
                    val initialConfig = loaded.configFor(appWidgetId)
                        ?: WidgetConfig(appWidgetId = appWidgetId, tiles = emptyList())
                    Box(modifier = Modifier.safeDrawingPadding()) {
                        WidgetEditorScreen(
                            initialConfig = initialConfig,
                            existingRenderState = loaded.stateFor(appWidgetId),
                            unitSystem = loaded.settings.unitSystem,
                            activityTypes = activityTypes,
                            dataSourceSettings = loaded.settings.dataSources,
                            onSave = { updatedConfig ->
                                scope.launch {
                                    repository.saveWidgetConfig(updatedConfig)
                                    GarminGlanceWidget().updateAllSafe(applicationContext)
                                    if (updatedConfig.tiles.isNotEmpty()) {
                                        GarminSyncWorker.enqueueImmediate(applicationContext, appWidgetId)
                                    }
                                    val resultValue = Intent().apply {
                                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                                    }
                                    setResult(Activity.RESULT_OK, resultValue)
                                    finish()
                                }
                            },
                            onCancel = { finish() },
                        )
                    }
                }
            }
        }
    }
}
