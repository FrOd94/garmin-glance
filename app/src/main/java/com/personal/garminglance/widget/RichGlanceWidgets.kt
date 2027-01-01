package com.personal.garminglance.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.personal.garminglance.MainActivity
import com.personal.garminglance.data.AppStateStore
import com.personal.garminglance.data.MetricFormatter
import com.personal.garminglance.data.MetricType
import com.personal.garminglance.data.PersistedAppState
import com.personal.garminglance.data.ReadinessCalculator
import com.personal.garminglance.data.UnifiedDayMetrics
import com.personal.garminglance.data.UnitSystem
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Metadata catalog powering the in-app Widgets Gallery (All / Home / Lock filters + 1-tap pin).
 */
data class WidgetCatalogEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val isLockScreen: Boolean,
    val sizeBadge: String,
    val receiverClass: Class<out GlanceAppWidgetReceiver>,
    val previewLayoutRes: Int,
)

object WidgetGalleryCatalog {
    val ALL: List<WidgetCatalogEntry> = listOf(
        WidgetCatalogEntry("custom_grid", "Custom Grid Builder", "Pick any of 54 metrics & custom time frames", false, "4×2 • Scrollable", GarminGlanceWidgetReceiver::class.java, com.personal.garminglance.R.layout.widget_preview_wide),
        WidgetCatalogEntry("triple_rings", "Triple Halo Rings", "Sleep, Recovery & Activity rings", false, "4×2", TripleRingsWidgetReceiver::class.java, com.personal.garminglance.R.layout.widget_preview_wide),
        WidgetCatalogEntry("body_battery", "Body Battery & Curve", "Arc gauge, intraday curve, charged/drained", false, "4×2", BodyBatteryWidgetReceiver::class.java, com.personal.garminglance.R.layout.widget_preview_wide),
        WidgetCatalogEntry("sleep_hypno", "Sleep & Stages", "Score, duration & deep/light/REM bar", false, "4×2", SleepHypnogramWidgetReceiver::class.java, com.personal.garminglance.R.layout.widget_preview_wide),
        WidgetCatalogEntry("sleep_debt", "Sleep Clock & Debt", "Last night vs goal & 7-day debt", false, "2×2", SleepDebtWidgetReceiver::class.java, com.personal.garminglance.R.layout.widget_preview_square),
        WidgetCatalogEntry("stress_timeline", "Stress Timeline", "Stress gauge, avg/high/low & curve", false, "4×2", StressTimelineWidgetReceiver::class.java, com.personal.garminglance.R.layout.widget_preview_wide),
        WidgetCatalogEntry("recovery_ready", "Recovery & Readiness", "Computed score, watch recovery hrs & resp", false, "4×2", RecoveryReadinessWidgetReceiver::class.java, com.personal.garminglance.R.layout.widget_preview_wide),
        WidgetCatalogEntry("activity_pulse", "Activity Pulse", "Steps, dist, kcal, floors & last workout", false, "4×2", ActivityPulseWidgetReceiver::class.java, com.personal.garminglance.R.layout.widget_preview_wide),
        WidgetCatalogEntry("watch_battery", "Watch Battery & Move", "Watch battery %, charging & move bar", false, "2×2", WatchBatteryWidgetReceiver::class.java, com.personal.garminglance.R.layout.widget_preview_square),
        WidgetCatalogEntry("morning_brief", "Morning Brief", "Sleep, Recovery, HRV & Steps snapshot", false, "4×2", MorningBriefWidgetReceiver::class.java, com.personal.garminglance.R.layout.widget_preview_wide),
        WidgetCatalogEntry("daily_motion", "Daily Motion", "2×2 steps, distance, kcal & floors", false, "2×2", DailyMotionWidgetReceiver::class.java, com.personal.garminglance.R.layout.widget_preview_square),
        // Lock Screen
        WidgetCatalogEntry("lock_bb", "Lock: Body Battery", "Compact live energy pill", true, "2×1 Lock", LockBodyBatteryWidgetReceiver::class.java, com.personal.garminglance.R.layout.widget_preview_lock),
        WidgetCatalogEntry("lock_steps", "Lock: Steps & Goal", "Compact step progress pill", true, "2×1 Lock", LockStepsWidgetReceiver::class.java, com.personal.garminglance.R.layout.widget_preview_lock),
        WidgetCatalogEntry("lock_recovery", "Lock: Sleep & Recovery", "Compact readiness & sleep score", true, "2×1 Lock", LockRecoveryWidgetReceiver::class.java, com.personal.garminglance.R.layout.widget_preview_lock),
        WidgetCatalogEntry("lock_stress", "Lock: Stress & Watch", "Compact stress & watch battery", true, "2×1 Lock", LockStressWidgetReceiver::class.java, com.personal.garminglance.R.layout.widget_preview_lock),
    )
}

object RichWidgetsUpdater {
    private val allWidgets: List<GlanceAppWidget> = listOf(
        GarminGlanceWidget(),
        TripleRingsWidget(),
        BodyBatteryWidget(),
        SleepHypnogramWidget(),
        SleepDebtWidget(),
        StressTimelineWidget(),
        RecoveryReadinessWidget(),
        ActivityPulseWidget(),
        WatchBatteryWidget(),
        MorningBriefWidget(),
        DailyMotionWidget(),
        LockBodyBatteryWidget(),
        LockStepsWidget(),
        LockRecoveryWidget(),
        LockStressWidget(),
    )

    suspend fun updateAll(context: Context) {
        allWidgets.forEach { widget ->
            runCatching { widget.updateAll(context) }
                .onFailure { err -> android.util.Log.w("RichWidgetsUpdater", "Update failed for ${widget::class.simpleName}: ${err.message}") }
        }
    }
}

private suspend fun loadRichPayload(context: Context): Pair<PersistedAppState, WidgetColorPalette> {
    val state = AppStateStore(context).getState()
    val palette = WidgetPaletteProvider.resolve(context, state.settings.useWallpaperColors)
    return state to palette
}

@Composable
private fun WidgetShell(
    palette: WidgetColorPalette,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(palette.background)
            .cornerRadius(22.dp)
            .clickable(actionStartActivity<MainActivity>())
            .padding(12.dp),
        content = content,
    )
}

@Composable
private fun WidgetTitleRow(title: String, meta: String, palette: WidgetColorPalette) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = TextStyle(color = ColorProvider(palette.textMuted), fontSize = 10.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
        )
        Text(
            text = meta,
            style = TextStyle(color = ColorProvider(palette.textMuted), fontSize = 10.sp),
            maxLines = 1,
        )
    }
}

private fun RichHeaderMeta(state: PersistedAppState): String {
    val badge = state.richHealth.latestSourceBadge()?.let { "$it " } ?: ""
    return "$badge${state.richHealth.formattedUpdated()}"
}

// 1. Triple Halo Rings
class TripleRingsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (state, pal) = loadRichPayload(context)
        val day = state.richHealth.today()
        val sleep = day?.sleepScore ?: 0
        val rec = day?.computedRecoveryScore ?: day?.bodyBatteryLatest ?: 0
        val act = day?.computedActivityScore ?: 0
        val bmp = WidgetChartBitmaps.drawTripleRings(
            sleepPct = sleep / 100f,
            recoveryPct = rec / 100f,
            activityPct = act / 100f,
            sleepColor = pal.sleep,
            recoveryColor = pal.recovery,
            activityColor = pal.activity,
            trackColor = pal.track,
        )
        provideContent {
            WidgetShell(pal) {
                WidgetTitleRow("TRIPLE RINGS", RichHeaderMeta(state), pal)
                Spacer(GlanceModifier.height(6.dp))
                Row(
                    modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        provider = ImageProvider(bmp),
                        contentDescription = "Sleep Recovery Activity rings",
                        modifier = GlanceModifier.size(92.dp),
                    )
                    Spacer(GlanceModifier.width(14.dp))
                    Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                        RingLegendLine("SLEEP", day?.sleepScore?.toString() ?: "--", pal.sleep, pal)
                        Spacer(GlanceModifier.height(6.dp))
                        RingLegendLine("RECOVERY", (day?.computedRecoveryScore ?: day?.bodyBatteryLatest)?.toString() ?: "--", pal.recovery, pal)
                        Spacer(GlanceModifier.height(6.dp))
                        RingLegendLine("ACTIVITY", day?.computedActivityScore?.toString() ?: "--", pal.activity, pal)
                    }
                }
            }
        }
    }
}

@Composable
private fun RingLegendLine(label: String, value: String, color: Color, pal: WidgetColorPalette) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = GlanceModifier.size(8.dp).background(color).cornerRadius(4.dp)) {}
        Spacer(GlanceModifier.width(6.dp))
        Text(label, style = TextStyle(color = ColorProvider(pal.textMuted), fontSize = 10.sp, fontWeight = FontWeight.Medium), modifier = GlanceModifier.defaultWeight())
        Text(value, style = TextStyle(color = ColorProvider(pal.textPrimary), fontSize = 16.sp, fontWeight = FontWeight.Bold))
    }
}

// 2. Body Battery & Charge/Drain
class BodyBatteryWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (state, pal) = loadRichPayload(context)
        val day = state.richHealth.today()
        val bb = day?.bodyBatteryLatest
        val gauge = WidgetChartBitmaps.drawArcGauge((bb ?: 0) / 100f, pal.recovery, pal.track, sizePx = 150)
        val spark = WidgetChartBitmaps.drawSparkline(day?.bodyBatteryHistory.orEmpty(), pal.recovery, pal.track)
        provideContent {
            WidgetShell(pal) {
                WidgetTitleRow("BODY BATTERY", RichHeaderMeta(state), pal)
                Spacer(GlanceModifier.height(6.dp))
                Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.Center, modifier = GlanceModifier.size(76.dp)) {
                        Image(ImageProvider(gauge), contentDescription = "Body Battery gauge", modifier = GlanceModifier.size(76.dp))
                        Text(bb?.toString() ?: "--", style = TextStyle(color = ColorProvider(pal.textPrimary), fontSize = 20.sp, fontWeight = FontWeight.Bold))
                    }
                    Spacer(GlanceModifier.width(10.dp))
                    Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                        Image(ImageProvider(spark), contentDescription = "Body Battery curve", modifier = GlanceModifier.fillMaxWidth().height(42.dp))
                        Spacer(GlanceModifier.height(4.dp))
                        Text(
                            text = "Low ${day?.bodyBatteryMin ?: "--"} • High ${day?.bodyBatteryMax ?: "--"}  +${day?.bodyBatteryCharged ?: "--"} / -${day?.bodyBatteryDrained ?: "--"}",
                            style = TextStyle(color = ColorProvider(pal.textMuted), fontSize = 10.sp),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

// 3. Sleep Overview & Hypnogram
class SleepHypnogramWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (state, pal) = loadRichPayload(context)
        val day = state.richHealth.today()
        val bar = WidgetChartBitmaps.drawSleepStagesBar(
            stages = day?.sleepStages.orEmpty(),
            deepSeconds = day?.sleepDeepSeconds,
            lightSeconds = day?.sleepLightSeconds,
            remSeconds = day?.sleepRemSeconds,
            awakeSeconds = day?.sleepAwakeSeconds,
            trackColor = pal.track,
        )
        val dur = MetricFormatter.format(MetricType.SLEEP_DURATION, day?.sleepDurationSeconds?.toDouble(), null, UnitSystem.METRIC).value
        provideContent {
            WidgetShell(pal) {
                WidgetTitleRow("SLEEP & STAGES", RichHeaderMeta(state), pal)
                Spacer(GlanceModifier.height(6.dp))
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Text(day?.sleepScore?.toString() ?: "--", style = TextStyle(color = ColorProvider(pal.textPrimary), fontSize = 28.sp, fontWeight = FontWeight.Bold))
                    Text("/100", style = TextStyle(color = ColorProvider(pal.sleep), fontSize = 12.sp, fontWeight = FontWeight.Medium), modifier = GlanceModifier.padding(bottom = 4.dp))
                    Spacer(GlanceModifier.width(10.dp))
                    Text(dur, style = TextStyle(color = ColorProvider(pal.textMuted), fontSize = 13.sp), modifier = GlanceModifier.padding(bottom = 3.dp))
                }
                Spacer(GlanceModifier.height(6.dp))
                Image(ImageProvider(bar), contentDescription = "Sleep stages", modifier = GlanceModifier.fillMaxWidth().height(34.dp))
                Spacer(GlanceModifier.height(4.dp))
                val deep = MetricFormatter.format(MetricType.SLEEP_DEEP, day?.sleepDeepSeconds?.toDouble(), null, UnitSystem.METRIC).value
                val rem = MetricFormatter.format(MetricType.SLEEP_REM, day?.sleepRemSeconds?.toDouble(), null, UnitSystem.METRIC).value
                val light = MetricFormatter.format(MetricType.SLEEP_LIGHT, day?.sleepLightSeconds?.toDouble(), null, UnitSystem.METRIC).value
                Text("Deep $deep • Light $light • REM $rem", style = TextStyle(color = ColorProvider(pal.textMuted), fontSize = 10.sp), maxLines = 1)
            }
        }
    }
}

// 4. Sleep Clock & Debt
class SleepDebtWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (state, pal) = loadRichPayload(context)
        val day = state.richHealth.today()
        val goal = state.settings.goals.sleepDurationSecondsGoal
        val debtMin = state.richHealth.sleepDebtMinutes(goal)
        val dur = MetricFormatter.format(MetricType.SLEEP_DURATION, day?.sleepDurationSeconds?.toDouble(), null, UnitSystem.METRIC).value
        val debtText = if (debtMin == null) "--" else "${debtMin / 60}h ${debtMin % 60}m"
        val ring = WidgetChartBitmaps.drawArcGauge(day?.sleepGoalProgress(goal) ?: 0f, pal.sleep, pal.track, sizePx = 120, startAngle = -90f, sweepMax = 360f)
        provideContent {
            WidgetShell(pal) {
                WidgetTitleRow("SLEEP DEBT", "", pal)
                Spacer(GlanceModifier.height(4.dp))
                Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(contentAlignment = Alignment.Center, modifier = GlanceModifier.size(54.dp)) {
                        Image(ImageProvider(ring), contentDescription = "Sleep goal", modifier = GlanceModifier.size(54.dp))
                        Text(dur, style = TextStyle(color = ColorProvider(pal.textPrimary), fontSize = 11.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    }
                    Spacer(GlanceModifier.height(4.dp))
                    Text("Debt $debtText", style = TextStyle(color = ColorProvider(pal.sleep), fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                }
            }
        }
    }
}

// 5. Stress Timeline
class StressTimelineWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (state, pal) = loadRichPayload(context)
        val day = state.richHealth.today()
        val stress = day?.stressAvg
        val gauge = WidgetChartBitmaps.drawArcGauge(((stress ?: 0.0) / 100.0).toFloat(), pal.stress, pal.track, sizePx = 150)
        val spark = WidgetChartBitmaps.drawSparkline(day?.stressHistory.orEmpty(), pal.stress, pal.track)
        provideContent {
            WidgetShell(pal) {
                WidgetTitleRow("STRESS", ReadinessCalculator.stressLabel(stress), pal)
                Spacer(GlanceModifier.height(6.dp))
                Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.Center, modifier = GlanceModifier.size(74.dp)) {
                        Image(ImageProvider(gauge), contentDescription = "Stress gauge", modifier = GlanceModifier.size(74.dp))
                        Text(stress?.roundToInt()?.toString() ?: "--", style = TextStyle(color = ColorProvider(pal.textPrimary), fontSize = 20.sp, fontWeight = FontWeight.Bold))
                    }
                    Spacer(GlanceModifier.width(10.dp))
                    Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                        Image(ImageProvider(spark), contentDescription = "Stress curve", modifier = GlanceModifier.fillMaxWidth().height(42.dp))
                        Spacer(GlanceModifier.height(4.dp))
                        Text("Low ${day?.stressMin?.roundToInt() ?: "--"} • High ${day?.stressMax?.roundToInt() ?: "--"} • Avg ${stress?.roundToInt() ?: "--"}", style = TextStyle(color = ColorProvider(pal.textMuted), fontSize = 10.sp), maxLines = 1)
                    }
                }
            }
        }
    }
}

// 6. Recovery & Readiness
class RecoveryReadinessWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (state, pal) = loadRichPayload(context)
        val day = state.richHealth.today()
        val score = day?.computedRecoveryScore
        val ring = WidgetChartBitmaps.drawArcGauge((score ?: 0) / 100f, pal.recovery, pal.track, sizePx = 150, startAngle = -90f, sweepMax = 360f)
        provideContent {
            WidgetShell(pal) {
                WidgetTitleRow("READINESS (EST.)", ReadinessCalculator.readinessLabel(score), pal)
                Spacer(GlanceModifier.height(6.dp))
                Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.Center, modifier = GlanceModifier.size(74.dp)) {
                        Image(ImageProvider(ring), contentDescription = "Readiness ring", modifier = GlanceModifier.size(74.dp))
                        Text(score?.toString() ?: "--", style = TextStyle(color = ColorProvider(pal.textPrimary), fontSize = 20.sp, fontWeight = FontWeight.Bold))
                    }
                    Spacer(GlanceModifier.width(12.dp))
                    Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Recovery time: ${day?.timeToRecoveryHours?.let { "${it}h" } ?: "--"}", style = TextStyle(color = ColorProvider(pal.textPrimary), fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                        Text("HRV: ${day?.hrvAvg?.roundToInt()?.let { "$it ms" } ?: "--"}", style = TextStyle(color = ColorProvider(pal.textMuted), fontSize = 11.sp), maxLines = 1)
                        Text("Resp: ${day?.respirationRate?.let { String.format(Locale.US, "%.1f br/m", it) } ?: "--"}", style = TextStyle(color = ColorProvider(pal.textMuted), fontSize = 11.sp), maxLines = 1)
                    }
                }
            }
        }
    }
}

// 7. Activity Pulse & Last Workout
class ActivityPulseWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (state, pal) = loadRichPayload(context)
        val day = state.richHealth.today()
        val unit = state.settings.unitSystem
        val lastWorkout = state.richHealth.recentWorkouts.firstOrNull()
        val distFmt = MetricFormatter.format(MetricType.DISTANCE, day?.distanceMeters, null, unit)
        val stepsStr = day?.steps?.let { NumberFormat.getIntegerInstance(Locale.US).format(it) } ?: "--"
        provideContent {
            WidgetShell(pal) {
                WidgetTitleRow("ACTIVITY PULSE", RichHeaderMeta(state), pal)
                Spacer(GlanceModifier.height(6.dp))
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    CompactStat("STEPS", stepsStr, "", pal.activity, pal, GlanceModifier.defaultWeight())
                    Spacer(GlanceModifier.width(6.dp))
                    CompactStat("DIST", distFmt.value, distFmt.unit.trim(), pal.distance, pal, GlanceModifier.defaultWeight())
                    Spacer(GlanceModifier.width(6.dp))
                    CompactStat("KCAL", day?.activeCalories?.roundToInt()?.toString() ?: "--", "", pal.warning, pal, GlanceModifier.defaultWeight())
                }
                Spacer(GlanceModifier.height(8.dp))
                val lwText = if (lastWorkout != null) {
                    val d = MetricFormatter.format(MetricType.ACTIVITY_DISTANCE, lastWorkout.distanceMeters, null, unit)
                    val t = MetricFormatter.format(MetricType.ACTIVITY_DURATION, lastWorkout.durationSeconds, null, unit).value
                    "Last: ${lastWorkout.title} • ${if (d.value != "--") d.value + d.unit else t}"
                } else "No recent workouts"
                Box(modifier = GlanceModifier.fillMaxWidth().background(pal.card).cornerRadius(10.dp).padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(lwText, style = TextStyle(color = ColorProvider(pal.textPrimary), fontSize = 11.sp), maxLines = 1)
                }
            }
        }
    }
}

// 8. Watch Battery & Move Bar
class WatchBatteryWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (state, pal) = loadRichPayload(context)
        val day = state.richHealth.today()
        val batt = day?.watchBatteryPercent
        val moveBmp = WidgetChartBitmaps.drawMoveBar(day?.moveBarLevel, pal.recovery, pal.warning, pal.track)
        provideContent {
            WidgetShell(pal) {
                WidgetTitleRow("WATCH", if (day?.watchCharging == true) "⚡" else "", pal)
                Spacer(GlanceModifier.height(4.dp))
                Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (batt != null) "$batt%" else "--",
                        style = TextStyle(color = ColorProvider(if (batt != null && batt <= 20) pal.error else pal.textPrimary), fontSize = 26.sp, fontWeight = FontWeight.Bold),
                    )
                    Spacer(GlanceModifier.height(6.dp))
                    Image(ImageProvider(moveBmp), contentDescription = "Move bar", modifier = GlanceModifier.fillMaxWidth().height(12.dp))
                    Spacer(GlanceModifier.height(3.dp))
                    val watchHint = when {
                        day?.moveBarLevel != null -> ReadinessCalculator.moveBarLabel(day.moveBarLevel)
                        !state.settings.dataSources.effectiveWatchEnabled() -> "Enable Watch Bridge"
                        else -> "Open Glance Bridge"
                    }
                    Text(watchHint, style = TextStyle(color = ColorProvider(pal.textMuted), fontSize = 10.sp), maxLines = 1)
                }
            }
        }
    }
}

// 9. Morning Brief
class MorningBriefWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (state, pal) = loadRichPayload(context)
        val day = state.richHealth.today()
        provideContent {
            WidgetShell(pal) {
                WidgetTitleRow("MORNING BRIEF", RichHeaderMeta(state), pal)
                Spacer(GlanceModifier.height(8.dp))
                Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                    BriefTile("SLEEP", day?.sleepScore?.toString() ?: "--", pal.sleep, pal, GlanceModifier.defaultWeight().fillMaxHeight())
                    Spacer(GlanceModifier.width(6.dp))
                    BriefTile("READY", (day?.computedRecoveryScore ?: day?.bodyBatteryLatest)?.toString() ?: "--", pal.recovery, pal, GlanceModifier.defaultWeight().fillMaxHeight())
                    Spacer(GlanceModifier.width(6.dp))
                    BriefTile("HRV", day?.hrvAvg?.roundToInt()?.toString() ?: "--", pal.stress, pal, GlanceModifier.defaultWeight().fillMaxHeight())
                    Spacer(GlanceModifier.width(6.dp))
                    BriefTile("RHR", day?.restingHr?.toString() ?: "--", pal.error, pal, GlanceModifier.defaultWeight().fillMaxHeight())
                }
            }
        }
    }
}

// 10. Daily Motion 2×2
class DailyMotionWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (state, pal) = loadRichPayload(context)
        val day = state.richHealth.today()
        val unit = state.settings.unitSystem
        val dist = MetricFormatter.format(MetricType.DISTANCE, day?.distanceMeters, null, unit)
        val stepsStr = day?.steps?.let { NumberFormat.getIntegerInstance(Locale.US).format(it) } ?: "--"
        provideContent {
            WidgetShell(pal) {
                WidgetTitleRow("MOTION", "", pal)
                Spacer(GlanceModifier.height(4.dp))
                Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                    CompactStat("STEPS", stepsStr, "", pal.recovery, pal, GlanceModifier.defaultWeight())
                    Spacer(GlanceModifier.width(6.dp))
                    CompactStat("DIST", dist.value, dist.unit.trim(), pal.distance, pal, GlanceModifier.defaultWeight())
                }
                Spacer(GlanceModifier.height(4.dp))
                Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                    CompactStat("KCAL", day?.activeCalories?.roundToInt()?.toString() ?: "--", "", pal.activity, pal, GlanceModifier.defaultWeight())
                    Spacer(GlanceModifier.width(6.dp))
                    CompactStat("FLOORS", day?.floorsClimbed?.toString() ?: "--", "", pal.sleep, pal, GlanceModifier.defaultWeight())
                }
            }
        }
    }
}

// --- 4 Compact Lock Screen Widgets ---
class LockBodyBatteryWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) = provideLockWidget(context, "BB", { it?.bodyBatteryLatest?.toString() ?: "--" }, "Energy")
}

class LockStepsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) = provideLockWidget(context, "STEPS", { d -> d?.steps?.let { NumberFormat.getIntegerInstance(Locale.US).format(it) } ?: "--" }, "Today")
}

class LockRecoveryWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) = provideLockWidget(context, "READY", { (it?.computedRecoveryScore ?: it?.sleepScore)?.toString() ?: "--" }, "Sleep & Rec")
}

class LockStressWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) = provideLockWidget(context, "STRESS", { it?.stressAvg?.roundToInt()?.toString() ?: "--" }, "Watch")
}

private suspend fun GlanceAppWidget.provideLockWidget(
    context: Context,
    label: String,
    valueFn: (UnifiedDayMetrics?) -> String,
    sub: String,
) {
    val (state, pal) = loadRichPayload(context)
    val day = state.richHealth.today()
    provideContent {
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(pal.background)
                .cornerRadius(16.dp)
                .clickable(actionStartActivity<MainActivity>())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(label, style = TextStyle(color = ColorProvider(pal.textMuted), fontSize = 9.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                Text(valueFn(day), style = TextStyle(color = ColorProvider(pal.textPrimary), fontSize = 18.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
            Text(sub, style = TextStyle(color = ColorProvider(pal.recovery), fontSize = 9.sp), maxLines = 1)
        }
    }
}

@Composable
private fun CompactStat(label: String, value: String, unit: String, accent: Color, pal: WidgetColorPalette, modifier: GlanceModifier) {
    Column(
        modifier = modifier
            .background(pal.card)
            .cornerRadius(10.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = TextStyle(color = ColorProvider(pal.textMuted), fontSize = 8.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = TextStyle(color = ColorProvider(pal.textPrimary), fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            if (unit.isNotEmpty()) {
                Text(" $unit", style = TextStyle(color = ColorProvider(accent), fontSize = 9.sp), maxLines = 1)
            }
        }
    }
}

@Composable
private fun BriefTile(label: String, value: String, accent: Color, pal: WidgetColorPalette, modifier: GlanceModifier) {
    Column(
        modifier = modifier
            .background(pal.card)
            .cornerRadius(12.dp)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = TextStyle(color = ColorProvider(accent), fontSize = 9.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        Spacer(GlanceModifier.height(2.dp))
        Text(value, style = TextStyle(color = ColorProvider(pal.textPrimary), fontSize = 20.sp, fontWeight = FontWeight.Bold), maxLines = 1)
    }
}

// --- Receivers (auto-refresh widgets immediately on placement) ---
abstract class BaseRichWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        com.personal.garminglance.worker.GarminSyncWorker.enqueueImmediate(context)
    }
}

class TripleRingsWidgetReceiver : BaseRichWidgetReceiver() { override val glanceAppWidget = TripleRingsWidget() }
class BodyBatteryWidgetReceiver : BaseRichWidgetReceiver() { override val glanceAppWidget = BodyBatteryWidget() }
class SleepHypnogramWidgetReceiver : BaseRichWidgetReceiver() { override val glanceAppWidget = SleepHypnogramWidget() }
class SleepDebtWidgetReceiver : BaseRichWidgetReceiver() { override val glanceAppWidget = SleepDebtWidget() }
class StressTimelineWidgetReceiver : BaseRichWidgetReceiver() { override val glanceAppWidget = StressTimelineWidget() }
class RecoveryReadinessWidgetReceiver : BaseRichWidgetReceiver() { override val glanceAppWidget = RecoveryReadinessWidget() }
class ActivityPulseWidgetReceiver : BaseRichWidgetReceiver() { override val glanceAppWidget = ActivityPulseWidget() }
class WatchBatteryWidgetReceiver : BaseRichWidgetReceiver() { override val glanceAppWidget = WatchBatteryWidget() }
class MorningBriefWidgetReceiver : BaseRichWidgetReceiver() { override val glanceAppWidget = MorningBriefWidget() }
class DailyMotionWidgetReceiver : BaseRichWidgetReceiver() { override val glanceAppWidget = DailyMotionWidget() }
class LockBodyBatteryWidgetReceiver : BaseRichWidgetReceiver() { override val glanceAppWidget = LockBodyBatteryWidget() }
class LockStepsWidgetReceiver : BaseRichWidgetReceiver() { override val glanceAppWidget = LockStepsWidget() }
class LockRecoveryWidgetReceiver : BaseRichWidgetReceiver() { override val glanceAppWidget = LockRecoveryWidget() }
class LockStressWidgetReceiver : BaseRichWidgetReceiver() { override val glanceAppWidget = LockStressWidget() }
