package com.personal.garminglance.bridge

import android.content.Context
import com.garmin.android.connectiq.ConnectIQ
import com.garmin.android.connectiq.IQApp
import com.garmin.android.connectiq.IQDevice
import com.personal.garminglance.data.AppStateStore
import com.personal.garminglance.data.SourcePriorityMerger
import com.personal.garminglance.data.WatchPayloadParser
import com.personal.garminglance.notifications.WatchAlertNotifier
import com.personal.garminglance.widget.RichWidgetsUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class WatchBridgeStatus(
    val sdkReady: Boolean = false,
    val connectedDeviceName: String? = null,
    val appRegistered: Boolean = false,
    val lastMessage: String? = null,
)

/**
 * Receives real-time health payloads from our companion Connect IQ watch app
 * (`connect-iq/` — GarminGlanceBridge for fenix847mm) over Bluetooth via Garmin Connect Mobile.
 */
object ConnectIqBridge {
    /** Must match `id` in `connect-iq/manifest.xml` (hyphenated). */
    const val WATCH_APP_UUID = "4215151e-46e4-48cd-baca-608d42bf1643"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connectIq: ConnectIQ? = null
    private var activeDevice: IQDevice? = null
    private var watchApp: IQApp = IQApp(WATCH_APP_UUID)
    @Volatile
    private var pendingPingAfterReady: Boolean = false

    private val _status = MutableStateFlow(WatchBridgeStatus())
    val status: StateFlow<WatchBridgeStatus> = _status.asStateFlow()

    fun start(context: Context) {
        val appCtx = context.applicationContext
        if (connectIq != null) {
            refreshDevices(appCtx)
            return
        }

        runCatching {
            val ciq = ConnectIQ.getInstance(appCtx, ConnectIQ.IQConnectType.WIRELESS)
            connectIq = ciq
            ciq.initialize(appCtx, true, object : ConnectIQ.ConnectIQListener {
                override fun onSdkReady() {
                    _status.value = _status.value.copy(sdkReady = true, lastMessage = "Connect IQ SDK ready")
                    refreshDevices(appCtx)
                }

                override fun onInitializeError(status: ConnectIQ.IQSdkErrorStatus?) {
                    _status.value = WatchBridgeStatus(
                        sdkReady = false,
                        lastMessage = "SDK init error: ${status?.name ?: "unknown"}",
                    )
                }

                override fun onSdkShutDown() {
                    _status.value = WatchBridgeStatus(sdkReady = false, lastMessage = "SDK shut down")
                }
            })
        }.onFailure { err ->
            _status.value = WatchBridgeStatus(sdkReady = false, lastMessage = "Connect IQ unavailable: ${err.message}")
        }
    }

    fun refreshDevices(context: Context) {
        val appCtx = context.applicationContext
        val ciq = connectIq ?: run {
            start(appCtx)
            return
        }
        runCatching {
            val devices = ciq.knownDevices.orEmpty()
            if (devices.isEmpty()) {
                _status.value = _status.value.copy(connectedDeviceName = null, appRegistered = false, lastMessage = "No paired Garmin watch found")
                return
            }
            val preferred = devices.firstOrNull { it.friendlyName?.contains("fenix", ignoreCase = true) == true }
                ?: devices.first()
            activeDevice = preferred
            _status.value = _status.value.copy(
                connectedDeviceName = preferred.friendlyName ?: "Garmin Watch",
                lastMessage = "Listening for Glance Bridge…",
            )

            ciq.registerForDeviceEvents(preferred) { dev, status ->
                _status.value = _status.value.copy(
                    connectedDeviceName = dev?.friendlyName ?: _status.value.connectedDeviceName,
                    lastMessage = "Watch: ${status?.name ?: "UNKNOWN"}",
                )
            }

            ciq.registerForAppEvents(preferred, watchApp) { _, _, messageData, status ->
                if (status != ConnectIQ.IQMessageStatus.SUCCESS || messageData.isNullOrEmpty()) return@registerForAppEvents
                val snapshot = WatchPayloadParser.parse(messageData) ?: return@registerForAppEvents
                scope.launch {
                    handleIncomingSnapshot(appCtx, snapshot)
                }
            }

            _status.value = _status.value.copy(appRegistered = true)
            if (pendingPingAfterReady) {
                pendingPingAfterReady = false
                sendSyncPing(ciq, preferred)
            }
        }.onFailure { err ->
            _status.value = _status.value.copy(lastMessage = "Device setup error: ${err.message}")
        }
    }

    fun requestImmediateWatchSync(context: Context) {
        val ciq = connectIq
        val dev = activeDevice
        if (ciq == null || dev == null || !_status.value.appRegistered) {
            pendingPingAfterReady = true
            start(context)
            return
        }
        sendSyncPing(ciq, dev)
    }

    private fun sendSyncPing(ciq: ConnectIQ, dev: IQDevice) {
        runCatching {
            ciq.sendMessage(dev, watchApp, mapOf("cmd" to "sync")) { _, _, status ->
                _status.value = _status.value.copy(lastMessage = "Ping watch: ${status?.name ?: "sent"}")
            }
        }.onFailure { err ->
            android.util.Log.w("ConnectIqBridge", "Failed to ping watch: ${err.message}")
        }
    }

    private suspend fun handleIncomingSnapshot(
        context: Context,
        snapshot: com.personal.garminglance.data.WatchLiveSnapshot,
    ) {
        val store = AppStateStore(context)
        val today = LocalDate.now()
        val todayIso = today.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val updated = store.update { current ->
            val existingDay = current.richHealth.daysByIso[todayIso]
            val merged = SourcePriorityMerger.mergeDays(
                dates = listOf(today),
                apiBundle = null,
                healthConnectDays = emptyMap(),
                watchSnapshot = snapshot,
                goals = current.settings.goals,
                today = today,
                settings = current.settings.dataSources,
                apiUpdatedAtMillis = current.richHealth.lastApiUpdatedEpochMillis,
            )[todayIso]!!

            // Preserve cloud/HC fields already stored today while overwriting live watch fields.
            val combinedDay = if (existingDay != null) {
                existingDay.copy(
                    watchBatteryPercent = merged.watchBatteryPercent ?: existingDay.watchBatteryPercent,
                    watchCharging = merged.watchCharging,
                    timeToRecoveryHours = merged.timeToRecoveryHours ?: existingDay.timeToRecoveryHours,
                    moveBarLevel = merged.moveBarLevel ?: existingDay.moveBarLevel,
                    floorsClimbed = merged.floorsClimbed ?: existingDay.floorsClimbed,
                    activeMinutes = merged.activeMinutes ?: existingDay.activeMinutes,
                    respirationRate = merged.respirationRate ?: existingDay.respirationRate,
                    bodyBatteryLatest = merged.bodyBatteryLatest ?: existingDay.bodyBatteryLatest,
                    bodyBatteryHistory = merged.bodyBatteryHistory.ifEmpty { existingDay.bodyBatteryHistory },
                    stressAvg = merged.stressAvg ?: existingDay.stressAvg,
                    stressHistory = merged.stressHistory.ifEmpty { existingDay.stressHistory },
                    steps = merged.steps ?: existingDay.steps,
                    distanceMeters = merged.distanceMeters ?: existingDay.distanceMeters,
                    totalCalories = merged.totalCalories ?: existingDay.totalCalories,
                    sourceBySignal = existingDay.sourceBySignal + merged.sourceBySignal,
                ).let { d ->
                    d.copy(
                        computedRecoveryScore = com.personal.garminglance.data.ReadinessCalculator.computeRecoveryScore(d),
                        computedActivityScore = com.personal.garminglance.data.ReadinessCalculator.computeActivityScore(d, current.settings.goals),
                    )
                }
            } else merged

            val nextRich = current.richHealth.copy(
                daysByIso = current.richHealth.daysByIso + (todayIso to combinedDay),
                lastWatchSnapshot = snapshot,
                lastUpdatedEpochMillis = snapshot.receivedAtEpochMillis ?: System.currentTimeMillis(),
                isStale = false,
            )

            // Also immediately recompute every placed Custom Grid widget so watch metrics update without opening the app!
            val updatedWidgetStates = current.widgetStates.toMutableMap()
            current.widgetConfigs.values.forEach { cfg ->
                if (cfg.tiles.isNotEmpty()) {
                    val prev = updatedWidgetStates[cfg.appWidgetId.toString()] ?: com.personal.garminglance.data.WidgetRenderState(cfg.appWidgetId)
                    val nextValues = prev.valuesByTileId.toMutableMap()
                    cfg.tiles.forEach { tile ->
                        val computed = com.personal.garminglance.data.MetricAggregator.computeFromRichCache(
                            tile = tile,
                            widgetDefaultTimeFrame = cfg.defaultTimeFrame,
                            richHealth = nextRich,
                            goals = current.settings.goals,
                            dataSources = current.settings.dataSources,
                            today = today,
                        )
                        if (computed.hasValue || !nextValues.containsKey(tile.id)) {
                            nextValues[tile.id] = computed
                        }
                    }
                    updatedWidgetStates[cfg.appWidgetId.toString()] = prev.copy(
                        valuesByTileId = nextValues,
                        lastUpdatedEpochMillis = nextRich.lastUpdatedEpochMillis,
                        isStale = false,
                        isRefreshing = false,
                        lastSourceBadge = "⌚",
                    )
                }
            }

            current.copy(
                richHealth = nextRich,
                widgetStates = updatedWidgetStates,
            )
        }

        _status.value = _status.value.copy(lastMessage = "Synced • Battery ${snapshot.batteryPercent ?: "--"}%")
        runCatching {
            WatchAlertNotifier.evaluateAndNotify(
                context = context,
                todayMetrics = updated.richHealth.today(),
                lastUpdatedEpochMillis = updated.richHealth.lastUpdatedEpochMillis,
            )
        }
        RichWidgetsUpdater.updateAll(context)
    }
}
