package com.personal.garminglance.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.personal.garminglance.data.AppStateStore
import com.personal.garminglance.worker.GarminSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GarminGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GarminGlanceWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                GarminSyncWorker.scheduleFromSettings(context, forceUpdate = false)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AppStateStore(context).deleteWidgets(appWidgetIds)
            } finally {
                pending.finish()
            }
        }
    }
}
