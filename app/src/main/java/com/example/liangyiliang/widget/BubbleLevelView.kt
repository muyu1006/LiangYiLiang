package com.example.liangyiliang.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.DashPathEffect
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.example.liangyiliang.R
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 气泡水平仪：双轴倾角线性映射到圆形区域内，归中时气泡与外环转为琥珀色。
 */
class BubbleLevelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var tiltX = 0f
    private var tiltY = 0f
    private var leveled = false

    /** 气泡走到边缘对应的倾角 */
    private val maxTilt = 12f

    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dashed = DashPathEffect(floatArrayOf(6f, 8f), 0f)

    fun setTilt(x: Float, y: Float, isLeveled: Boolean) {
        if (x == tiltX && y == tiltY && leveled == isLeveled) return
        tiltX = x
        tiltY = y
        leveled = isLeveled
        invalidate()
    }

    private val toneSurface = context.getColor(R.color.surface)
    private val toneDivider = context.getColor(R.color.divider)
    private val toneAccent = context.getColor(R.color.accent)
    private val toneAmber = context.getColor(R.color.amber)
    private val toneSurfaceAlt = context.getColor(R.color.surface_alt)
    private val toneTextTertiary = context.getColor(R.color.text_tertiary)
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val cx = width / 2f
        val cy = height / 2f
        val radius = min(width, height) / 2f - 22f * density
        if (radius <= 0f) return

        val surface = toneSurface
        val divider = toneDivider
        val accent = toneAccent
        val amber = toneAmber

        fillPaint.color = toneSurfaceAlt
        canvas.drawCircle(cx, cy, radius, fillPaint)

        circlePaint.color = divider
        circlePaint.strokeWidth = 1.4f * density
        canvas.drawCircle(cx, cy, radius, circlePaint)

        circlePaint.pathEffect = dashed
        circlePaint.strokeWidth = 1f * density
        canvas.drawCircle(cx, cy, radius * 0.66f, circlePaint)
        canvas.drawCircle(cx, cy, radius * 0.33f, circlePaint)
        circlePaint.pathEffect = null

        for (i in 0 until 60) {
            val rad = Math.toRadians(i * 6.0)
            val vx = kotlin.math.cos(rad).toFloat()
            val vy = kotlin.math.sin(rad).toFloat()
            val inset = (if (i % 5 == 0) 10 else 5) * density
            crossPaint.color = if (i % 5 == 0) accent else toneTextTertiary
            crossPaint.strokeWidth = density
            canvas.drawLine(cx + vx * (radius - inset), cy + vy * (radius - inset),
                cx + vx * radius, cy + vy * radius, crossPaint)
        }
        // 四向刻度
        crossPaint.color = divider
        crossPaint.strokeWidth = 1.6f * density
        for (i in 0 until 4) {
            val angle = Math.toRadians(i * 90.0)
            val dx = kotlin.math.cos(angle).toFloat()
            val dy = kotlin.math.sin(angle).toFloat()
            canvas.drawLine(
                cx + dx * (radius - 10f * density), cy + dy * (radius - 10f * density),
                cx + dx * (radius - 2f * density), cy + dy * (radius - 2f * density),
                crossPaint
            )
        }

        // 气泡
        var bx = cx + tiltX / maxTilt * radius * 0.95f
        var by = cy + tiltY / maxTilt * radius * 0.95f
        val dx = bx - cx
        val dy = by - cy
        val distance = sqrt(dx * dx + dy * dy)
        val limit = radius - 20f * density
        if (distance > limit) {
            bx = cx + dx / distance * limit
            by = cy + dy / distance * limit
        }

        val bubbleColor = if (leveled) amber else accent
        fillPaint.color = (bubbleColor and 0x00FFFFFF) or 0x33000000
        canvas.drawCircle(bx, by, 20f * density, fillPaint)
        circlePaint.color = bubbleColor
        circlePaint.strokeWidth = 1.4f * density
        canvas.drawCircle(bx, by, 19f * density, circlePaint)
        bubblePaint.color = bubbleColor
        canvas.drawCircle(bx, by, 13f * density, bubblePaint)
        fillPaint.color = (surface and 0x00FFFFFF) or 0xCC000000.toInt()
        canvas.drawCircle(bx - 4f * density, by - 4f * density, 4f * density, fillPaint)

        // 归中环
        circlePaint.color = if (leveled) amber else accent
        circlePaint.strokeWidth = 2f * density
        canvas.drawCircle(cx, cy, radius * 0.16f, circlePaint)

        // 底部横线基准，方便贴边对齐
        crossPaint.color = (accent and 0x00FFFFFF) or 0x55000000
        crossPaint.strokeWidth = 1.2f * density
        canvas.drawLine(cx - radius * 0.5f, cy, cx + radius * 0.5f, cy, crossPaint)
        canvas.drawLine(cx, cy - radius * 0.5f, cx, cy + radius * 0.5f, crossPaint)
    }
}
