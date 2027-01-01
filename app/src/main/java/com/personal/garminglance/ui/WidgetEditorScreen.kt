package com.personal.garminglance.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.garminglance.data.ActivityTypeOption
import com.personal.garminglance.data.DataSourceSettings
import com.personal.garminglance.data.MetricCategory
import com.personal.garminglance.data.MetricType
import com.personal.garminglance.data.TimeFrameSpec
import com.personal.garminglance.data.UnitSystem
import com.personal.garminglance.data.WidgetConfig
import com.personal.garminglance.data.WidgetRenderState
import com.personal.garminglance.data.WidgetTileConfig
import com.personal.garminglance.widget.MetricIconMapper

@Composable
fun WidgetEditorScreen(
    initialConfig: WidgetConfig,
    existingRenderState: WidgetRenderState?,
    unitSystem: UnitSystem,
    activityTypes: List<ActivityTypeOption>,
    dataSourceSettings: DataSourceSettings = DataSourceSettings(),
    onSave: (WidgetConfig) -> Unit,
    onCancel: () -> Unit,
    saveButtonLabel: String = "Save & Sync Widget",
) {
    var title by remember(initialConfig.appWidgetId) { mutableStateOf(initialConfig.title) }
    var defaultTimeFrame by remember(initialConfig.appWidgetId) { mutableStateOf(initialConfig.defaultTimeFrame) }
    var tiles by remember(initialConfig.appWidgetId) { mutableStateOf(initialConfig.tiles) }

    var showAddMetricDialog by remember { mutableStateOf(false) }
    var editingTile by remember { mutableStateOf<WidgetTileConfig?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background),
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Configure Widget",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary,
                )
                Text(
                    text = "Widget #${initialConfig.appWidgetId} • ${tiles.size}/${WidgetConfig.MAX_TILES} tiles",
                    fontSize = 12.sp,
                    color = AppColors.TextSecondary,
                )
            }
            TextButton(onClick = onCancel) {
                Text("Cancel", color = AppColors.TextSecondary)
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Live Preview
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (tiles.size > 4) "PREVIEW (SCROLLABLE WHEN > 2 ROWS)" else "PREVIEW",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextMuted,
                )
                Surface(
                    color = AppColors.Surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, AppColors.Border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (tiles.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Empty widget",
                                color = AppColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                            )
                            Text(
                                text = "Add metrics below to build your custom grid.",
                                color = AppColors.TextMuted,
                                fontSize = 12.sp,
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            tiles.chunked(2).forEach { rowTiles ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rowTiles.forEach { tile ->
                                        MetricPreviewTile(
                                            tile = tile,
                                            value = existingRenderState?.valuesByTileId?.get(tile.id),
                                            unitSystem = unitSystem,
                                            defaultTimeFrame = defaultTimeFrame,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (rowTiles.size == 1) {
                                        // Matches Glance rendering where odd tile spans cleanly
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Widget Title
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(24) },
                label = { Text("Widget label (optional)", fontSize = 12.sp) },
                placeholder = { Text("e.g. Morning Recovery, Running", color = AppColors.TextMuted) },
                singleLine = true,
                colors = garminTextFieldColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            // Default time frame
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
                        text = "Default Time Frame",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.TextPrimary,
                    )
                    Text(
                        text = "Applied to every tile unless overridden individually.",
                        fontSize = 11.sp,
                        color = AppColors.TextMuted,
                    )
                    TimeFramePicker(
                        spec = defaultTimeFrame,
                        presets = TimeFrameSpec.WIDGET_PRESETS,
                        onChange = { defaultTimeFrame = it },
                    )
                }
            }

            // Tiles section
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Metrics (${tiles.size}/${WidgetConfig.MAX_TILES})",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (tiles.isEmpty()) {
                        TextButton(onClick = { tiles = WidgetConfig.starterTiles() }) {
                            Text("Add 4 starters", color = AppColors.TextSecondary, fontSize = 12.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = { showAddMetricDialog = true },
                        enabled = tiles.size < WidgetConfig.MAX_TILES,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AppColors.Distance),
                    ) {
                        Text("+ Add Metric", color = AppColors.Distance, fontSize = 12.sp)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tiles.forEachIndexed { index, tile ->
                    val tfLabel = tile.timeFrameOverride?.shortLabel() ?: "Default (${defaultTimeFrame.shortLabel()})"
                    val aggLabel = if (tile.metric.allowedAggregations.size > 1) {
                        " • ${tile.effectiveAggregation().shortLabel}"
                    } else ""
                    val actLabel = if (tile.metric.supportsActivityFilter && tile.activityTypeKey != ActivityTypeOption.ALL.key) {
                        " • ${tile.activityTypeKey.replace("_", " ")}"
                    } else ""

                    Surface(
                        color = AppColors.Surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AppColors.Border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { editingTile = tile },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                painter = painterResource(id = MetricIconMapper.iconFor(tile.metric)),
                                contentDescription = null,
                                tint = Color(tile.metric.accentHex),
                                modifier = Modifier.size(18.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${tile.metric.displayName}" +
                                        (tile.customLabel?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.TextPrimary,
                                )
                                Text(
                                    text = "$tfLabel$aggLabel$actLabel",
                                    fontSize = 11.sp,
                                    color = AppColors.TextMuted,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "↑",
                                    color = if (index > 0) AppColors.TextPrimary else AppColors.Border,
                                    fontSize = 15.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = index > 0) {
                                            val mutable = tiles.toMutableList()
                                            val item = mutable.removeAt(index)
                                            mutable.add(index - 1, item)
                                            tiles = mutable
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                                Text(
                                    text = "↓",
                                    color = if (index < tiles.lastIndex) AppColors.TextPrimary else AppColors.Border,
                                    fontSize = 15.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = index < tiles.lastIndex) {
                                            val mutable = tiles.toMutableList()
                                            val item = mutable.removeAt(index)
                                            mutable.add(index + 1, item)
                                            tiles = mutable
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                                Text(
                                    text = "✕",
                                    color = AppColors.Error,
                                    fontSize = 13.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { tiles = tiles.filterNot { it.id == tile.id } }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }

        // Bottom Save button
        Surface(
            color = AppColors.Surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Button(
                onClick = {
                    onSave(
                        initialConfig.copy(
                            title = title.trim(),
                            defaultTimeFrame = defaultTimeFrame,
                            tiles = tiles,
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.Distance,
                    contentColor = Color(0xFF05131E),
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .height(48.dp),
            ) {
                Text(saveButtonLabel, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }

    if (showAddMetricDialog) {
        AddMetricDialog(
            dataSourceSettings = dataSourceSettings,
            onDismiss = { showAddMetricDialog = false },
            onSelectMetric = { metric ->
                if (tiles.size < WidgetConfig.MAX_TILES) {
                    val newTile = WidgetTileConfig(
                        metric = metric,
                        timeFrameOverride = if (metric.defaultTimeFrame != defaultTimeFrame.preset) {
                            TimeFrameSpec(metric.defaultTimeFrame)
                        } else null,
                    )
                    tiles = tiles + newTile
                    showAddMetricDialog = false
                    editingTile = newTile
                }
            },
        )
    }

    editingTile?.let { currentTile ->
        TileOptionsDialog(
            tile = currentTile,
            widgetDefaultTimeFrame = defaultTimeFrame,
            activityTypes = activityTypes,
            onDismiss = { editingTile = null },
            onSave = { updated ->
                tiles = tiles.map { if (it.id == updated.id) updated else it }
                editingTile = null
            },
            onDelete = {
                tiles = tiles.filterNot { it.id == currentTile.id }
                editingTile = null
            },
        )
    }
}

@Composable
private fun AddMetricDialog(
    dataSourceSettings: DataSourceSettings,
    onDismiss: () -> Unit,
    onSelectMetric: (MetricType) -> Unit,
) {
    var selectedCategory by remember { mutableStateOf(MetricCategory.DAILY_WELLNESS) }
    var showUnavailable by remember { mutableStateOf(false) }

    val categoryMetrics = remember(selectedCategory, dataSourceSettings, showUnavailable) {
        MetricType.byCategory(selectedCategory).filter { showUnavailable || it.isAvailableFor(dataSourceSettings) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.Surface,
        title = { Text("Add Garmin Metric", color = AppColors.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Mode: ${dataSourceSettings.mode.label}",
                        fontSize = 11.sp,
                        color = AppColors.Distance,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Show unavailable", fontSize = 11.sp, color = AppColors.TextMuted)
                        Switch(checked = showUnavailable, onCheckedChange = { showUnavailable = it })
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

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (categoryMetrics.isEmpty()) {
                        Text(
                            text = "No metrics available in ${dataSourceSettings.mode.label} mode for this category. Toggle \"Show unavailable\" to view them.",
                            color = AppColors.TextMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(8.dp),
                        )
                    } else {
                        categoryMetrics.forEach { metric ->
                            val available = metric.isAvailableFor(dataSourceSettings)
                            Surface(
                                color = if (available) AppColors.SurfaceElevated else AppColors.SurfaceElevated.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, AppColors.Border),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectMetric(metric) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(id = MetricIconMapper.iconFor(metric)),
                                        contentDescription = null,
                                        tint = Color(metric.accentHex).copy(alpha = if (available) 1f else 0.45f),
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            metric.displayName,
                                            color = if (available) AppColors.TextPrimary else AppColors.TextMuted,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Text(
                                            text = buildString {
                                                append(metric.sourceAvailability.badge)
                                                if (!available) append(" • ${metric.missingRequirementHint()}")
                                                else if (metric.isSingleDayOnly) append(" • today")
                                            },
                                            color = if (available) AppColors.TextMuted else AppColors.Warning,
                                            fontSize = 10.sp,
                                        )
                                    }
                                    Text("+", color = AppColors.Distance, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = AppColors.TextSecondary)
            }
        },
    )
}

@Composable
private fun TileOptionsDialog(
    tile: WidgetTileConfig,
    widgetDefaultTimeFrame: TimeFrameSpec,
    activityTypes: List<ActivityTypeOption>,
    onDismiss: () -> Unit,
    onSave: (WidgetTileConfig) -> Unit,
    onDelete: () -> Unit,
) {
    var customLabel by remember(tile.id) { mutableStateOf(tile.customLabel.orEmpty()) }
    var useCustomTimeFrame by remember(tile.id) { mutableStateOf(tile.timeFrameOverride != null) }
    var timeFrame by remember(tile.id) { mutableStateOf(tile.timeFrameOverride ?: widgetDefaultTimeFrame) }
    var aggregation by remember(tile.id) { mutableStateOf(tile.effectiveAggregation()) }
    var activityKey by remember(tile.id) { mutableStateOf(tile.activityTypeKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.Surface,
        title = {
            Text(tile.metric.displayName, color = AppColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = customLabel,
                    onValueChange = { customLabel = it.take(18) },
                    label = { Text("Custom tile label (optional)", fontSize = 12.sp) },
                    placeholder = { Text(tile.metric.shortLabel, color = AppColors.TextMuted) },
                    singleLine = true,
                    colors = garminTextFieldColors(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                // Time frame override
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Custom time frame", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (useCustomTimeFrame) "Overrides widget default" else "Using default: ${widgetDefaultTimeFrame.shortLabel()}",
                            color = AppColors.TextMuted,
                            fontSize = 11.sp,
                        )
                    }
                    Switch(
                        checked = useCustomTimeFrame,
                        onCheckedChange = { useCustomTimeFrame = it },
                    )
                }

                if (useCustomTimeFrame) {
                    TimeFramePicker(
                        spec = timeFrame,
                        presets = TimeFrameSpec.WIDGET_PRESETS,
                        onChange = { timeFrame = it },
                    )
                    if (tile.metric.isSingleDayOnly) {
                        Text(
                            text = "Note: Garmin provides this metric per single day (uses the end date of the selected range).",
                            color = AppColors.Warning,
                            fontSize = 11.sp,
                        )
                    }
                }

                // Aggregation override
                if (tile.metric.allowedAggregations.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Multi-day aggregation", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            tile.metric.allowedAggregations.forEach { agg ->
                                PillChip(
                                    text = agg.label,
                                    selected = aggregation == agg,
                                    accent = Color(tile.metric.accentHex),
                                    onClick = { aggregation = agg },
                                )
                            }
                        }
                    }
                }

                // Activity filter
                if (tile.metric.supportsActivityFilter) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Activity type filter", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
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
        },
        dismissButton = {
            TextButton(onClick = onDelete) {
                Text("Remove", color = AppColors.Error)
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = AppColors.TextSecondary)
                }
                Button(
                    onClick = {
                        onSave(
                            tile.copy(
                                customLabel = customLabel.trim().takeIf { it.isNotEmpty() },
                                timeFrameOverride = if (useCustomTimeFrame) timeFrame else null,
                                aggregationOverride = aggregation,
                                activityTypeKey = activityKey,
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.Distance, contentColor = Color(0xFF05131E)),
                ) {
                    Text("Apply", fontWeight = FontWeight.Bold)
                }
            }
        },
    )
}
