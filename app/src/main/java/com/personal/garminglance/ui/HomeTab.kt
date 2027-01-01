package com.personal.garminglance.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.garminglance.data.AppSettings
import com.personal.garminglance.data.MetricFormatter
import com.personal.garminglance.data.MetricType
import com.personal.garminglance.data.ReadinessCalculator
import com.personal.garminglance.data.RichHealthCache
import com.personal.garminglance.data.UnifiedDayMetrics
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeTab(
    richHealth: RichHealthCache,
    settings: AppSettings,
    hasApiKey: Boolean,
    isSyncing: Boolean,
    onSyncNow: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHealth: () -> Unit,
) {
    val recentDays = remember(richHealth, settings.recentTimelineDays) {
        richHealth.recentDays(settings.recentTimelineDays)
    }
    var selectedDayIndex by remember { mutableIntStateOf(0) }
    val selectedDay = recentDays.getOrNull(selectedDayIndex) ?: UnifiedDayMetrics(LocalDate.now().toString())
    var mergeRings by remember { mutableStateOf(false) }

    val sleepScore = selectedDay.sleepScore
    val recoveryScore = selectedDay.computedRecoveryScore ?: selectedDay.bodyBatteryLatest
    val activityScore = selectedDay.computedActivityScore

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (selectedDayIndex == 0) "Today" else selectedDay.dateIso,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary,
                )
                val dateLabel = runCatching {
                    LocalDate.parse(selectedDay.dateIso)
                        .format(DateTimeFormatter.ofPattern("EEEE • MMM d", Locale.US))
                        .uppercase(Locale.US)
                }.getOrDefault(selectedDay.dateIso)
                Text(text = dateLabel, fontSize = 11.sp, color = AppColors.TextMuted, letterSpacing = 0.8.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // Watch battery badge
                Surface(
                    color = AppColors.Surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, AppColors.Border),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onOpenSettings),
                ) {
                    Text(
                        text = selectedDay.watchBatteryPercent?.let { "⌚ $it%" } ?: "⌚ --",
                        fontSize = 12.sp,
                        color = if ((selectedDay.watchBatteryPercent ?: 100) <= 20) AppColors.Error else AppColors.Steps,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                TextButton(onClick = onSyncNow, enabled = !isSyncing) {
                    Text(if (isSyncing) "…" else "Sync", color = AppColors.Distance, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Day selector pills
        if (recentDays.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                recentDays.forEachIndexed { idx, day ->
                    val label = when (idx) {
                        0 -> "Today"
                        1 -> "Yesterday"
                        else -> day.dateIso.takeLast(5)
                    }
                    PillChip(
                        text = label,
                        selected = selectedDayIndex == idx,
                        onClick = { selectedDayIndex = idx },
                    )
                }
            }
        }

        val needsSetup = when (settings.dataSources.mode) {
            com.personal.garminglance.data.DataSourceMode.WATCH_ONLY -> richHealth.lastWatchSnapshot == null && !richHealth.healthConnectGranted
            com.personal.garminglance.data.DataSourceMode.API_ONLY -> !hasApiKey
            com.personal.garminglance.data.DataSourceMode.HYBRID -> !hasApiKey && !richHealth.healthConnectGranted && richHealth.lastWatchSnapshot == null
        }
        if (needsSetup) {
            Surface(
                color = AppColors.Warning.copy(alpha = 0.14f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, AppColors.Warning.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenSettings),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Finish setup", color = AppColors.Warning, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        text = if (settings.dataSources.mode == com.personal.garminglance.data.DataSourceMode.WATCH_ONLY) {
                            "Open Glance Bridge on your fenix 8 47mm to send your first live watch packet."
                        } else {
                            "Connect your Garmin Personal API key, Watch Bridge, or Health Connect in Settings."
                        },
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        // 3 Signature Rings (long-press to merge/unmerge!)
        Surface(
            color = AppColors.Surface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, AppColors.Border),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .combinedClickable(
                    onClick = {},
                    onLongClick = { mergeRings = !mergeRings },
                ),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (mergeRings) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        MergedTripleRings(
                            sleepPct = (sleepScore ?: 0) / 100f,
                            recoveryPct = (recoveryScore ?: 0) / 100f,
                            activityPct = (activityScore ?: 0) / 100f,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LegendRow("SLEEP", sleepScore?.toString() ?: "--", AppColors.Sleep)
                            LegendRow("RECOVERY", recoveryScore?.toString() ?: "--", AppColors.Steps)
                            LegendRow("ACTIVITY", activityScore?.toString() ?: "--", Color(0xFFFB923C))
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        SingleRingItem("SLEEP", sleepScore, AppColors.Sleep)
                        SingleRingItem("RECOVERY", recoveryScore, AppColors.Steps)
                        SingleRingItem("ACTIVITY", activityScore, Color(0xFFFB923C))
                    }
                }
                Text(
                    text = if (mergeRings) "Long-press to separate rings" else "Long-press to merge rings",
                    fontSize = 11.sp,
                    color = AppColors.TextMuted,
                )
            }
        }

        // Insight banner
        Surface(
            color = AppColors.Surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, AppColors.Border),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onOpenHealth),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = ReadinessCalculator.readinessLabel(recoveryScore),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.TextPrimary,
                    )
                    Text(
                        text = buildString {
                            append(richHealth.formattedUpdated())
                            selectedDay.timeToRecoveryHours?.let { append(" • ${it}h recovery left") }
                            append(" • computed estimate")
                        },
                        fontSize = 11.sp,
                        color = AppColors.TextMuted,
                    )
                }
                Text("›", color = AppColors.TextMuted, fontSize = 22.sp)
            }
        }

        // Stress & Energy card
        Text("Stress & Energy", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = AppColors.TextPrimary)
        Surface(
            color = AppColors.Surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, AppColors.Border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Today's stress", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AppColors.TextPrimary)
                    Text(richHealth.formattedUpdated(), fontSize = 11.sp, color = AppColors.TextMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        MiniStat("Highest", selectedDay.stressMax?.roundToInt()?.toString() ?: "--", AppColors.Error)
                        MiniStat("Lowest", selectedDay.stressMin?.roundToInt()?.toString() ?: "--", AppColors.Distance)
                        MiniStat("Average", selectedDay.stressAvg?.roundToInt()?.toString() ?: "--", AppColors.Steps)
                    }
                }
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(86.dp)) {
                    val stressVal = selectedDay.stressAvg ?: 0.0
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = 9.dp.toPx()
                        drawArc(
                            color = Color(0xFF243044),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                        if (selectedDay.stressAvg != null) {
                            drawArc(
                                color = Color(0xFF2DD4BF),
                                startAngle = -90f,
                                sweepAngle = (stressVal / 100.0).toFloat().coerceIn(0f, 1f) * 360f,
                                useCenter = false,
                                style = Stroke(width = stroke, cap = StrokeCap.Round),
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(selectedDay.stressAvg?.roundToInt()?.toString() ?: "--", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = AppColors.TextPrimary)
                        Text(ReadinessCalculator.stressLabel(selectedDay.stressAvg), fontSize = 10.sp, color = AppColors.TextMuted)
                    }
                }
            }
        }

        // Quick 2×2 Motion & Recovery row
        val distFmt = MetricFormatter.format(MetricType.DISTANCE, selectedDay.distanceMeters, null, settings.unitSystem)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HomeQuickCard(
                label = "BODY BATTERY",
                value = selectedDay.bodyBatteryLatest?.toString() ?: "--",
                unit = if (selectedDay.bodyBatteryLatest != null) "/100" else "",
                sub = if (selectedDay.bodyBatteryMin != null && selectedDay.bodyBatteryMax != null) {
                    "Low ${selectedDay.bodyBatteryMin} • High ${selectedDay.bodyBatteryMax}"
                } else "Energy",
                accent = AppColors.Steps,
                modifier = Modifier.weight(1f),
            )
            HomeQuickCard(
                label = "STEPS",
                value = selectedDay.steps?.let { NumberFormat.getIntegerInstance(Locale.US).format(it) } ?: "--",
                unit = "",
                sub = "${distFmt.value}${distFmt.unit}",
                accent = AppColors.Distance,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SingleRingItem(label: String, score: Int?, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(86.dp)) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 9.dp.toPx()
                drawArc(
                    color = Color(0xFF243044),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                if (score != null) {
                    drawArc(
                        color = color,
                        startAngle = -90f,
                        sweepAngle = (score / 100f).coerceIn(0f, 1f) * 360f,
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
            }
            Text(
                text = score?.toString() ?: "--",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary,
            )
        }
        Text(text = label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = color, letterSpacing = 0.7.sp)
    }
}

@Composable
private fun MergedTripleRings(sleepPct: Float, recoveryPct: Float, activityPct: Float) {
    Canvas(modifier = Modifier.size(116.dp)) {
        val stroke = 10.dp.toPx()
        val gap = stroke * 1.25f
        val rings = listOf(
            Triple(size.minDimension / 2f - stroke / 2f, sleepPct, Color(0xFF8B7CF6)),
            Triple(size.minDimension / 2f - stroke / 2f - gap, recoveryPct, Color(0xFF34D399)),
            Triple(size.minDimension / 2f - stroke / 2f - gap * 2f, activityPct, Color(0xFFFB923C)),
        )
        rings.forEach { (r, pct, color) ->
            val topLeft = Offset(center.x - r, center.y - r)
            val s = Size(r * 2f, r * 2f)
            drawArc(Color(0xFF243044), 0f, 360f, false, topLeft, s, style = Stroke(stroke, cap = StrokeCap.Round))
            if (pct > 0f) {
                drawArc(color, -90f, pct.coerceIn(0f, 1f) * 360f, false, topLeft, s, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
    }
}

@Composable
private fun LegendRow(label: String, value: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, fontSize = 11.sp, color = AppColors.TextMuted, modifier = Modifier.width(72.dp))
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AppColors.TextPrimary)
    }
}

@Composable
private fun MiniStat(label: String, value: String, color: Color) {
    Column {
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 10.sp, color = AppColors.TextMuted)
    }
}

@Composable
private fun HomeQuickCard(
    label: String,
    value: String,
    unit: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = AppColors.Surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, AppColors.Border),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextMuted)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = AppColors.TextPrimary)
                if (unit.isNotEmpty()) {
                    Text(unit, fontSize = 12.sp, color = accent, modifier = Modifier.padding(bottom = 3.dp))
                }
            }
            Text(sub, fontSize = 11.sp, color = AppColors.TextSecondary)
        }
    }
}
