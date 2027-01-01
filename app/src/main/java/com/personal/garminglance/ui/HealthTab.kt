package com.personal.garminglance.ui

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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import java.util.Locale
import kotlin.math.roundToInt

private data class SignalIndexEntry(
    val key: String,
    val title: String,
    val valueText: String,
    val statusText: String,
    val accent: Color,
    val extractor: (UnifiedDayMetrics) -> String,
)

@Composable
fun HealthTab(
    richHealth: RichHealthCache,
    settings: AppSettings,
    onOpenExplorer: () -> Unit,
) {
    val today = richHealth.today() ?: UnifiedDayMetrics(java.time.LocalDate.now().toString())
    val recentDays = remember(richHealth, settings.recentTimelineDays) {
        richHealth.recentDays(settings.recentTimelineDays)
    }
    var selectedSignal by remember { mutableStateOf<SignalIndexEntry?>(null) }

    val signals = remember(today, settings.unitSystem) {
        val unit = settings.unitSystem
        listOf(
            SignalIndexEntry("stress", "Stress", today.stressAvg?.roundToInt()?.toString() ?: "--", ReadinessCalculator.stressLabel(today.stressAvg), Color(0xFF2DD4BF)) { it.stressAvg?.roundToInt()?.toString() ?: "--" },
            SignalIndexEntry("bodyBattery", "Body Battery", today.bodyBatteryLatest?.toString() ?: "--", "0–100 energy", AppColors.Steps) { it.bodyBatteryLatest?.toString() ?: "--" },
            SignalIndexEntry("sleepDuration", "Sleep Duration", MetricFormatter.format(MetricType.SLEEP_DURATION, today.sleepDurationSeconds?.toDouble(), null, unit).value, "Score ${today.sleepScore ?: "--"}", AppColors.Sleep) { MetricFormatter.format(MetricType.SLEEP_DURATION, it.sleepDurationSeconds?.toDouble(), null, unit).value },
            SignalIndexEntry("hrv", "Overnight HRV", today.hrvAvg?.roundToInt()?.let { "$it ms" } ?: "--", today.hrvStatus ?: "Recovery", Color(0xFF2DD4BF)) { it.hrvAvg?.roundToInt()?.let { v -> "$v ms" } ?: "--" },
            SignalIndexEntry("restingHr", "Resting Heart Rate", today.restingHr?.let { "$it bpm" } ?: "--", "Daily low baseline", AppColors.Error) { it.restingHr?.let { v -> "$v bpm" } ?: "--" },
            SignalIndexEntry("spo2", "SpO2", today.spo2Avg?.roundToInt()?.let { "$it%" } ?: "--", "Blood oxygen", AppColors.Distance) { it.spo2Avg?.roundToInt()?.let { v -> "$v%" } ?: "--" },
            SignalIndexEntry("respiration", "Respiration", today.respirationRate?.let { String.format(Locale.US, "%.1f br/m", it) } ?: "--", "Watch bridge", AppColors.Distance) { it.respirationRate?.let { v -> String.format(Locale.US, "%.1f br/m", v) } ?: "--" },
            SignalIndexEntry("vo2Max", "VO2 Max", today.vo2Max?.let { String.format(Locale.US, "%.1f", it) } ?: "--", "Cardio fitness", Color(0xFF60A5FA)) { it.vo2Max?.let { v -> String.format(Locale.US, "%.1f", v) } ?: "--" },
            SignalIndexEntry("recoveryTime", "Recovery Time", today.timeToRecoveryHours?.let { "${it}h" } ?: "--", "Watch estimate", AppColors.Steps) { it.timeToRecoveryHours?.let { v -> "${v}h" } ?: "--" },
            SignalIndexEntry("steps", "Steps", today.steps?.let { NumberFormat.getIntegerInstance(Locale.US).format(it) } ?: "--", "Daily movement", Color(0xFFFB923C)) { it.steps?.let { v -> NumberFormat.getIntegerInstance(Locale.US).format(v) } ?: "--" },
            SignalIndexEntry("floors", "Floors Climbed", today.floorsClimbed?.toString() ?: "--", "Goal ${settings.goals.dailyFloorsGoal}", AppColors.Sleep) { it.floorsClimbed?.toString() ?: "--" },
            SignalIndexEntry("hydration", "Hydration", MetricFormatter.format(MetricType.HYDRATION, today.hydrationMl, null, unit).let { if (it.value == "--") "--" else it.value + it.unit }, "Daily intake", AppColors.Distance) { MetricFormatter.format(MetricType.HYDRATION, it.hydrationMl, null, unit).let { f -> if (f.value == "--") "--" else f.value + f.unit } },
        )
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
            Text("Health", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = AppColors.TextPrimary)
            OutlinedButton(
                onClick = onOpenExplorer,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, AppColors.Distance),
            ) {
                Text("Data Explorer", color = AppColors.Distance, fontSize = 12.sp)
            }
        }

        // Daily Health Note
        Surface(
            color = AppColors.Surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, AppColors.Border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("TODAY'S HEALTH NOTE", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextMuted, letterSpacing = 0.8.sp)
                Text(
                    text = today.computedRecoveryScore?.let { "Recovery is $it%" } ?: "Waiting for today's sync",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary,
                )
                Text(
                    text = "${ReadinessCalculator.readinessLabel(today.computedRecoveryScore)} • ${richHealth.formattedUpdated()}",
                    fontSize = 12.sp,
                    color = AppColors.TextSecondary,
                )
            }
        }

        // Marked Changes row
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MarkedChangeCard("Sleep", today.sleepScore?.toString() ?: "--", AppColors.Sleep, Modifier.weight(1f))
            MarkedChangeCard("Recovery", (today.computedRecoveryScore ?: today.bodyBatteryLatest)?.let { "$it%" } ?: "--", AppColors.Steps, Modifier.weight(1f))
            MarkedChangeCard("Activity", today.computedActivityScore?.toString() ?: "--", Color(0xFFFB923C), Modifier.weight(1f))
        }

        // Signal Index
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("SIGNAL INDEX", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextMuted, letterSpacing = 0.8.sp)
            Text("Tap any line for ${settings.recentTimelineDays}-day history & source", fontSize = 11.sp, color = AppColors.TextMuted)
            Surface(
                color = AppColors.Surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, AppColors.Border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    signals.forEachIndexed { idx, entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedSignal = entry }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(26.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(entry.accent),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextPrimary)
                                Text(entry.statusText, fontSize = 11.sp, color = AppColors.TextMuted)
                            }
                            Text(entry.valueText, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppColors.TextPrimary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("›", color = AppColors.TextMuted, fontSize = 18.sp)
                        }
                        if (idx < signals.lastIndex) {
                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(AppColors.Border.copy(alpha = 0.55f)))
                        }
                    }
                }
            }
        }

        // Workout History Timeline
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("RECENT WORKOUTS", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextMuted, letterSpacing = 0.8.sp)
            if (richHealth.recentWorkouts.isEmpty()) {
                Surface(
                    color = AppColors.Surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, AppColors.Border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("No workouts synced yet.", color = AppColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(14.dp))
                }
            } else {
                richHealth.recentWorkouts.take(8).forEach { w ->
                    val dFmt = MetricFormatter.format(MetricType.ACTIVITY_DISTANCE, w.distanceMeters, null, settings.unitSystem)
                    val tFmt = MetricFormatter.format(MetricType.ACTIVITY_DURATION, w.durationSeconds, null, settings.unitSystem).value
                    Surface(
                        color = AppColors.Surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AppColors.Border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(w.title, color = AppColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text("${w.dateIso} • ${w.source.label}", color = AppColors.TextMuted, fontSize = 11.sp)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(if (dFmt.value != "--") dFmt.value + dFmt.unit else tFmt, color = AppColors.Distance, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                if (dFmt.value != "--") Text(tFmt, color = AppColors.TextMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    selectedSignal?.let { sig ->
        val srcLabel = today.sourceBySignal[sig.key]?.label ?: "No synced source yet"
        AlertDialog(
            onDismissRequest = { selectedSignal = null },
            containerColor = AppColors.Surface,
            title = { Text(sig.title, color = AppColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Source: $srcLabel", color = AppColors.Distance, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    recentDays.forEach { d ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(d.dateIso, color = AppColors.TextSecondary, fontSize = 13.sp)
                            Text(sig.extractor(d), color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedSignal = null }) {
                    Text("Close", color = AppColors.Distance)
                }
            },
        )
    }
}

@Composable
private fun MarkedChangeCard(title: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        color = AppColors.Surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AppColors.Border),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AppColors.TextSecondary)
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = AppColors.TextPrimary)
            Box(modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(color))
        }
    }
}
