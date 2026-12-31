package com.personal.garminglance

import android.app.Application
import com.personal.garminglance.worker.GarminSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GarminGlanceApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CoroutineScope(Dispatchers.IO).launch {
            GarminSyncWorker.scheduleFromSettings(this@GarminGlanceApp, forceUpdate = false)
        }
    }
}
