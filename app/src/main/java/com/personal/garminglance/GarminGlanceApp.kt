package com.personal.garminglance

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.personal.garminglance.bridge.ConnectIqBridge
import com.personal.garminglance.worker.GarminSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GarminGlanceApp : Application() {

    private var lastUnlockSyncMillis: Long = 0L

    private val userPresentReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_USER_PRESENT) return
            val now = System.currentTimeMillis()
            // Throttle unlock syncs so rapid lock/unlock never hammers Bluetooth or Garmin API.
            if (now - lastUnlockSyncMillis < UNLOCK_THROTTLE_MILLIS) return
            lastUnlockSyncMillis = now
            ConnectIqBridge.requestImmediateWatchSync(context)
            GarminSyncWorker.enqueueImmediate(context)
        }
    }

    override fun onCreate() {
        super.onCreate()
        ConnectIqBridge.start(this)
        runCatching {
            registerReceiver(userPresentReceiver, IntentFilter(Intent.ACTION_USER_PRESENT))
        }
        CoroutineScope(Dispatchers.IO).launch {
            GarminSyncWorker.scheduleFromSettings(this@GarminGlanceApp, forceUpdate = false)
        }
    }

    private companion object {
        const val UNLOCK_THROTTLE_MILLIS = 2L * 60L * 1000L
    }
}
