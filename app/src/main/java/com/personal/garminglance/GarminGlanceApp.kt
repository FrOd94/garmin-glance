package com.personal.garminglance

import android.app.Application
import com.personal.garminglance.worker.GarminSyncWorker

class GarminGlanceApp : Application() {
    override fun onCreate() {
        super.onCreate()
        GarminSyncWorker.schedulePeriodic(this)
    }
}
