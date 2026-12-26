package com.example.liangyiliang.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.example.liangyiliang.R
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 频谱柱状图：32 个频段，支持线性与对数频率轴，主频用琥珀色标记线标注。
 */
class SpectrumView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var bands = FloatArray(0)
    private var dominantHz = 0f
    var logScale = true
        set(value) {
            field = value
            invalidate()
        }

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
    }
    private val rect = RectF()

    init {
        gridPaint.strokeWidth = 1f * resources.displayMetrics.density
        markerPaint.strokeWidth = 1.4f * resources.displayMetrics.density
        markerPaint.pathEffect = DashPathEffect(floatArrayOf(8f, 7f), 0f)
    }

    fun submit(values: FloatArray, dominant: Float) {
        bands = values
        dominantHz = dominant
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        val padH = 6f * density
        val padTop = 18f * density
        val axisHeight = 16f * density
        val usable = h - padTop - axisHeight
        if (usable <= 0f || bands.isEmpty()) return

        gridPaint.color = ContextCompat.getColor(context, R.color.divider)
        gridPaint.alpha = 90
        for (i in 1..3) {
            val y = padTop + usable * i / 4f
            canvas.drawLine(padH, y, w - padH, y, gridPaint)
        }

        val n = bands.size
        val gap = 3f * density
        val barWidth = ((w - padH * 2 - gap * (n - 1)) / n).coerceAtLeast(1f)
        val accent = ContextCompat.getColor(context, R.color.accent)
        val amber = ContextCompat.getColor(context, R.color.amber)

        for (i in 0 until n) {
            val value = bands[i].coerceIn(0f, 1f)
            val left = padH + i * (barWidth + gap)
            val barHeight = (usable * value).coerceAtLeast(if (value > 0.02f) 3f * density else 0f)
            if (barHeight <= 0f) continue
            rect.set(left, padTop + usable - barHeight, left + barWidth, padTop + usable)
            barPaint.color = if (value > 0.78f) amber else accent
            barPaint.alpha = (110 + 145 * value).toInt().coerceIn(0, 255)
            canvas.drawRoundRect(rect, barWidth / 2f, barWidth / 2f, barPaint)
        }

        // 频率轴
        textPaint.textSize = 9f * density
        textPaint.color = ContextCompat.getColor(context, R.color.text_tertiary)
        val labels = if (logScale) listOf(100f, 1000f, 10000f) else listOf(4000f, 8000f, 12000f)
        labels.forEach { hz ->
            val x = xForHz(hz, w, padH)
            if (x in 0f..w) {
                canvas.drawText(labelOf(hz), x, h - 3f * density, textPaint)
            }
        }

        // 主频标记
        if (dominantHz > 0f) {
            val x = xForHz(dominantHz, w, padH)
            markerPaint.color = amber
            canvas.drawLine(x, padTop - 4f * density, x, padTop + usable, markerPaint)
            textPaint.color = amber
            textPaint.textSize = 10f * density
            val text = "${dominantHz.roundToInt()}Hz"
            val textWidth = textPaint.measureText(text)
            val textX = x.coerceIn(textWidth / 2 + 2f, w - textWidth / 2 - 2f)
            canvas.drawText(text, textX, padTop - 6f * density, textPaint)
        }
    }

    private fun labelOf(hz: Float): String = when {
        hz >= 1000f -> "${(hz / 1000f).roundToInt()}k"
        else -> hz.roundToInt().toString()
    }

    private fun xForHz(hz: Float, w: Float, padH: Float): Float {
        val min = MIN_HZ
        val max = MAX_HZ
        val ratio = if (logScale) {
            (log10(hz.toDouble()) - log10(min.toDouble())) / (log10(max.toDouble()) - log10(min.toDouble()))
        } else {
            ((hz - min) / (max - min)).toDouble()
        }
        return padH + (w - padH * 2) * ratio.toFloat()
    }

    companion object {
        private const val MIN_HZ = 40f
        private const val MAX_HZ = 16000f
    }
}
