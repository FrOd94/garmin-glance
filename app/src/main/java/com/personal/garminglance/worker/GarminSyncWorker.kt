package com.personal.garminglance.worker

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.personal.garminglance.bridge.ConnectIqBridge
import com.personal.garminglance.data.AppStateStore
import com.personal.garminglance.data.GarminRepository
import com.personal.garminglance.widget.GarminGlanceWidget
import com.personal.garminglance.widget.GarminGlanceWidgetReceiver
import com.personal.garminglance.widget.RichWidgetsUpdater
import java.util.concurrent.TimeUnit

class GarminSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repository = GarminRepository(applicationContext)
        val singleWidgetId = inputData.getInt(KEY_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val targetIds = if (singleWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            listOf(singleWidgetId)
        } else {
            activeWidgetIds(applicationContext)
        }

        // Ping Watch Bridge (if enabled) so live watch metrics stay fresh even in background!
        val currentState = repository.getState()
        if (currentState.settings.dataSources.effectiveWatchEnabled()) {
            ConnectIqBridge.start(applicationContext)
            ConnectIqBridge.requestImmediateWatchSync(applicationContext)
        }

        // Always refresh the unified multi-source cache powering Home, Health, QS Tile, and 14 visual widgets.
        val timelineDays = currentState.settings.recentTimelineDays
        repository.refreshRichHealth(daysBack = timelineDays.coerceAtLeast(7))

        if (targetIds.isNotEmpty()) {
            val state = repository.refreshWidgets(targetIds, markRefreshing = true)
            RichWidgetsUpdater.updateAll(applicationContext)
            val anyNeedsKey = targetIds.any { state.stateFor(it)?.needsNewKey == true }
            val anyStale = targetIds.any { state.stateFor(it)?.isStale == true }
            return if (anyNeedsKey || !anyStale) Result.success() else Result.retry()
        }

        RichWidgetsUpdater.updateAll(applicationContext)
        return Result.success()
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "garmin_periodic_sync"
        private const val IMMEDIATE_WORK_NAME = "garmin_manual_sync_now"
        private const val KEY_WIDGET_ID = "widget_id"

        fun activeWidgetIds(context: Context): List<Int> {
            val manager = AppWidgetManager.getInstance(context.applicationContext)
            val component = ComponentName(context.applicationContext, GarminGlanceWidgetReceiver::class.java)
            return manager.getAppWidgetIds(component).toList()
        }

        suspend fun scheduleFromSettings(context: Context, forceUpdate: Boolean = false) {
            val settings = AppStateStore(context.applicationContext).getState().settings
            val requireNetwork = settings.dataSources.mode == com.personal.garminglance.data.DataSourceMode.API_ONLY
            schedulePeriodic(
                context = context,
                intervalMinutes = settings.syncIntervalMinutes,
                forceUpdate = forceUpdate,
                requireNetwork = requireNetwork,
            )
        }

        fun schedulePeriodic(
            context: Context,
            intervalMinutes: Int = 30,
            forceUpdate: Boolean = false,
            requireNetwork: Boolean = false,
        ) {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (intervalMinutes <= 0) {
                wm.cancelUniqueWork(PERIODIC_WORK_NAME)
                return
            }

            val safeMinutes = intervalMinutes.coerceAtLeast(15).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (requireNetwork) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED)
                .build()

            val request = PeriodicWorkRequestBuilder<GarminSyncWorker>(safeMinutes, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            wm.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                if (forceUpdate) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun enqueueImmediate(context: Context, appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID) {
            val request = OneTimeWorkRequestBuilder<GarminSyncWorker>()
                .setInputData(workDataOf(KEY_WIDGET_ID to appWidgetId))
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }
}
