package com.personal.garminglance.widget

import com.personal.garminglance.R
import com.personal.garminglance.data.MetricCategory
import com.personal.garminglance.data.MetricType

object MetricIconMapper {
    fun iconFor(metric: MetricType): Int = when (metric) {
        MetricType.STEPS -> R.drawable.ic_steps
        MetricType.DISTANCE -> R.drawable.ic_distance
        MetricType.BODY_BATTERY_LATEST,
        MetricType.BODY_BATTERY_CHARGED,
        MetricType.BODY_BATTERY_DRAINED -> R.drawable.ic_battery
        MetricType.RESTING_HR,
        MetricType.MIN_HR,
        MetricType.MAX_HR,
        MetricType.HRV_AVG,
        MetricType.HRV_STATUS -> R.drawable.ic_heart
        else -> when (metric.category) {
            MetricCategory.SLEEP -> R.drawable.ic_sleep
            MetricCategory.ACTIVITIES -> R.drawable.ic_activity
            MetricCategory.WEIGHT_BODY -> R.drawable.ic_weight
            MetricCategory.NUTRITION -> R.drawable.ic_nutrition
            MetricCategory.WOMENS_HEALTH -> R.drawable.ic_health
            MetricCategory.RECOVERY_FITNESS -> R.drawable.ic_heart
            MetricCategory.DAILY_WELLNESS -> R.drawable.ic_distance
        }
    }
}
