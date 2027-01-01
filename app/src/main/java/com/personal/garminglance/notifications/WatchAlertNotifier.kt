package com.personal.garminglance.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.personal.garminglance.MainActivity
import com.personal.garminglance.R
import com.personal.garminglance.data.AlertSettings
import com.personal.garminglance.data.AppStateStore
import com.personal.garminglance.data.UnifiedDayMetrics
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Fires deduplicated watch/data alerts enabled in Settings → Watch data alerts:
 * - Low watch battery (< threshold %)
 * - Stale sync reminder (> threshold hours)
 * - Recovery ready / high Body Battery (>= threshold)
 * - Daily morning brief
 */
object WatchAlertNotifier {
    private const val CHANNEL_ID = "garmin_glance_alerts"
    private const val NOTIF_LOW_BATTERY = 1001
    private const val NOTIF_STALE_SYNC = 1002
    private const val NOTIF_RECOVERY_READY = 1003
    private const val NOTIF_MORNING_BRIEF = 1004
    private const val SIX_HOURS_MS = 6L * 3600L * 1000L

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Garmin Glance Alerts",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Watch battery, stale sync, recovery ready, and morning brief alerts."
        }
        manager.createNotificationChannel(channel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
    }

    suspend fun evaluateAndNotify(
        context: Context,
        todayMetrics: UnifiedDayMetrics?,
        lastUpdatedEpochMillis: Long?,
        nowMillis: Long = System.currentTimeMillis(),
        today: LocalDate = LocalDate.now(),
        nowTime: LocalTime = LocalTime.now(),
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)

        val store = AppStateStore(context)
        val alerts = store.getState().settings.alerts
        val todayIso = today.format(DateTimeFormatter.ISO_LOCAL_DATE)
        var updatedAlerts = alerts

        // 1. Low watch battery
        val watchBatt = todayMetrics?.watchBatteryPercent
        if (alerts.lowWatchBatteryEnabled && watchBatt != null &&
            !todayMetrics.watchCharging &&
            watchBatt <= alerts.lowWatchBatteryThreshold &&
            (nowMillis - alerts.lastLowBatteryAlertEpochMillis) > SIX_HOURS_MS
        ) {
            notify(
                context,
                NOTIF_LOW_BATTERY,
                "Watch battery low ($watchBatt%)",
                "Time to charge your Garmin watch soon.",
            )
            updatedAlerts = updatedAlerts.copy(lastLowBatteryAlertEpochMillis = nowMillis)
        }

        // 2. Stale sync reminder
        if (alerts.staleSyncEnabled && lastUpdatedEpochMillis != null) {
            val staleMs = alerts.staleSyncHours.coerceAtLeast(1).toLong() * 3600L * 1000L
            if ((nowMillis - lastUpdatedEpochMillis) >= staleMs &&
                (nowMillis - alerts.lastStaleAlertEpochMillis) > SIX_HOURS_MS
            ) {
                notify(
                    context,
                    NOTIF_STALE_SYNC,
                    "Garmin data hasn't synced recently",
                    "Open Garmin Connect or tap refresh on your widget to update.",
                )
                updatedAlerts = updatedAlerts.copy(lastStaleAlertEpochMillis = nowMillis)
            }
        }

        // 3. Recovery ready / high Body Battery
        val recovery = todayMetrics?.computedRecoveryScore ?: todayMetrics?.bodyBatteryLatest
        if (alerts.recoveryReadyEnabled && recovery != null &&
            recovery >= alerts.recoveryReadyThreshold &&
            alerts.lastRecoveryAlertDateIso != todayIso
        ) {
            notify(
                context,
                NOTIF_RECOVERY_READY,
                "Recovery ready ($recovery/100)",
                "Your energy and recovery look strong today.",
            )
            updatedAlerts = updatedAlerts.copy(lastRecoveryAlertDateIso = todayIso)
        }

        // 4. Daily morning brief
        if (alerts.morningBriefEnabled &&
            todayMetrics != null &&
            nowTime.hour >= alerts.morningBriefHour &&
            alerts.lastMorningBriefDateIso != todayIso &&
            (todayMetrics.sleepScore != null || todayMetrics.bodyBatteryLatest != null)
        ) {
            val parts = buildList {
                todayMetrics.sleepScore?.let { add("Sleep $it") }
                todayMetrics.bodyBatteryLatest?.let { add("BB $it") }
                todayMetrics.hrvAvg?.let { add("HRV ${it.toInt()} ms") }
            }
            if (parts.isNotEmpty()) {
                notify(
                    context,
                    NOTIF_MORNING_BRIEF,
                    "Morning Brief",
                    parts.joinToString(" • "),
                )
                updatedAlerts = updatedAlerts.copy(lastMorningBriefDateIso = todayIso)
            }
        }

        if (updatedAlerts != alerts) {
            store.updateSettings { it.copy(alerts = updatedAlerts) }
        }
    }

    private fun notify(context: Context, id: Int, title: String, text: String) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_battery)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        runCatching { NotificationManagerCompat.from(context).notify(id, notif) }
    }
}
