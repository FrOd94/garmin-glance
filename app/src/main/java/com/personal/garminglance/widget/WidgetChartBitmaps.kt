package com.personal.garminglance.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.personal.garminglance.data.SleepStageSegment
import com.personal.garminglance.data.TimeSeriesPoint

/**
 * Renders lightweight, anti-aliased Bitmap charts for Jetpack Glance RemoteViews widgets
 * (Glance has no native Canvas composable).
 */
object WidgetChartBitmaps {

    fun drawTripleRings(
        sleepPct: Float,
        recoveryPct: Float,
        activityPct: Float,
        sleepColor: Color,
        recoveryColor: Color,
        activityColor: Color,
        trackColor: Color,
        sizePx: Int = 220,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val stroke = sizePx * 0.085f
        val gap = stroke * 1.28f

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
            color = trackColor.toArgb()
        }
        val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }

        val rings = listOf(
            Triple(sizePx * 0.43f, sleepPct, sleepColor),
            Triple(sizePx * 0.43f - gap, recoveryPct, recoveryColor),
            Triple(sizePx * 0.43f - gap * 2f, activityPct, activityColor),
        )

        rings.forEach { (radius, pct, color) ->
            val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
            canvas.drawArc(rect, 0f, 360f, false, trackPaint)
            val sweep = pct.coerceIn(0f, 1f) * 360f
            if (sweep > 1f) {
                fgPaint.color = color.toArgb()
                canvas.drawArc(rect, -90f, sweep, false, fgPaint)
            }
        }
        return bmp
    }

    fun drawArcGauge(
        progress: Float,
        fgColor: Color,
        trackColor: Color,
        sizePx: Int = 180,
        startAngle: Float = 135f,
        sweepMax: Float = 270f,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val stroke = sizePx * 0.11f
        val pad = stroke * 0.7f
        val rect = RectF(pad, pad, sizePx - pad, sizePx - pad)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
            color = trackColor.toArgb()
        }
        val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
            color = fgColor.toArgb()
        }
        canvas.drawArc(rect, startAngle, sweepMax, false, trackPaint)
        val sweep = progress.coerceIn(0f, 1f) * sweepMax
        if (sweep > 1f) {
            canvas.drawArc(rect, startAngle, sweep, false, fgPaint)
        }
        return bmp
    }

    fun drawSparkline(
        points: List<TimeSeriesPoint>,
        lineColor: Color,
        trackColor: Color,
        widthPx: Int = 360,
        heightPx: Int = 96,
        minRange: Double = 0.0,
        maxRange: Double = 100.0,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val padX = 8f
        val padY = 10f
        val usableW = widthPx - padX * 2f
        val usableH = heightPx - padY * 2f

        // Subtle baseline
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = trackColor.toArgb()
            strokeWidth = 2f
        }
        canvas.drawLine(padX, heightPx - padY, widthPx - padX, heightPx - padY, basePaint)

        if (points.size < 2) {
            val dashed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = lineColor.copy(alpha = 0.35f).toArgb()
                strokeWidth = 3f
            }
            canvas.drawLine(padX, heightPx / 2f, widthPx - padX, heightPx / 2f, dashed)
            return bmp
        }

        val sorted = points.sortedBy { it.epochMillis }
        val lo = minOf(minRange, sorted.minOf { it.value })
        val hi = maxOf(maxRange, sorted.maxOf { it.value }).coerceAtLeast(lo + 1.0)
        val spanT = (sorted.last().epochMillis - sorted.first().epochMillis).coerceAtLeast(1L).toDouble()

        val linePath = Path()
        val fillPath = Path()
        sorted.forEachIndexed { idx, pt ->
            val x = padX + ((pt.epochMillis - sorted.first().epochMillis) / spanT).toFloat() * usableW
            val normY = ((pt.value - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f)
            val y = heightPx - padY - normY * usableH
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, heightPx - padY)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            if (idx == sorted.lastIndex) {
                fillPath.lineTo(x, heightPx - padY)
                fillPath.close()
            }
        }

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f, 0f, 0f, heightPx.toFloat(),
                lineColor.copy(alpha = 0.38f).toArgb(),
                android.graphics.Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(fillPath, fillPaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4.5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = lineColor.toArgb()
        }
        canvas.drawPath(linePath, strokePaint)
        return bmp
    }

    fun drawSleepStagesBar(
        stages: List<SleepStageSegment>,
        deepSeconds: Long?,
        lightSeconds: Long?,
        remSeconds: Long?,
        awakeSeconds: Long?,
        trackColor: Color,
        widthPx: Int = 380,
        heightPx: Int = 52,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val deepColor = 0xFF4F46E5.toInt()
        val lightColor = 0xFF818CF8.toInt()
        val remColor = 0xFFC084FC.toInt()
        val awakeColor = 0xFFF472B6.toInt()

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val r = 10f

        if (stages.isNotEmpty()) {
            val minT = stages.minOf { it.startEpochMillis }
            val maxT = stages.maxOf { it.endEpochMillis }.coerceAtLeast(minT + 1L)
            val span = (maxT - minT).toFloat()
            stages.forEach { seg ->
                val left = ((seg.startEpochMillis - minT) / span) * widthPx
                val right = (((seg.endEpochMillis - minT) / span) * widthPx).coerceAtLeast(left + 2f)
                val (color, top, bottom) = when (seg.stage) {
                    0 -> Triple(deepColor, heightPx * 0.45f, heightPx.toFloat())
                    1 -> Triple(lightColor, heightPx * 0.25f, heightPx * 0.85f)
                    2 -> Triple(remColor, heightPx * 0.12f, heightPx * 0.65f)
                    else -> Triple(awakeColor, 0f, heightPx * 0.35f)
                }
                paint.color = color
                canvas.drawRoundRect(RectF(left, top, right, bottom), 4f, 4f, paint)
            }
            return bmp
        }

        val d = (deepSeconds ?: 0L).coerceAtLeast(0L)
        val l = (lightSeconds ?: 0L).coerceAtLeast(0L)
        val rem = (remSeconds ?: 0L).coerceAtLeast(0L)
        val a = (awakeSeconds ?: 0L).coerceAtLeast(0L)
        val total = (d + l + rem + a).toFloat()
        if (total <= 0f) {
            paint.color = trackColor.toArgb()
            canvas.drawRoundRect(RectF(0f, heightPx * 0.2f, widthPx.toFloat(), heightPx * 0.8f), r, r, paint)
            return bmp
        }

        val parts = listOf(d to deepColor, l to lightColor, rem to remColor, a to awakeColor)
        var x = 0f
        parts.forEach { (sec, color) ->
            if (sec > 0L) {
                val w = (sec / total) * widthPx
                paint.color = color
                canvas.drawRoundRect(RectF(x, heightPx * 0.15f, (x + w - 2f).coerceAtLeast(x + 2f), heightPx * 0.85f), 6f, 6f, paint)
                x += w
            }
        }
        return bmp
    }

    fun drawMoveBar(
        level: Int?,
        activeColor: Color,
        alertColor: Color,
        trackColor: Color,
        widthPx: Int = 220,
        heightPx: Int = 24,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val gap = 6f
        val segCount = 5
        val segW = (widthPx - gap * (segCount - 1)) / segCount
        val lv = (level ?: 0).coerceIn(0, 5)

        for (i in 0 until segCount) {
            val left = i * (segW + gap)
            paint.color = when {
                level == null -> trackColor.toArgb()
                lv == 0 -> activeColor.toArgb()
                i < lv -> alertColor.toArgb()
                else -> trackColor.toArgb()
            }
            canvas.drawRoundRect(RectF(left, 2f, left + segW, heightPx - 2f), 6f, 6f, paint)
        }
        return bmp
    }
}
