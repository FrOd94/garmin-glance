package com.personal.garminglance.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.garminglance.data.EndpointDiagnostic
import com.personal.garminglance.data.MetricFormatter
import com.personal.garminglance.data.TimeFramePreset
import com.personal.garminglance.data.TimeFrameSpec
import com.personal.garminglance.data.TileValue
import com.personal.garminglance.data.UnitSystem
import com.personal.garminglance.data.WidgetTileConfig
import com.personal.garminglance.widget.MetricIconMapper

@Composable
fun PillChip(
    text: String,
    selected: Boolean,
    accent: Color = AppColors.Distance,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) accent.copy(alpha = 0.2f) else AppColors.SurfaceElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) accent else AppColors.Border,
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) accent else AppColors.TextSecondary,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

@Composable
fun TimeFramePicker(
    spec: TimeFrameSpec,
    presets: List<TimeFramePreset>,
    onChange: (TimeFrameSpec) -> Unit,
    onPickCustomStartDate: (() -> Unit)? = null,
    onPickCustomEndDate: (() -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            presets.forEach { preset ->
                PillChip(
                    text = preset.shortLabel,
                    selected = spec.preset == preset,
                    onClick = { onChange(spec.copy(preset = preset)) },
                )
            }
        }

        if (spec.preset == TimeFramePreset.LAST_N_DAYS) {
            OutlinedTextField(
                value = spec.rollingDays.toString(),
                onValueChange = { raw ->
                    val filtered = raw.filter { it.isDigit() }
                    val n = filtered.toIntOrNull()?.coerceIn(1, 365) ?: 1
                    onChange(spec.copy(rollingDays = n))
                },
                label = { Text("Days (1–365)", fontSize = 12.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = garminTextFieldColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (spec.preset == TimeFramePreset.CUSTOM_RANGE && onPickCustomStartDate != null && onPickCustomEndDate != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = AppColors.SurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, AppColors.Border),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onPickCustomStartDate),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("START", fontSize = 10.sp, color = AppColors.TextMuted)
                        Text(
                            text = spec.customStartDateIso ?: "Pick date",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.TextPrimary,
                        )
                    }
                }
                Surface(
                    color = AppColors.SurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, AppColors.Border),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onPickCustomEndDate),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("END", fontSize = 10.sp, color = AppColors.TextMuted)
                        Text(
                            text = spec.customEndDateIso ?: "Pick date",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.TextPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MetricPreviewTile(
    tile: WidgetTileConfig,
    value: TileValue?,
    unitSystem: UnitSystem,
    defaultTimeFrame: TimeFrameSpec,
    modifier: Modifier = Modifier,
    isStale: Boolean = false,
) {
    val formatted = MetricFormatter.format(
        metric = tile.metric,
        numericValue = value?.numericValue,
        textValue = value?.textValue,
        unitSystem = unitSystem,
    )
    val accent = Color(tile.metric.accentHex)
    val subtitle = value?.subtitle?.takeIf { it.isNotBlank() }
        ?: tile.effectiveTimeFrame(defaultTimeFrame).shortLabel()
    val progress = value?.progress?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)

    Surface(
        color = AppColors.SurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AppColors.Border),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    painter = painterResource(id = MetricIconMapper.iconFor(tile.metric)),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = tile.effectiveLabel(),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = formatted.value,
                    fontSize = when {
                        formatted.value.length >= 9 -> 17.sp
                        formatted.value.length >= 6 -> 20.sp
                        else -> 24.sp
                    },
                    fontWeight = FontWeight.Bold,
                    color = if (isStale) AppColors.TextSecondary else AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (formatted.unit.isNotEmpty()) {
                    Text(
                        text = formatted.unit,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = accent,
                        modifier = Modifier.padding(bottom = 2.dp),
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = AppColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (progress != null) {
                Spacer(modifier = Modifier.height(2.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    color = if (isStale) AppColors.Warning else accent,
                    trackColor = Color(0xFF263042),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp)),
                )
            }
        }
    }
}

@Composable
fun DiagnosticsList(diagnostics: List<EndpointDiagnostic>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (diagnostics.isEmpty()) {
            Text(
                text = "No API calls recorded yet. Test connection or run a fetch in Explorer.",
                fontSize = 12.sp,
                color = AppColors.TextMuted,
            )
        } else {
            diagnostics.forEach { d ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AppColors.SurfaceElevated, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (d.ok) AppColors.Steps else AppColors.Error),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = buildString {
                                append(d.name)
                                if (d.statusCode != null) append("  •  HTTP ${d.statusCode}")
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.TextPrimary,
                        )
                        if (d.detail.isNotBlank()) {
                            Text(
                                text = d.detail,
                                fontSize = 11.sp,
                                color = if (d.ok) AppColors.TextSecondary else AppColors.Error,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun garminTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AppColors.Distance,
    unfocusedBorderColor = AppColors.Border,
    focusedTextColor = AppColors.TextPrimary,
    unfocusedTextColor = AppColors.TextPrimary,
    cursorColor = AppColors.Distance,
    focusedContainerColor = AppColors.SurfaceElevated,
    unfocusedContainerColor = AppColors.SurfaceElevated,
    focusedLabelColor = AppColors.Distance,
    unfocusedLabelColor = AppColors.TextMuted,
)
