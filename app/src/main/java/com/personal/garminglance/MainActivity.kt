package com.personal.garminglance

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.garminglance.ui.GarminGlanceTheme
import com.personal.garminglance.ui.MainScreen
import com.personal.garminglance.ui.MainViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color(0xFF090C12).toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color(0xFF090C12).toArgb()),
        )

        setContent {
            GarminGlanceTheme {
                val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
                val maskedKeyHint by viewModel.maskedKeyHint.collectAsStateWithLifecycle()
                val isTesting by viewModel.isTesting.collectAsStateWithLifecycle()
                val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

                Box(modifier = Modifier.safeDrawingPadding()) {
                    MainScreen(
                        snapshot = snapshot,
                        maskedKeyHint = maskedKeyHint,
                        isTesting = isTesting,
                        statusBanner = statusBanner,
                        onTestConnection = viewModel::saveAndTestConnection,
                        onClearKey = viewModel::clearSavedKey,
                    )
                }
            }
        }
    }
}
