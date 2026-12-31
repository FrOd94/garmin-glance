package com.personal.garminglance.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.personal.garminglance.worker.GarminSyncWorker

class GarminGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GarminGlanceWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        GarminSyncWorker.schedulePeriodic(context)
        GarminSyncWorker.enqueueImmediate(context)
    }
}
