package com.example.liangyiliang.ui.lab

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import com.example.liangyiliang.R
import java.util.Locale

internal class LabPlot(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f * dp }
    private val line = Path()
    val colors = intArrayOf(R.color.accent, R.color.orange, R.color.violet)
    var series: LabSeries? = null

    override fun onDraw(canvas: Canvas) {
        val data = series ?: return
        val rows = data.samples
        if (rows.isEmpty()) return
        val start = maxOf(0, rows.size - 240)
        var min = Double.POSITIVE_INFINITY
        var max = Double.NEGATIVE_INFINITY
        for (i in start..rows.lastIndex) {
            for (axis in 0 until data.axes) {
                val v = rows[i].values[axis].toDouble()
                min = minOf(min, v)
                max = maxOf(max, v)
            }
        }
        val margin = maxOf(0.01, (max - min) * 0.08)
        min -= margin
        max += margin
        val left = 52f * dp
        val top = 10f * dp
        val span = height - 2 * top
        val dx = (width - left - 4 * dp) / maxOf(1, rows.lastIndex - start)
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.RIGHT
        paint.strokeWidth = dp
        for (j in 0..4) {
            val y = top + span * j / 4
            paint.color = context.getColor(R.color.divider)
            canvas.drawLine(left, y, width.toFloat(), y, paint)
            if (j % 2 == 0) {
                paint.color = context.getColor(R.color.text_tertiary)
                val label = String.format(Locale.ROOT, "%.2f", max - (max - min) * j / 4)
                canvas.drawText(label, left - 5 * dp, y + 4 * dp, paint)
            }
        }
        for (axis in 0 until data.axes) {
            paint.color = context.getColor(colors[axis])
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.8f * dp
            line.reset()
            for (i in start..rows.lastIndex) {
                val x = left + (i - start) * dx
                val y = top + span * ((max - rows[i].values[axis]) / (max - min)).toFloat()
                if (i == start || rows[i].segment != rows[i - 1].segment) {
                    line.moveTo(x, y)
                    canvas.drawCircle(x, y, 1.7f * dp, paint)
                } else line.lineTo(x, y)
                if (i == rows.lastIndex) canvas.drawCircle(x, y, 2.3f * dp, paint)
            }
            canvas.drawPath(line, paint)
        }
    }
}
