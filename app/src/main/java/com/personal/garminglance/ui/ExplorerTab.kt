package com.personal.garminglance.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.garminglance.data.ActivityTypeOption
import com.personal.garminglance.data.DataSourceSettings
import com.personal.garminglance.data.EndpointDiagnostic
import com.personal.garminglance.data.MetricCategory
import com.personal.garminglance.data.MetricType
import com.personal.garminglance.data.TimeFramePreset
import com.personal.garminglance.data.TimeFrameSpec
import com.personal.garminglance.data.TileValue
import com.personal.garminglance.data.UnitSystem
import com.personal.garminglance.data.WidgetTileConfig
import com.personal.garminglance.widget.MetricIconMapper
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class ExplorerUiState(
    val isLoading: Boolean = false,
    val lastResults: List<Pair<WidgetTileConfig, TileValue>> = emptyList(),
    val lastTimeFrame: TimeFrameSpec = TimeFrameSpec(TimeFramePreset.LAST_7_DAYS),
    val errorMessage: String? = null,
    val diagnostics: List<EndpointDiagnostic> = emptyList(),
)

@Composable
fun ExplorerTab(
    uiState: ExplorerUiState,
    unitSystem: UnitSystem,
    activityTypes: List<ActivityTypeOption>,
    dataSourceSettings: DataSourceSettings = DataSourceSettings(),
    onFetch: (List<WidgetTileConfig>, TimeFrameSpec) -> Unit,
) {
    val context = LocalContext.current
    var selectedCategory by remember { mutableStateOf(MetricCategory.DAILY_WELLNESS) }
    var showUnavailable by remember { mutableStateOf(false) }
    var selectedMetrics by remember { mutableStateOf(setOf(MetricType.STEPS, MetricType.DISTANCE, MetricType.RESTING_HR)) }
    var timeFrame by remember {
        mutableStateOf(
            TimeFrameSpec(
                preset = TimeFramePreset.LAST_7_DAYS,
                customStartDateIso = LocalDate.now().minusDays(6).format(DateTimeFormatter.ISO_LOCAL_DATE),
                customEndDateIso = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE),
            )
        )
    }
    var activityKey by remember { mutableStateOf(ActivityTypeOption.ALL.key) }

    fun showDatePicker(initialIso: String?, onPicked: (String) -> Unit) {
        val initial = initialIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
        DatePickerDialog(
            context,
            { _, year, month, day ->
                val picked = LocalDate.of(year, month + 1, day)
                onPicked(picked.format(DateTimeFormatter.ISO_LOCAL_DATE))
            },
            initial.year,
            initial.monthValue - 1,
            initial.dayOfMonth,
        ).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Data Explorer",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary,
            )
            Text(
                text = "Fetch any Garmin Personal API metric for any preset, rolling window, or custom date range.",
                fontSize = 12.sp,
                color = AppColors.TextSecondary,
            )
        }

        // Category & Metric selector
        Surface(
            color = AppColors.Surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, AppColors.Border),
            modifier = Modifier.fillMaxWidth(),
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
                    Text("1. Choose Metrics (${selectedMetrics.size})", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (showUnavailable) "Hide unavail." else "Show all",
                            fontSize = 11.sp,
                            color = AppColors.Distance,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { showUnavailable = !showUnavailable }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                        if (selectedMetrics.isNotEmpty()) {
                            Text(
                                text = "Clear",
                                fontSize = 12.sp,
                                color = AppColors.Error,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { selectedMetrics = emptySet() }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MetricCategory.entries.forEach { cat ->
                        PillChip(
                            text = cat.shortLabel,
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val visibleMetrics = MetricType.byCategory(selectedCategory)
                        .filter { showUnavailable || it.isAvailableFor(dataSourceSettings) }
                    if (visibleMetrics.isEmpty()) {
                        Text(
                            text = "No metrics available in ${dataSourceSettings.mode.label} mode here.",
                            fontSize = 11.sp,
                            color = AppColors.TextMuted,
                        )
                    }
                    visibleMetrics.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            pair.forEach { metric ->
                                val isSelected = metric in selectedMetrics
                                val accent = Color(metric.accentHex)
                                Surface(
                                    color = if (isSelected) accent.copy(alpha = 0.16f) else AppColors.SurfaceElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, if (isSelected) accent else AppColors.Border),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            selectedMetrics = if (isSelected) selectedMetrics - metric else selectedMetrics + metric
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(id = MetricIconMapper.iconFor(metric)),
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = metric.displayName,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (isSelected) AppColors.TextPrimary else AppColors.TextSecondary,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                if (selectedMetrics.any { it.supportsActivityFilter }) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Activity type filter", fontSize = 12.sp, color = AppColors.TextSecondary)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            activityTypes.forEach { act ->
                                PillChip(
                                    text = act.label,
                                    selected = activityKey.equals(act.key, ignoreCase = true),
                                    accent = AppColors.Steps,
                                    onClick = { activityKey = act.key },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Time frame picker (includes custom start/end date!)
        Surface(
            color = AppColors.Surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, AppColors.Border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("2. Time Frame", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
                TimeFramePicker(
                    spec = timeFrame,
                    presets = TimeFrameSpec.EXPLORER_PRESETS,
                    onChange = { timeFrame = it },
                    onPickCustomStartDate = {
                        showDatePicker(timeFrame.customStartDateIso) { picked ->
                            timeFrame = timeFrame.copy(customStartDateIso = picked)
                        }
                    },
                    onPickCustomEndDate = {
                        showDatePicker(timeFrame.customEndDateIso) { picked ->
                            timeFrame = timeFrame.copy(customEndDateIso = picked)
                        }
                    },
                )
            }
        }

        // Fetch button
        Button(
            onClick = {
                val tiles = selectedMetrics.map { metric ->
                    WidgetTileConfig(
                        id = "explorer_${metric.name}",
                        metric = metric,
                        activityTypeKey = activityKey,
                    )
                }
                onFetch(tiles, timeFrame)
            },
            enabled = selectedMetrics.isNotEmpty() && !uiState.isLoading,
            colors = ButtonDefaults.buttonColors(
                containerColor = AppColors.Distance,
                contentColor = Color(0xFF05131E),
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            if (uiState.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color(0xFF05131E),
                    strokeWidth = 2.dp,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Fetching from Garmin…", fontWeight = FontWeight.Bold)
            } else {
                Text("Fetch ${selectedMetrics.size} Metric(s)", fontWeight = FontWeight.Bold)
            }
        }

        // Error banner
        if (uiState.errorMessage != null) {
            Surface(
                color = AppColors.Error.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AppColors.Error.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = uiState.errorMessage,
                    color = AppColors.Error,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        // Results grid
        if (uiState.lastResults.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "RESULTS • ${uiState.lastTimeFrame.shortLabel()}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextMuted,
                )
                uiState.lastResults.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pair.forEach { (tile, value) ->
                            MetricPreviewTile(
                                tile = tile,
                                value = value,
                                unitSystem = unitSystem,
                                defaultTimeFrame = uiState.lastTimeFrame,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Diagnostics for the last Explorer query
        if (uiState.diagnostics.isNotEmpty()) {
            Surface(
                color = AppColors.Surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, AppColors.Border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Endpoint Diagnostics (Redacted)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.TextPrimary,
                    )
                    DiagnosticsList(uiState.diagnostics)
                }
            }
        }
    }
}
