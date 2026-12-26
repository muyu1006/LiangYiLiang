package com.example.liangyiliang.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.example.liangyiliang.R
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 240 度刻度弧表盘：六个模块共用同一套刻度与配色语义。
 * 只负责画刻度、区间与进度，中央大数值由外部 TextView 叠加，便于做数值动画。
 */
class ArcGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    data class Zone(val from: Float, val to: Float, val color: Int)

    var minValue = 20f
        set(value) {
            field = value
            invalidate()
        }

    var maxValue = 110f
        set(value) {
            field = value
            invalidate()
        }

    private val zoneRect = RectF()
    private var current = 20f
    private var zones: List<Zone> = emptyList()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val zonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rect = RectF()

    init {
        val density = resources.displayMetrics.density
        trackPaint.strokeWidth = 13f * density
        progressPaint.strokeWidth = 13f * density
        tickPaint.strokeWidth = 1.4f * density
        zonePaint.strokeWidth = 3f * density
    }

    fun setValue(value: Float) {
        current = value.coerceIn(minValue, maxValue)
        invalidate()
    }

    fun setZones(list: List<Zone>) {
        zones = list
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val cx = width / 2f
        val cy = height * 0.54f
        val radius = min(width / 2f - 26f * density, height * 0.46f)
        if (radius <= 0f) return

        rect.set(cx - radius, cy - radius, cx + radius, cy + radius)
        trackPaint.color = ContextCompat.getColor(context, R.color.track)
        progressPaint.color = ContextCompat.getColor(context, R.color.accent)
        tickPaint.color = ContextCompat.getColor(context, R.color.text_tertiary)

        canvas.drawArc(rect, START_ANGLE, SWEEP_ANGLE, false, trackPaint)

        // 区间提示：细弧线画在刻度外侧
        zoneRect.set(
            cx - radius - 14f * density, cy - radius - 14f * density,
            cx + radius + 14f * density, cy + radius + 14f * density
        )
        val range = maxValue - minValue
        zones.forEach { zone ->
            val from = ((zone.from - minValue) / range).coerceIn(0f, 1f)
            val to = ((zone.to - minValue) / range).coerceIn(0f, 1f)
            if (to > from) {
                zonePaint.color = zone.color
                canvas.drawArc(
                    zoneRect,
                    START_ANGLE + from * SWEEP_ANGLE,
                    (to - from) * SWEEP_ANGLE - 0.6f,
                    false,
                    zonePaint
                )
            }
        }

        // 刻度：每格五分之一区间，五格一长
        for (i in 0..20) {
            val angle = Math.toRadians((START_ANGLE + SWEEP_ANGLE * i / 20f).toDouble())
            val major = i % 5 == 0
            val inner = radius - 13f * density - if (major) 10f * density else 6f * density
            val outer = radius - 13f * density - 3f * density
            val sx = cx + inner * cos(angle).toFloat()
            val sy = cy + inner * sin(angle).toFloat()
            val ex = cx + outer * cos(angle).toFloat()
            val ey = cy + outer * sin(angle).toFloat()
            tickPaint.alpha = if (major) 190 else 90
            tickPaint.strokeWidth = (if (major) 1.8f else 1.2f) * density
            canvas.drawLine(sx, sy, ex, ey, tickPaint)
        }

        val fraction = ((current - minValue) / range).coerceIn(0f, 1f)
        if (fraction > 0.004f) {
            canvas.drawArc(rect, START_ANGLE, SWEEP_ANGLE * fraction, false, progressPaint)

            val angle = Math.toRadians((START_ANGLE + SWEEP_ANGLE * fraction).toDouble())
            val kx = cx + radius * cos(angle).toFloat()
            val ky = cy + radius * sin(angle).toFloat()
            knobPaint.color = ContextCompat.getColor(context, R.color.surface)
            canvas.drawCircle(kx, ky, 7f * density, knobPaint)
            knobPaint.color = ContextCompat.getColor(context, R.color.accent)
            canvas.drawCircle(kx, ky, 4.2f * density, knobPaint)
        }
    }

    companion object {
        private const val START_ANGLE = 150f
        private const val SWEEP_ANGLE = 240f
    }
}
