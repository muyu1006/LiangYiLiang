package com.example.liangyiliang.ui.home

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.example.liangyiliang.R

/**
 * 首页模块图标：各模块各用一套手绘线稿表现，保持统一的笔画粗细与配色。
 */
class ModuleIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var type: ModuleType = ModuleType.DECIBEL
        set(value) {
            field = value
            invalidate()
        }

    var active: Boolean = true
        set(value) {
            field = value
            alpha = if (value) 1f else 0.4f
            invalidate()
        }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val s = minOf(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        val unit = s / 48f

        val accent = color(R.color.accent)
        val amber = color(R.color.amber)

        when (type) {
            ModuleType.DECIBEL -> drawDecibel(canvas, cx, cy, unit, accent, amber)
            ModuleType.LEVEL -> drawLevel(canvas, cx, cy, unit, accent, amber)
            ModuleType.COMPASS -> drawCompass(canvas, cx, cy, unit, accent, amber)
            ModuleType.SPECTRUM -> drawSpectrum(canvas, cx, cy, unit, accent, amber)
            ModuleType.LIGHT -> drawLight(canvas, cx, cy, unit, accent, amber)
            ModuleType.ALTITUDE -> drawAltitude(canvas, cx, cy, unit, accent, amber)
            ModuleType.TORCH -> drawTorch(canvas, cx, cy, unit, accent, amber)
            ModuleType.ENV_CHECK -> drawEnv(canvas, cx, cy, unit, accent, amber)
            ModuleType.SENSOR_LAB -> drawLab(canvas, cx, cy, unit, accent, amber)
        }
    }

    private fun drawEnv(canvas: android.graphics.Canvas, cx: Float, cy: Float, u: Float, accent: Int, amber: Int) {
        // 房屋轮廓代表“室内环境”，内部声波柱代表噪声与照度采集
        val roof = android.graphics.Path().apply {
            moveTo(cx - 17 * u, cy - 2 * u)
            lineTo(cx, cy - 16 * u)
            lineTo(cx + 17 * u, cy - 2 * u)
        }
        canvas.drawPath(roof, strokePaint(accent, 2.4f * u))
        val body = android.graphics.RectF(cx - 13 * u, cy - 2 * u, cx + 13 * u, cy + 15 * u)
        canvas.drawRoundRect(body, 3 * u, 3 * u, strokePaint(accent, 2.4f * u))
        val heights = floatArrayOf(6f, 11f, 7f)
        val gap = 6f * u
        val startX = cx - gap
        heights.forEachIndexed { i, h ->
            val x = startX + i * gap
            val paint = if (i == 1) fillPaint(amber) else strokePaint(accent, 2f * u)
            if (i == 1) canvas.drawRoundRect(
                android.graphics.RectF(x - 2.4f * u, cy + 12 * u - h * u, x + 2.4f * u, cy + 12 * u),
                2f * u, 2f * u, paint
            ) else canvas.drawLine(x, cy + 12 * u, x, cy + 12 * u - h * u, paint)
        }
    }

    private fun drawLab(canvas: android.graphics.Canvas, cx: Float, cy: Float, u: Float, accent: Int, amber: Int) {
        val chip = android.graphics.RectF(cx - 12 * u, cy - 12 * u, cx + 12 * u, cy + 12 * u)
        canvas.drawRoundRect(chip, 3.5f * u, 3.5f * u, strokePaint(accent, 2.4f * u))
        for (i in -1..1) {
            val off = i * 7 * u
            canvas.drawLine(cx + off, cy - 12 * u, cx + off, cy - 16 * u, strokePaint(accent, 2f * u))
            canvas.drawLine(cx + off, cy + 12 * u, cx + off, cy + 16 * u, strokePaint(accent, 2f * u))
            canvas.drawLine(cx - 12 * u, cy + off, cx - 16 * u, cy + off, strokePaint(accent, 2f * u))
            canvas.drawLine(cx + 12 * u, cy + off, cx + 16 * u, cy + off, strokePaint(accent, 2f * u))
        }
        canvas.drawCircle(cx, cy, 4.6f * u, fillPaint(amber))
    }

    private fun color(colorRes: Int): Int = ContextCompat.getColor(context, colorRes)

    private fun strokePaint(color: Int, width: Float) = android.graphics.Paint().apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = width
        strokeCap = android.graphics.Paint.Cap.ROUND
        this.color = color
        isAntiAlias = true
    }

    private fun fillPaint(color: Int) = android.graphics.Paint().apply {
        style = android.graphics.Paint.Style.FILL
        this.color = color
        isAntiAlias = true
    }

    private fun drawAltitude(canvas: android.graphics.Canvas, cx: Float, cy: Float, u: Float, accent: Int, amber: Int) {
        val mountain = android.graphics.Path().apply {
            moveTo(cx - 18 * u, cy + 12 * u)
            lineTo(cx - 4 * u, cy - 13 * u)
            lineTo(cx + 4 * u, cy + 1 * u)
            lineTo(cx + 10 * u, cy - 6 * u)
            lineTo(cx + 19 * u, cy + 12 * u)
            close()
        }
        canvas.drawPath(mountain, strokePaint(accent, 2.4f * u))
        canvas.drawCircle(cx - 4 * u, cy - 13 * u, 2.6f * u, fillPaint(amber))
    }

    private fun drawDecibel(canvas: android.graphics.Canvas, cx: Float, cy: Float, u: Float, accent: Int, amber: Int) {
        val rect = android.graphics.RectF(cx - 15 * u, cy - 15 * u, cx + 15 * u, cy + 15 * u)
        canvas.drawArc(rect, 150f, 240f, false, strokePaint(accent, 2.4f * u))
        canvas.drawLine(cx, cy, cx + 9 * u, cy - 9 * u, strokePaint(amber, 2.6f * u))
        canvas.drawCircle(cx, cy, 2.6f * u, fillPaint(amber))
        for (i in 0 until 3) {
            val x = cx - 9 * u + i * 9 * u
            val h = (3 + i * 2) * u
            canvas.drawLine(x, cy + 20 * u, x, cy + 20 * u - h, strokePaint(accent, 2f * u))
        }
    }

    private fun drawLevel(canvas: android.graphics.Canvas, cx: Float, cy: Float, u: Float, accent: Int, amber: Int) {
        canvas.drawCircle(cx, cy, 16 * u, strokePaint(accent, 2.2f * u))
        canvas.drawCircle(cx, cy, 6 * u, strokePaint(accent, 1.6f * u))
        canvas.drawLine(cx - 20 * u, cy, cx - 17 * u, cy, strokePaint(accent, 2f * u))
        canvas.drawLine(cx + 17 * u, cy, cx + 20 * u, cy, strokePaint(accent, 2f * u))
        canvas.drawCircle(cx + 3 * u, cy - 2 * u, 4.4f * u, fillPaint(amber))
    }

    private fun drawCompass(canvas: android.graphics.Canvas, cx: Float, cy: Float, u: Float, accent: Int, amber: Int) {
        canvas.drawCircle(cx, cy, 16 * u, strokePaint(accent, 2.2f * u))
        val path = android.graphics.Path()
        path.moveTo(cx, cy - 11 * u)
        path.lineTo(cx + 4.6f * u, cy + 8 * u)
        path.lineTo(cx, cy + 4 * u)
        path.lineTo(cx - 4.6f * u, cy + 8 * u)
        path.close()
        canvas.drawPath(path, fillPaint(amber))
        canvas.drawCircle(cx, cy, 1.8f * u, fillPaint(accent))
    }

    private fun drawSpectrum(canvas: android.graphics.Canvas, cx: Float, cy: Float, u: Float, accent: Int, amber: Int) {
        val heights = floatArrayOf(6f, 13f, 20f, 10f, 15f, 7f)
        val gap = 5.4f * u
        val startX = cx - gap * (heights.size - 1) / 2f
        val baseY = cy + 10 * u
        heights.forEachIndexed { index, h ->
            val paint = if (index == 2) strokePaint(amber, 2.4f * u) else strokePaint(accent, 2.4f * u)
            val x = startX + index * gap
            canvas.drawLine(x, baseY, x, baseY - h * u, paint)
        }
        canvas.drawLine(cx - 16 * u, baseY + 4 * u, cx + 16 * u, baseY + 4 * u, strokePaint(accent, 1.4f * u))
    }

    private fun drawLight(canvas: android.graphics.Canvas, cx: Float, cy: Float, u: Float, accent: Int, amber: Int) {
        canvas.drawCircle(cx, cy, 6 * u, fillPaint(amber))
        val paint = strokePaint(accent, 2.2f * u)
        for (i in 0 until 8) {
            val angle = Math.toRadians(i * 45.0)
            val dx = Math.cos(angle).toFloat()
            val dy = Math.sin(angle).toFloat()
            canvas.drawLine(cx + dx * 10 * u, cy + dy * 10 * u, cx + dx * 15 * u, cy + dy * 15 * u, paint)
        }
    }

    private fun drawTorch(canvas: android.graphics.Canvas, cx: Float, cy: Float, u: Float, accent: Int, amber: Int) {
        val body = android.graphics.RectF(cx - 15 * u, cy - 2 * u, cx - 1 * u, cy + 12 * u)
        canvas.drawRoundRect(body, 3 * u, 3 * u, strokePaint(accent, 2.2f * u))
        canvas.drawLine(cx - 1 * u, cy - 2 * u, cx - 1 * u, cy - 8 * u, strokePaint(accent, 2.2f * u))
        canvas.drawLine(cx - 1 * u, cy + 4 * u, cx + 8 * u, cy - 12 * u, strokePaint(amber, 1.6f * u))
        canvas.drawLine(cx - 1 * u, cy + 12 * u, cx + 8 * u, cy + 14 * u, strokePaint(amber, 1.6f * u))
    }
}
