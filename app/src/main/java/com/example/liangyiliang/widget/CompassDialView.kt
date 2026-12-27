package com.example.liangyiliang.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.withRotation
import android.util.AttributeSet
import android.view.View
import com.example.liangyiliang.R
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 罗盘：表盘相对手机反向旋转，使 N 刻度始终指向当前北向基准，顶部固定标记指向手机朝向。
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

    private var target: Float? = null
    private val amber = context.getColor(R.color.amber)

    fun mark(degrees: Float?) {
        if (target == degrees) return
        target = degrees
        invalidate()
    }

    private val directions = arrayOf("N", "30", "60", "E", "120", "150", "S", "210", "240", "W", "300", "330")

    private val toneDivider = context.getColor(R.color.divider)
    private val toneAccent = context.getColor(R.color.accent)
    private val toneDanger = context.getColor(R.color.danger)
    private val toneTextPrimary = context.getColor(R.color.text_primary)
    private val toneTextSecondary = context.getColor(R.color.text_secondary)
    private val toneSurface = context.getColor(R.color.surface)
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val cx = width / 2f
        val cy = height / 2f
        val radius = min(width, height) / 2f - 18f * density
        if (radius <= 0f) return

        val divider = toneDivider
        val accent = toneAccent
        val north = toneDanger
        val textPrimary = toneTextPrimary
        val textSecondary = toneTextSecondary

        ringPaint.color = divider
        ringPaint.strokeWidth = 1.4f * density
        canvas.drawCircle(cx, cy, radius, ringPaint)
        canvas.drawCircle(cx, cy, radius * 0.57f, ringPaint)

        canvas.withRotation(-azimuth, cx, cy) {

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
                tickPaint.color = if (deg == 0) north else if (major) accent else textSecondary
                tickPaint.strokeWidth = (if (major) 1.8f else 1.2f) * density
                canvas.drawLine(
                    cx + (sin(rad) * outer).toFloat(), cy - (cos(rad) * outer).toFloat(),
                    cx + (sin(rad) * inner).toFloat(), cy - (cos(rad) * inner).toFloat(),
                    tickPaint
                )
            }

            // 旋转刻度，反向补偿文字角度。
            directions.forEachIndexed { index, label ->
                val rad = Math.toRadians(index * 30.0)
                val r = radius * .71f
                val x = cx + (sin(rad) * r).toFloat()
                val y = cy - (cos(rad) * r).toFloat()
                val main = index % 3 == 0
                textPaint.textSize = (if (main) 17f else 11f) * density
                textPaint.color = if (index == 0) north else if (main) textPrimary else textSecondary
                withRotation(azimuth, x, y) {
                    drawText(label, x, y + textPaint.textSize * .34f, textPaint)
                }
            }

            // 指针：指向北
            needlePaint.color = north
            path.reset()
            path.moveTo(cx, cy - radius * 0.53f)
            path.lineTo(cx + 9f * density, cy)
            path.lineTo(cx - 9f * density, cy)
            path.close()
            canvas.drawPath(path, needlePaint)

            needlePaint.color = accent
            path.reset()
            path.moveTo(cx, cy + radius * 0.52f)
            path.lineTo(cx + 8f * density, cy)
            path.lineTo(cx - 8f * density, cy)
            path.close()
            canvas.drawPath(path, needlePaint)

        }

        // 顶部固定标记
        needlePaint.color = accent
        path.reset()
        path.moveTo(cx, cy - radius - 2f * density)
        path.lineTo(cx + 7f * density, cy - radius - 15f * density)
        path.lineTo(cx - 7f * density, cy - radius - 15f * density)
        path.close()
        canvas.drawPath(path, needlePaint)

        target?.let { angle ->
            canvas.withRotation(angle - azimuth, cx, cy) {
                needlePaint.color = amber
                drawCircle(cx, cy - radius, 6f * density, needlePaint)
                needlePaint.color = toneSurface
                drawCircle(cx, cy - radius, 2.5f * density, needlePaint)
            }
        }

        // 中心轴
        needlePaint.color = toneSurface
        canvas.drawCircle(cx, cy, 7f * density, needlePaint)
        needlePaint.color = textSecondary
        canvas.drawCircle(cx, cy, 3f * density, needlePaint)
    }
}
