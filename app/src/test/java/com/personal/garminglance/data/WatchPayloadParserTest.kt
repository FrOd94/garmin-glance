package com.personal.garminglance.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchPayloadParserTest {

    @Test
    fun `parses full Monkey C dictionary payload wrapped in Connect IQ list`() {
        val rawPayload = listOf(
            mapOf(
                "v" to 1,
                "ts" to 1_767_110_400L,
                "model" to "fenix847mm",
                "batt" to 68,
                "chg" to false,
                "recHrs" to 14,
                "move" to 2,
                "floors" to 11,
                "floorsGoal" to 10,
                "actMin" to 42,
                "actMinWk" to 180,
                "resp" to 13.6,
                "spo2" to 97,
                "bb" to 74,
                "bbHist" to listOf(listOf(1_767_100_000L, 80), listOf(1_767_110_000L, 74)),
                "stress" to 29,
                "stressHist" to listOf(listOf(1_767_100_000L, 22), listOf(1_767_110_000L, 29)),
                "hr" to 58,
                "hrHist" to listOf(listOf(1_767_100_000L, 54), listOf(1_767_110_000L, 58)),
                "steps" to 7_240,
                "distM" to 5_810.5,
                "kcal" to 2_120.0,
            )
        )

        val snap = WatchPayloadParser.parse(rawPayload)
        assertNotNull(snap)
        snap!!
        assertEquals("fenix847mm", snap.watchModel)
        assertEquals(68, snap.batteryPercent)
        assertEquals(false, snap.isCharging)
        assertEquals(14, snap.timeToRecoveryHours)
        assertEquals(2, snap.moveBarLevel)
        assertEquals(11, snap.floorsClimbed)
        assertEquals(10, snap.floorsGoal)
        assertEquals(42, snap.activeMinutesDay)
        assertEquals(180, snap.activeMinutesWeek)
        assertEquals(13.6, snap.respirationRate!!, 0.01)
        assertEquals(97.0, snap.spo2Percent!!, 0.01)
        assertEquals(74, snap.bodyBatteryCurrent)
        assertEquals(2, snap.bodyBatteryHistory.size)
        assertEquals(29, snap.stressCurrent)
        assertEquals(2, snap.stressHistory.size)
        assertEquals(58, snap.heartRateCurrent)
        assertEquals(7_240, snap.stepsToday)
        assertEquals(5_810.5, snap.distanceMetersToday!!, 0.01)
        assertEquals(2_120.0, snap.caloriesToday!!, 0.01)
        assertTrue(snap.bodyBatteryHistory.first().epochMillis > 1_000_000_000_000L)
    }

    @Test
    fun `rejects invalid payload and safely clamps out of range numbers`() {
        assertNull(WatchPayloadParser.parse("invalid"))
        assertNull(WatchPayloadParser.parse(emptyList<Any>()))

        val clamped = WatchPayloadParser.parse(
            mapOf("batt" to 150, "bb" to 120, "move" to 9, "hr" to 10, "resp" to 2.0)
        )!!
        assertEquals(100, clamped.batteryPercent)
        assertNull(clamped.bodyBatteryCurrent)
        assertEquals(5, clamped.moveBarLevel)
        assertNull(clamped.heartRateCurrent)
        assertNull(clamped.respirationRate)
    }
}
