package com.example.liangyiliang.ui.records

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import com.example.liangyiliang.R

class TrendView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val dp = resources.displayMetrics.density
    private val mint = context.getColor(R.color.accent)
    private val blue = context.getColor(R.color.secondary)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 2.2f * dp
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }
    private val grid = Paint().apply { color = context.getColor(R.color.divider); strokeWidth = dp }
    private val area = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Path()
    private val shade = Path()
    private var values = emptyList<Double>()
    private var daily = false
    private var straight = false
    private var lastY = 0f
    private val samples = Path()
    private val end get() = width - 7 * dp

    fun bind(summary: Summary) {
        plot(summary.points, summary.metric == null)
    }

    fun plot(points: List<Double>, counts: Boolean = false, linear: Boolean = false) {
        if (values === points && daily == counts && straight == linear) return
        straight = linear
        values = points
        daily = counts
        rebuild()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        line.shader = LinearGradient(0f, 0f, w.toFloat().coerceAtLeast(1f), 0f, mint, blue, Shader.TileMode.CLAMP)
        area.shader = LinearGradient(0f, 0f, 0f, h.toFloat().coerceAtLeast(1f),
            ColorUtils.setAlphaComponent(mint, 78), ColorUtils.setAlphaComponent(blue, 2), Shader.TileMode.CLAMP)
        rebuild()
    }

    private fun rebuild() {
        stroke.rewind()
        shade.rewind()
        samples.rewind()
        if (values.size < 2 || width == 0) return
        val low = if (daily) 0.0 else values.min()
        val high = values.max()
        val step = (end - 4 * dp) / values.lastIndex
        values.forEachIndexed { index, value ->
            val fraction = if (high == low) 0.5 else (value - low) / (high - low)
            val y = height - 8 * dp - fraction.toFloat() * (height - 16 * dp)
            val x = 4 * dp + step * index
            // 水平切线保证相邻读数之间不产生额外峰值。
            if (index == 0) stroke.moveTo(x, y)
            else if (straight) stroke.lineTo(x, y)
            else stroke.cubicTo(x - step / 2, lastY, x - step / 2, y, x, y)
            if (values.size <= 24 && index < values.lastIndex) samples.addCircle(x, y, 2.25f * dp, Path.Direction.CW)
            lastY = y
        }
        shade.set(stroke)
        shade.lineTo(end, height.toFloat())
        shade.lineTo(4 * dp, height.toFloat())
        shade.close()
    }

    override fun onDraw(canvas: Canvas) {
        if (values.size < 2) return
        for (i in 1..3) {
            val y = i * height / 4f
            canvas.drawLine(0f, y, width.toFloat(), y, grid)
        }
        canvas.drawPath(shade, area)
        canvas.drawPath(stroke, line)
        dot.color = mint
        canvas.drawPath(samples, dot)
        dot.color = ColorUtils.setAlphaComponent(blue, 58)
        canvas.drawCircle(end, lastY, 7 * dp, dot)
        dot.color = blue
        canvas.drawCircle(end, lastY, 3.5f * dp, dot)
    }
}
