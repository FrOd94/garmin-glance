package com.personal.garminglance.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.personal.garminglance.worker.GarminSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Refreshes all Glance widgets when the calendar date, system clock, or timezone changes
 * so "Today" and "Mon–Today" widgets never show stale yesterday data past midnight.
 */
class WidgetTimeChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_DATE_CHANGED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED
        ) return

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                RichWidgetsUpdater.updateAll(context)
                GarminSyncWorker.enqueueImmediate(context)
            } finally {
                pending.finish()
            }
        }
    }
}
