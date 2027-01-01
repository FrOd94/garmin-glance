package com.personal.garminglance.data

import kotlin.math.roundToInt

/**
 * Computes transparent, device-side 0–100 Recovery/Readiness and Activity scores
 * from the real Garmin signals available across Watch Bridge, Personal API, and Health Connect.
 *
 * Clearly labeled in UI as a computed estimate (distinct from Garmin's proprietary Training Readiness).
 */
object ReadinessCalculator {

    fun computeRecoveryScore(day: UnifiedDayMetrics): Int? {
        var weightedSum = 0.0
        var totalWeight = 0.0

        // Body Battery (strongest live energy signal)
        day.bodyBatteryLatest?.takeIf { it in 0..100 }?.let { bb ->
            weightedSum += bb * 0.35
            totalWeight += 0.35
        }

        // Sleep score (0–100)
        day.sleepScore?.takeIf { it in 0..100 }?.let { sleep ->
            weightedSum += sleep * 0.30
            totalWeight += 0.30
        }

        // Watch Time to Recovery (0h -> 100, 48h+ -> 0)
        day.timeToRecoveryHours?.takeIf { it >= 0 }?.let { hours ->
            val recScore = (100.0 - (hours.toDouble() / 48.0) * 100.0).coerceIn(0.0, 100.0)
            weightedSum += recScore * 0.20
            totalWeight += 0.20
        }

        // Stress average (inverted: low stress 15 -> high score, high stress 85 -> low score)
        day.stressAvg?.takeIf { it in 0.0..100.0 }?.let { stress ->
            val stressScore = (100.0 - stress).coerceIn(0.0, 100.0)
            weightedSum += stressScore * 0.10
            totalWeight += 0.10
        }

        // HRV status bonus/penalty (neutral = 65)
        day.hrvStatus?.uppercase()?.let { status ->
            val hrvScore = when {
                status.contains("BALANCED") -> 90.0
                status.contains("UNBALANCED") -> 55.0
                status.contains("LOW") -> 35.0
                status.contains("POOR") -> 20.0
                else -> 65.0
            }
            weightedSum += hrvScore * 0.05
            totalWeight += 0.05
        }

        if (totalWeight <= 0.0) return null
        return (weightedSum / totalWeight).roundToInt().coerceIn(0, 100)
    }

    fun readinessLabel(score: Int?): String = when {
        score == null -> "No reading"
        score >= 80 -> "High readiness"
        score >= 60 -> "Moderate readiness"
        score >= 40 -> "Low readiness"
        else -> "Rest advised"
    }

    fun computeActivityScore(day: UnifiedDayMetrics, goals: UserGoals): Int? {
        var weightedSum = 0.0
        var totalWeight = 0.0

        val stepGoal = (day.stepGoal ?: goals.dailyStepsGoal).coerceAtLeast(1)
        day.steps?.takeIf { it >= 0 }?.let { steps ->
            weightedSum += ((steps.toDouble() / stepGoal) * 100.0).coerceIn(0.0, 100.0) * 0.45
            totalWeight += 0.45
        }

        day.distanceMeters?.takeIf { it >= 0.0 }?.let { dist ->
            val goal = goals.dailyDistanceMetersGoal.coerceAtLeast(1.0)
            weightedSum += ((dist / goal) * 100.0).coerceIn(0.0, 100.0) * 0.25
            totalWeight += 0.25
        }

        day.activeCalories?.takeIf { it >= 0.0 }?.let { kcal ->
            val goal = goals.dailyActiveCaloriesGoal.coerceAtLeast(1.0)
            weightedSum += ((kcal / goal) * 100.0).coerceIn(0.0, 100.0) * 0.20
            totalWeight += 0.20
        }

        day.floorsClimbed?.takeIf { it >= 0 }?.let { floors ->
            val goal = goals.dailyFloorsGoal.coerceAtLeast(1)
            weightedSum += ((floors.toDouble() / goal) * 100.0).coerceIn(0.0, 100.0) * 0.10
            totalWeight += 0.10
        }

        if (totalWeight <= 0.0) return null
        return (weightedSum / totalWeight).roundToInt().coerceIn(0, 100)
    }

    fun stressLabel(stress: Double?): String = when {
        stress == null -> "No data"
        stress < 26 -> "Rest"
        stress < 51 -> "Low"
        stress < 76 -> "Medium"
        else -> "High"
    }

    fun moveBarLabel(level: Int?): String = when {
        level == null -> "No watch sync"
        level <= 0 -> "Active"
        level == 1 -> "Move soon"
        else -> "Level $level"
    }
}
