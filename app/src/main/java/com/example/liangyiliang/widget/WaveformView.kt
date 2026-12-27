package com.example.liangyiliang.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.example.liangyiliang.R

/**
 * 滚动波形：实时显示最近八秒的电平变化，峰值用琥珀色细线标记。
 * 曲线全部由 Canvas 自绘，不引入图表库。
 */
class WaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var history: FloatArray = FloatArray(0)
    private var head = 0
    private var peak = 0f

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * resources.displayMetrics.density
    }
    private val peakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * resources.displayMetrics.density
        pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
    }
    private val path = Path()
    private val fillPath = Path()

    fun submit(history: FloatArray, head: Int, peakValue: Float) {
        this.history = history
        this.head = head
        this.peak = peakValue
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val paddingTop = 10f * resources.displayMetrics.density
        if (h <= paddingTop) return
        val accent = ContextCompat.getColor(context, R.color.accent)
        linePaint.shader = LinearGradient(0f, 0f, w.toFloat(), 0f, accent,
            context.getColor(R.color.secondary), Shader.TileMode.CLAMP)
        fillPaint.shader = LinearGradient(
            0f, paddingTop, 0f, h.toFloat(),
            intArrayOf(
                (accent and 0x00FFFFFF) or 0x66000000,
                (accent and 0x00FFFFFF) or 0x0A000000
            ),
            null,
            Shader.TileMode.CLAMP
        )
    }

    private val toneDivider = context.getColor(R.color.divider)
    private val toneAmber = context.getColor(R.color.amber)
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val paddingTop = 10f * resources.displayMetrics.density
        val paddingBottom = 8f * resources.displayMetrics.density
        val usable = h - paddingTop - paddingBottom
        if (usable <= 0f) return

        gridPaint.color = toneDivider
        gridPaint.alpha = 110
        for (i in 1..3) {
            val y = paddingTop + usable * i / 4f
            canvas.drawLine(0f, y, w, y, gridPaint)
        }

        for (i in 1..7) {
            val x = w * i / 8f
            canvas.drawLine(x, paddingTop, x, h - paddingBottom, gridPaint)
        }
        val n = history.size
        if (n < 2) return

        val step = w / (n - 1).toFloat()
        path.reset()
        fillPath.reset()
        for (i in 0 until n) {
            val index = ((head - n + i) % n + n) % n
            val value = history[index].coerceIn(0f, 1f)
            val x = i * step
            val y = paddingTop + usable * (1f - value)
            if (i == 0) {
                path.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(path, linePaint)

        // 峰值细线：保持三秒后回落
        val peakY = paddingTop + usable * (1f - peak.coerceIn(0f, 1f))
        peakPaint.color = toneAmber
        canvas.drawLine(0f, peakY, w, peakY, peakPaint)
        val density = resources.displayMetrics.density
        canvas.drawCircle(w - 5f * density, peakY, 2.6f * density, peakPaint.apply { style = Paint.Style.FILL })
        peakPaint.style = Paint.Style.STROKE
    }
}
