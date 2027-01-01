package com.personal.garminglance.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.garminglance.data.PersistedAppState
import com.personal.garminglance.widget.WidgetGalleryCatalog

@Composable
fun WidgetsTab(
    appState: PersistedAppState,
    activeCustomWidgetIds: List<Int>,
    onEditCustomWidget: (Int) -> Unit,
    onRefreshAll: () -> Unit,
    onToggleWallpaperColors: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var filterIdx by remember { mutableIntStateOf(0) } // 0=All, 1=Home, 2=Lock
    var manualPinHint by remember { mutableStateOf<String?>(null) }

    val filtered = remember(filterIdx) {
        when (filterIdx) {
            1 -> WidgetGalleryCatalog.ALL.filter { !it.isLockScreen }
            2 -> WidgetGalleryCatalog.ALL.filter { it.isLockScreen }
            else -> WidgetGalleryCatalog.ALL
        }
    }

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
                Text("Widgets", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = AppColors.TextPrimary)
                Text("${WidgetGalleryCatalog.ALL.size} widget styles • Home & Lock Screen", fontSize = 12.sp, color = AppColors.TextSecondary)
            }
            TextButton(onClick = onRefreshAll) {
                Text("Sync All", color = AppColors.Distance, fontWeight = FontWeight.SemiBold)
            }
        }

        // Material You Wallpaper Colors toggle
        Surface(
            color = AppColors.Surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, AppColors.Border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text("Wallpaper colors", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
                    Text(
                        "Widgets take Material You colors from your wallpaper instead of the default dark palette.",
                        fontSize = 11.sp,
                        color = AppColors.TextMuted,
                    )
                }
                Switch(
                    checked = appState.settings.useWallpaperColors,
                    onCheckedChange = onToggleWallpaperColors,
                )
            }
        }

        // Filter pills
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillChip("All", filterIdx == 0) { filterIdx = 0 }
            PillChip("Home", filterIdx == 1) { filterIdx = 1 }
            PillChip("Lock", filterIdx == 2) { filterIdx = 2 }
        }

        // Placed Custom Grid widgets section
        if (activeCustomWidgetIds.isNotEmpty() && filterIdx != 2) {
            Text("YOUR CUSTOM GRID WIDGETS", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextMuted, letterSpacing = 0.8.sp)
            activeCustomWidgetIds.forEach { widgetId ->
                val cfg = appState.configFor(widgetId)
                val render = appState.stateFor(widgetId)
                val title = cfg?.title?.takeIf { it.isNotBlank() } ?: "Custom Grid #$widgetId"
                Surface(
                    color = AppColors.Surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, AppColors.Border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onEditCustomWidget(widgetId) },
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(title, color = AppColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "${cfg?.tiles?.size ?: 0} tile(s)" + (render?.lastUpdatedEpochMillis?.let { " • ${render.formattedLastUpdated()}" } ?: ""),
                                    color = AppColors.TextMuted,
                                    fontSize = 11.sp,
                                )
                            }
                            OutlinedButton(
                                onClick = { onEditCustomWidget(widgetId) },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, AppColors.Distance),
                            ) {
                                Text("Configure", color = AppColors.Distance, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // Gallery cards
        Text(
            text = when (filterIdx) {
                1 -> "HOME SCREEN GALLERY"
                2 -> "LOCK SCREEN GALLERY"
                else -> "WIDGET GALLERY"
            },
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppColors.TextMuted,
            letterSpacing = 0.8.sp,
        )

        filtered.forEach { entry ->
            Surface(
                color = AppColors.Surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, AppColors.Border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.title, color = AppColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("${entry.sizeBadge} • ${entry.subtitle}", color = AppColors.TextMuted, fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            val manager = AppWidgetManager.getInstance(context)
                            val provider = ComponentName(context, entry.receiverClass)
                            val extras = android.os.Bundle().apply {
                                putParcelable(
                                    AppWidgetManager.EXTRA_APPWIDGET_PREVIEW,
                                    android.widget.RemoteViews(context.packageName, entry.previewLayoutRes),
                                )
                            }
                            val ok = if (manager.isRequestPinAppWidgetSupported) {
                                runCatching { manager.requestPinAppWidget(provider, extras, null) }.getOrDefault(false)
                            } else false
                            if (!ok) manualPinHint = entry.title
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (entry.isLockScreen) AppColors.Sleep else AppColors.Distance),
                    ) {
                        Text(
                            text = if (entry.isLockScreen) "Guide" else "Add",
                            color = if (entry.isLockScreen) AppColors.Sleep else AppColors.Distance,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }

    manualPinHint?.let { title ->
        AlertDialog(
            onDismissRequest = { manualPinHint = null },
            containerColor = AppColors.Surface,
            title = { Text("Add $title", color = AppColors.TextPrimary) },
            text = {
                Text(
                    "Long-press an empty space on your Home Screen (or Lock Screen on One UI) → tap Widgets → find Garmin Glance → drag \"$title\" into place.",
                    color = AppColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = { manualPinHint = null }) {
                    Text("Got it", color = AppColors.Distance)
                }
            },
        )
    }
}
