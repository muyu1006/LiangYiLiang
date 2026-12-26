package com.example.liangyiliang.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.example.liangyiliang.R
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 罗盘：表盘相对手机反向旋转，使 N 刻度始终指向地理北，顶部固定标记指向手机朝向。
 */
class CompassDialView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var azimuth = 0f

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }
    private val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()

    fun setAzimuth(value: Float) {
        val normalized = ((value % 360f) + 360f) % 360f
        if (kotlin.math.abs(normalized - azimuth) < 0.05f) return
        azimuth = normalized
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val cx = width / 2f
        val cy = height / 2f
        val radius = min(width, height) / 2f - 28f * density
        if (radius <= 0f) return

        val divider = ContextCompat.getColor(context, R.color.divider)
        val accent = ContextCompat.getColor(context, R.color.accent)
        val amber = ContextCompat.getColor(context, R.color.amber)
        val textPrimary = ContextCompat.getColor(context, R.color.text_primary)
        val textSecondary = ContextCompat.getColor(context, R.color.text_secondary)

        ringPaint.color = divider
        ringPaint.strokeWidth = 1.4f * density
        canvas.drawCircle(cx, cy, radius, ringPaint)
        canvas.drawCircle(cx, cy, radius * 0.74f, ringPaint)

        canvas.save()
        canvas.rotate(-azimuth, cx, cy)

        // 刻度
        for (deg in 0 until 360 step 5) {
            val major = deg % 30 == 0
            val cardinal = deg % 90 == 0
            val rad = Math.toRadians(deg.toDouble())
            val outer = radius - 4f * density
            val inner = outer - when {
                cardinal -> 16f * density
                major -> 11f * density
                else -> 6f * density
            }
            tickPaint.color = if (cardinal) accent else divider
            tickPaint.strokeWidth = (if (major) 1.8f else 1.2f) * density
            canvas.drawLine(
                cx + (sin(rad) * outer).toFloat(), cy - (cos(rad) * outer).toFloat(),
                cx + (sin(rad) * inner).toFloat(), cy - (cos(rad) * inner).toFloat(),
                tickPaint
            )
        }

        // 方位文字
        textPaint.textSize = 15f * density
        val labels = listOf(
            Triple(0.0, "N", textPrimary),
            Triple(90.0, "E", textSecondary),
            Triple(180.0, "S", textSecondary),
            Triple(270.0, "W", textSecondary)
        )
        labels.forEach { (deg, label, color) ->
            val rad = Math.toRadians(deg)
            val r = radius - 34f * density
            textPaint.color = color
            canvas.drawText(
                label,
                cx + (sin(rad) * r).toFloat(),
                cy - (cos(rad) * r).toFloat() + 5f * density,
                textPaint
            )
        }

        // 指针：指向北
        needlePaint.color = amber
        path.reset()
        path.moveTo(cx, cy - radius * 0.66f)
        path.lineTo(cx + 9f * density, cy)
        path.lineTo(cx - 9f * density, cy)
        path.close()
        canvas.drawPath(path, needlePaint)

        needlePaint.color = (accent and 0x00FFFFFF) or 0x55000000
        path.reset()
        path.moveTo(cx, cy + radius * 0.52f)
        path.lineTo(cx + 8f * density, cy)
        path.lineTo(cx - 8f * density, cy)
        path.close()
        canvas.drawPath(path, needlePaint)

        canvas.restore()

        // 顶部固定标记
        needlePaint.color = accent
        path.reset()
        path.moveTo(cx, cy - radius - 2f * density)
        path.lineTo(cx + 7f * density, cy - radius - 15f * density)
        path.lineTo(cx - 7f * density, cy - radius - 15f * density)
        path.close()
        canvas.drawPath(path, needlePaint)

        // 中心轴
        needlePaint.color = ContextCompat.getColor(context, R.color.surface)
        canvas.drawCircle(cx, cy, 7f * density, needlePaint)
        needlePaint.color = textSecondary
        canvas.drawCircle(cx, cy, 3f * density, needlePaint)
    }
}
