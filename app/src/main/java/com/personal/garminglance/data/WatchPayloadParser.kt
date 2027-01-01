package com.personal.garminglance.data

/**
 * Parses the compact Dictionary payload transmitted by the GarminGlanceBridge
 * Connect IQ watch app (connect-iq/source/DataCollector.mc) into [WatchLiveSnapshot].
 * Pure Kotlin so it is directly unit-testable without an Android device.
 */
object WatchPayloadParser {

    fun parse(raw: Any?, nowMillis: Long = System.currentTimeMillis()): WatchLiveSnapshot? {
        val map = when (raw) {
            is Map<*, *> -> raw
            is List<*> -> raw.firstOrNull() as? Map<*, *>
            else -> null
        } ?: return null

        val tsSeconds = map["ts"].asLongOrNull()
        val receivedAt = if (tsSeconds != null && tsSeconds > 1_000_000_000L) tsSeconds * 1000L else nowMillis

        return WatchLiveSnapshot(
            watchModel = (map["model"] as? String)?.takeIf { it.isNotBlank() } ?: "fenix847mm",
            batteryPercent = map["batt"].asIntOrNull()?.coerceIn(0, 100),
            isCharging = map["chg"].asBooleanOrFalse(),
            timeToRecoveryHours = map["recHrs"].asIntOrNull()?.takeIf { it >= 0 },
            moveBarLevel = map["move"].asIntOrNull()?.coerceIn(0, 5),
            floorsClimbed = map["floors"].asIntOrNull()?.takeIf { it >= 0 },
            floorsGoal = map["floorsGoal"].asIntOrNull()?.takeIf { it > 0 },
            activeMinutesDay = map["actMin"].asIntOrNull()?.takeIf { it >= 0 },
            activeMinutesWeek = map["actMinWk"].asIntOrNull()?.takeIf { it >= 0 },
            respirationRate = map["resp"].asDoubleOrNull()?.takeIf { it in 4.0..60.0 },
            spo2Percent = map["spo2"].asDoubleOrNull()?.takeIf { it in 50.0..100.0 },
            bodyBatteryCurrent = map["bb"].asIntOrNull()?.takeIf { it in 0..100 },
            bodyBatteryHistory = parseSeries(map["bbHist"]),
            stressCurrent = map["stress"].asIntOrNull()?.takeIf { it in 0..100 },
            stressHistory = parseSeries(map["stressHist"]),
            heartRateCurrent = map["hr"].asIntOrNull()?.takeIf { it in 25..240 },
            heartRateHistory = parseSeries(map["hrHist"]),
            stepsToday = map["steps"].asIntOrNull()?.takeIf { it >= 0 },
            distanceMetersToday = map["distM"].asDoubleOrNull()?.takeIf { it >= 0.0 },
            caloriesToday = map["kcal"].asDoubleOrNull()?.takeIf { it >= 0.0 },
            receivedAtEpochMillis = receivedAt,
        )
    }

    /**
     * Each series entry from Monkey C is a 2-element list: `[epochSeconds, value]`.
     */
    private fun parseSeries(raw: Any?): List<TimeSeriesPoint> {
        val list = raw as? List<*> ?: return emptyList()
        return list.mapNotNull { entry ->
            val pair = entry as? List<*> ?: return@mapNotNull null
            if (pair.size < 2) return@mapNotNull null
            val sec = pair[0].asLongOrNull() ?: return@mapNotNull null
            val v = pair[1].asDoubleOrNull() ?: return@mapNotNull null
            if (!v.isFinite()) return@mapNotNull null
            val millis = if (sec > 1_000_000_000_000L) sec else sec * 1000L
            TimeSeriesPoint(epochMillis = millis, value = v)
        }.sortedBy { it.epochMillis }
    }

    private fun Any?.asIntOrNull(): Int? = when (this) {
        is Int -> this
        is Long -> this.toInt()
        is Double -> this.toInt()
        is Float -> this.toInt()
        is Number -> this.toInt()
        is String -> this.toIntOrNull()
        else -> null
    }

    private fun Any?.asLongOrNull(): Long? = when (this) {
        is Long -> this
        is Int -> this.toLong()
        is Double -> this.toLong()
        is Float -> this.toLong()
        is Number -> this.toLong()
        is String -> this.toLongOrNull()
        else -> null
    }

    private fun Any?.asDoubleOrNull(): Double? = when (this) {
        is Double -> this
        is Float -> this.toDouble()
        is Int -> this.toDouble()
        is Long -> this.toDouble()
        is Number -> this.toDouble()
        is String -> this.toDoubleOrNull()
        else -> null
    }

    private fun Any?.asBooleanOrFalse(): Boolean = when (this) {
        is Boolean -> this
        is Number -> this.toInt() != 0
        is String -> this.equals("true", ignoreCase = true) || this == "1"
        else -> false
    }
}
