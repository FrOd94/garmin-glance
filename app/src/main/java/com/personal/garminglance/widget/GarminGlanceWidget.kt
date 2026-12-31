package com.personal.garminglance.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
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
import com.personal.garminglance.R
import com.personal.garminglance.data.DashboardSnapshot
import com.personal.garminglance.data.SnapshotStore
import com.personal.garminglance.worker.GarminSyncWorker

class GarminGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, EXPANDED_SIZE),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = SnapshotStore(context).getSnapshot()
        provideContent {
            val size = LocalSize.current
            val isExpanded = size.height >= EXPANDED_SIZE.height
            WidgetRoot(snapshot = snapshot, isExpanded = isExpanded)
        }
    }

    suspend fun updateAllSafe(context: Context) {
        runCatching { updateAll(context) }
    }

    companion object {
        val COMPACT_SIZE = DpSize(250.dp, 110.dp)
        val EXPANDED_SIZE = DpSize(320.dp, 190.dp)
    }
}

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        // Show "Updating…" right away before network work finishes.
        SnapshotStore(context).update { it.copy(isRefreshing = true) }
        GarminGlanceWidget().updateAllSafe(context)
        GarminSyncWorker.enqueueImmediate(context)
    }
}

@Composable
private fun WidgetRoot(
    snapshot: DashboardSnapshot,
    isExpanded: Boolean,
) {
    val outerPad = if (isExpanded) 12.dp else 9.dp
    val gridGap = if (isExpanded) 8.dp else 6.dp

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.widget_bg))
            .cornerRadius(22.dp)
            .clickable(actionStartActivity<MainActivity>())
            .padding(outerPad),
    ) {
        // Header row: status + last updated time on left, refresh button on right
        WidgetHeader(snapshot = snapshot, isExpanded = isExpanded)

        Spacer(modifier = GlanceModifier.height(if (isExpanded) 8.dp else 6.dp))

        // Row 1: Sleep score + hours | Weekly distance (km)
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight(),
        ) {
            MetricTile(
                modifier = GlanceModifier.defaultWeight(),
                iconRes = R.drawable.ic_sleep,
                label = "SLEEP",
                value = snapshot.formattedSleepScore(),
                unit = if (snapshot.sleepScore != null) "/100" else "",
                subtitle = if (snapshot.sleepDurationSeconds != null) {
                    snapshot.formattedSleepDuration()
                } else {
                    "No data"
                },
                accentColor = WidgetColors.Sleep,
                isExpanded = isExpanded,
                isStale = snapshot.isStale,
            )

            Spacer(modifier = GlanceModifier.width(gridGap))

            MetricTile(
                modifier = GlanceModifier.defaultWeight(),
                iconRes = R.drawable.ic_distance,
                label = "WEEK",
                value = snapshot.formattedWeeklyDistanceKm(),
                unit = if (snapshot.weeklyDistanceMeters != null) " km" else "",
                subtitle = "Mon–Today",
                accentColor = WidgetColors.Distance,
                isExpanded = isExpanded,
                isStale = snapshot.isStale,
            )
        }

        Spacer(modifier = GlanceModifier.height(gridGap))

        // Row 2: Steps today + goal progress bar | Body Battery (0-100)
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight(),
        ) {
            StepsTile(
                modifier = GlanceModifier.defaultWeight(),
                snapshot = snapshot,
                isExpanded = isExpanded,
            )

            Spacer(modifier = GlanceModifier.width(gridGap))

            val bbColor = when {
                snapshot.bodyBatteryCurrent == null -> WidgetColors.Muted
                snapshot.bodyBatteryCurrent >= 70 -> WidgetColors.Steps
                snapshot.bodyBatteryCurrent >= 30 -> WidgetColors.BatteryMid
                else -> WidgetColors.Error
            }
            MetricTile(
                modifier = GlanceModifier.defaultWeight(),
                iconRes = R.drawable.ic_battery,
                label = "RECOVERY",
                value = snapshot.formattedBodyBattery(),
                unit = if (snapshot.bodyBatteryCurrent != null) "/100" else "",
                subtitle = if (isExpanded) {
                    snapshot.formattedBodyBatterySubtitle()
                } else {
                    "Body Battery"
                },
                accentColor = bbColor,
                isExpanded = isExpanded,
                isStale = snapshot.isStale,
            )
        }
    }
}

@Composable
private fun WidgetHeader(
    snapshot: DashboardSnapshot,
    isExpanded: Boolean,
) {
    val dotColor = when {
        snapshot.needsNewKey || !snapshot.hasKeyConfigured -> WidgetColors.Error
        snapshot.isRefreshing -> WidgetColors.Distance
        snapshot.isStale -> WidgetColors.Warning
        snapshot.lastUpdatedEpochMillis != null -> WidgetColors.Steps
        else -> WidgetColors.Muted
    }

    val statusText = when {
        snapshot.isRefreshing -> "Updating…"
        !snapshot.hasKeyConfigured -> "Tap to add API key"
        snapshot.needsNewKey -> "Key rejected • tap to fix"
        snapshot.lastUpdatedEpochMillis == null -> "No data yet"
        else -> snapshot.formattedLastUpdated()
    }

    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier
                .size(7.dp)
                .background(dotColor)
                .cornerRadius(4.dp),
        ) {}

        Spacer(modifier = GlanceModifier.width(6.dp))

        Text(
            text = statusText,
            style = TextStyle(
                color = ColorProvider(
                    if (snapshot.needsNewKey) WidgetColors.Error else WidgetColors.MetaText
                ),
                fontSize = if (isExpanded) 12.sp else 11.sp,
                fontWeight = if (snapshot.needsNewKey || snapshot.isStale) FontWeight.Medium else FontWeight.Normal,
            ),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
        )

        Spacer(modifier = GlanceModifier.width(6.dp))

        Box(
            modifier = GlanceModifier
                .size(if (isExpanded) 28.dp else 24.dp)
                .background(ImageProvider(R.drawable.widget_refresh_bg))
                .cornerRadius(14.dp)
                .clickable(actionRunCallback<RefreshWidgetAction>()),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_refresh),
                contentDescription = "Refresh Garmin metrics",
                modifier = GlanceModifier.size(if (isExpanded) 16.dp else 14.dp),
            )
        }
    }
}

@Composable
private fun MetricTile(
    modifier: GlanceModifier,
    iconRes: Int,
    label: String,
    value: String,
    unit: String,
    subtitle: String,
    accentColor: Color,
    isExpanded: Boolean,
    isStale: Boolean,
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(ImageProvider(R.drawable.widget_card_bg))
            .cornerRadius(14.dp)
            .padding(horizontal = if (isExpanded) 12.dp else 9.dp, vertical = if (isExpanded) 10.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                provider = ImageProvider(iconRes),
                contentDescription = label,
                modifier = GlanceModifier.size(if (isExpanded) 14.dp else 12.dp),
            )
            Spacer(modifier = GlanceModifier.width(4.dp))
            Text(
                text = label,
                style = TextStyle(
                    color = ColorProvider(WidgetColors.LabelText),
                    fontSize = if (isExpanded) 11.sp else 9.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }

        Spacer(modifier = GlanceModifier.height(if (isExpanded) 4.dp else 2.dp))

        Row(
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = value,
                style = TextStyle(
                    color = ColorProvider(if (isStale) WidgetColors.StaleValueText else WidgetColors.ValueText),
                    fontSize = if (isExpanded) 28.sp else 21.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            if (unit.isNotEmpty()) {
                Text(
                    text = unit,
                    style = TextStyle(
                        color = ColorProvider(accentColor),
                        fontSize = if (isExpanded) 13.sp else 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.padding(bottom = if (isExpanded) 3.dp else 2.dp),
                )
            }
        }

        Text(
            text = subtitle,
            style = TextStyle(
                color = ColorProvider(WidgetColors.LabelText),
                fontSize = if (isExpanded) 12.sp else 10.sp,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun StepsTile(
    modifier: GlanceModifier,
    snapshot: DashboardSnapshot,
    isExpanded: Boolean,
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(ImageProvider(R.drawable.widget_card_bg))
            .cornerRadius(14.dp)
            .padding(horizontal = if (isExpanded) 12.dp else 9.dp, vertical = if (isExpanded) 10.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_steps),
                contentDescription = "Steps",
                modifier = GlanceModifier.size(if (isExpanded) 14.dp else 12.dp),
            )
            Spacer(modifier = GlanceModifier.width(4.dp))
            Text(
                text = "STEPS",
                style = TextStyle(
                    color = ColorProvider(WidgetColors.LabelText),
                    fontSize = if (isExpanded) 11.sp else 9.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }

        Spacer(modifier = GlanceModifier.height(if (isExpanded) 4.dp else 2.dp))

        Text(
            text = snapshot.formattedSteps(),
            style = TextStyle(
                color = ColorProvider(if (snapshot.isStale) WidgetColors.StaleValueText else WidgetColors.ValueText),
                fontSize = if (isExpanded) 26.sp else 20.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )

        Text(
            text = snapshot.formattedStepGoal(),
            style = TextStyle(
                color = ColorProvider(WidgetColors.LabelText),
                fontSize = if (isExpanded) 11.sp else 9.sp,
            ),
            maxLines = 1,
        )

        Spacer(modifier = GlanceModifier.height(if (isExpanded) 5.dp else 3.dp))

        LinearProgressIndicator(
            progress = snapshot.stepProgress,
            color = ColorProvider(if (snapshot.isStale) WidgetColors.Warning else WidgetColors.Steps),
            backgroundColor = ColorProvider(WidgetColors.ProgressTrack),
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(if (isExpanded) 6.dp else 4.dp)
                .cornerRadius(4.dp),
        )
    }
}

private object WidgetColors {
    val ValueText = Color(0xFFF4F7FB)
    val StaleValueText = Color(0xFFBFC8D6)
    val LabelText = Color(0xFF8B96A8)
    val MetaText = Color(0xFF9BA6B8)
    val Sleep = Color(0xFF8B7CF6)
    val Distance = Color(0xFF38BDF8)
    val Steps = Color(0xFF34D399)
    val BatteryMid = Color(0xFFFBBF24)
    val Warning = Color(0xFFF59E0B)
    val Error = Color(0xFFF87171)
    val Muted = Color(0xFF64748B)
    val ProgressTrack = Color(0xFF263042)
}
