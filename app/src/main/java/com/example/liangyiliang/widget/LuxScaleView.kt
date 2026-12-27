package com.example.liangyiliang.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.example.liangyiliang.R
import kotlin.math.log10

/**
 * 照度刻度尺：对数刻度的水平标尺，显示当前读数在 1 至 100000 勒克斯之间的位置。
 */
class LuxScaleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var lux = 0f

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
    }
    private val rect = RectF()

    fun setLux(value: Float) {
        if (lux == value) return
        lux = value
        invalidate()
    }

    private val labels = arrayOf("1", "10", "100", "1k", "10k", "100k")
    private val marks = floatArrayOf(1f, 10f, 100f, 1000f, 10000f, 100000f)
    private val marker = android.graphics.Path()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val padH = 14f * resources.displayMetrics.density
        if (w <= padH * 2) return
        val accent = ContextCompat.getColor(context, R.color.accent)
        val amber = ContextCompat.getColor(context, R.color.amber)
        val danger = ContextCompat.getColor(context, R.color.danger)
        fillPaint.shader = LinearGradient(
            padH, 0f, w.toFloat() - padH, 0f,
            intArrayOf(danger, amber, accent, accent, amber),
            floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f),
            Shader.TileMode.CLAMP
        )
        fillPaint.alpha = 150
    }

    private val toneTrack = context.getColor(R.color.track)
    private val toneAccent = context.getColor(R.color.accent)
    private val toneDivider = context.getColor(R.color.divider)
    private val toneTextTertiary = context.getColor(R.color.text_tertiary)
    private val toneSurface = context.getColor(R.color.surface)
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val padH = 14f * density
        val trackHeight = 10f * density
        val trackTop = height * 0.34f
        val w = width.toFloat()
        if (w <= padH * 2) return

        rect.set(padH, trackTop, w - padH, trackTop + trackHeight)

        trackPaint.color = toneTrack
        canvas.drawRoundRect(rect, trackHeight / 2f, trackHeight / 2f, trackPaint)

        val accent = toneAccent
        canvas.drawRoundRect(rect, trackHeight / 2f, trackHeight / 2f, fillPaint)

        // 刻度
        tickPaint.color = toneDivider
        tickPaint.strokeWidth = 1.2f * density
        textPaint.color = toneTextTertiary
        textPaint.textSize = 11f * density
        marks.forEachIndexed { index, mark ->
            val x = xFor(mark, padH, w - padH)
            canvas.drawLine(x, trackTop + trackHeight + 2f * density, x, trackTop + trackHeight + 7f * density, tickPaint)
            canvas.drawText(labels[index], x, trackTop + trackHeight + 18f * density, textPaint)
        }

        // 当前值
        if (lux > 0f) {
            val x = xFor(lux, padH, w - padH)
            markerPaint.color = accent
            canvas.drawCircle(x, trackTop + trackHeight / 2f, 7f * density, markerPaint)
            markerPaint.color = toneSurface
            canvas.drawCircle(x, trackTop + trackHeight / 2f, 3.4f * density, markerPaint)

            marker.reset()
            markerPaint.color = accent
            marker.moveTo(x, trackTop - 4f * density)
            marker.lineTo(x + 5f * density, trackTop - 12f * density)
            marker.lineTo(x - 5f * density, trackTop - 12f * density)
            marker.close()
            canvas.drawPath(marker, markerPaint)
        }
    }

    private fun xFor(value: Float, left: Float, right: Float): Float {
        val min = log10(1.0)
        val max = log10(100000.0)
        val ratio = ((log10(value.coerceAtLeast(1f).toDouble()) - min) / (max - min)).toFloat().coerceIn(0f, 1f)
        return left + (right - left) * ratio
    }

}
