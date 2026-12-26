package com.example.liangyiliang.ui.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withRotation
import androidx.core.graphics.withTranslation
import com.example.liangyiliang.R

/** 44 单位高的静态示意图。紧凑版用于收藏与编辑，宽版用于分类卡片。 */
class ModuleIconView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var type = ModuleType.DECIBEL
        set(value) { field = value; prepareShading(); invalidate() }
    var wide = false
        set(value) { field = value; invalidate() }

    private val mint = context.getColor(R.color.accent)
    private val blue = context.getColor(R.color.secondary)
    private val green = context.getColor(R.color.success)
    private val amber = context.getColor(R.color.amber)
    private val red = context.getColor(R.color.danger)
    private val purple = context.getColor(R.color.violet)
    private val ink = context.getColor(R.color.text_primary)
    private val muted = context.getColor(R.color.text_tertiary)
    private val surface = context.getColor(R.color.surface)
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private var gradient: Shader? = null

    private fun tint(color: Int, alpha: Int) = ColorUtils.setAlphaComponent(color, alpha)

    private fun stroke(color: Int, size: Float = 1.5f) = pen.apply {
        shader = null
        this.color = color
        strokeWidth = size
        style = Paint.Style.STROKE
    }

    private fun fill(color: Int, shading: Shader? = null) = pen.apply {
        this.color = color
        style = Paint.Style.FILL
        shader = shading
    }

    private fun prepareShading() {
        gradient = when (type) {
            ModuleType.SPECTRUM -> LinearGradient(-56f, 0f, 56f, 0f,
                intArrayOf(blue, green, amber, red, purple), null, Shader.TileMode.CLAMP)
            ModuleType.ALTITUDE -> LinearGradient(0f, -16f, 0f, 20f,
                tint(green, 150), tint(blue, 8), Shader.TileMode.CLAMP)
            ModuleType.LIGHT -> RadialGradient(0f, 0f, 22f, tint(amber, 95), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            ModuleType.TORCH -> LinearGradient(-3f, 0f, 42f, 0f, tint(amber, 180), tint(amber, 0), Shader.TileMode.CLAMP)
            ModuleType.LEVEL -> RadialGradient(-2f, -3f, 11f, tint(ink, 210), mint, Shader.TileMode.CLAMP)
            else -> null
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val span = when {
            !wide -> 44f
            type == ModuleType.COMPASS -> 48f
            type == ModuleType.ALTITUDE || type == ModuleType.LEVEL -> 80f
            else -> 120f
        }
        val scale = minOf(width / span, height / 44f)
        canvas.withTranslation(width / 2f, height / 2f) {
            canvas.scale(scale, scale)
            when (type) {
                ModuleType.DECIBEL -> sound(canvas)
                ModuleType.SPECTRUM -> spectrum(canvas)
                ModuleType.LEVEL -> level(canvas)
                ModuleType.COMPASS -> compass(canvas)
                ModuleType.ALTITUDE -> altitude(canvas)
                ModuleType.LIGHT -> light(canvas)
                ModuleType.TORCH -> torch(canvas)
                ModuleType.ENV_CHECK -> environment(canvas)
                ModuleType.SENSOR_LAB -> Unit
            }
        }
    }

    private fun sound(c: Canvas) {
        if (!wide) {
            for (i in -5..5) {
                val h = WAVE[i + 5] * 1.5f
                c.drawLine(i * 3.7f, -h, i * 3.7f, h, stroke(if (i % 3 == 0) mint else blue, 2.3f))
            }
            return
        }
        for (side in -1..1 step 2) {
            for (i in WAVE.indices) {
                val x = side * (34f + i * 2.35f)
                val h = WAVE[i] * 0.85f
                c.drawLine(x, 4f - h, x, 4f + h, stroke(tint(blue, 140), 1.25f))
            }
        }
        for (i in 0..30) {
            val color = when (i) {
                in 0..8 -> blue
                in 9..16 -> mint
                in 17..23 -> amber
                else -> red
            }
            c.drawArc(-29f, -16f, 29f, 42f, 183f + 5.65f * i, 4.1f, false, stroke(color, 3.3f))
            if (i % 3 == 0) {
                c.withRotation(-85f + i * 5.65f, 0f, 13f) {
                    drawLine(0f, -10f, 0f, -7f, stroke(muted, 1f))
                }
            }
        }
        c.drawLine(0f, 13f, -9f, -7f, stroke(ink, 2.2f))
        c.drawCircle(0f, 13f, 3.6f, fill(ink))
        c.drawCircle(0f, 13f, 1.7f, fill(blue))
    }

    private fun spectrum(c: Canvas) {
        if (!wide) c.scale(0.35f, 0.85f)
        for (i in BANDS.indices) {
            val x = -57f + i * 4f
            val h = BANDS[i].toFloat()
            c.drawRoundRect(x, 16f - h, x + 2.65f, 16f, 1.25f, 1.25f, fill(ink, gradient))
            c.drawLine(x + 0.45f, 18.5f, x + 2.2f, 18.5f, stroke(tint(muted, 110), 1f))
        }
    }

    private fun level(c: Canvas) {
        val w = if (wide) 37f else 20f
        val h = if (wide) 10f else 8f
        c.drawRoundRect(-w, -h, w, h, h, h, fill(tint(blue, 28)))
        c.drawRoundRect(-w, -h, w, h, h, h, stroke(if (wide) muted else green, 1.8f))
        c.drawLine(-w + 6, 0f, w - 6, 0f, stroke(tint(green, 130), 1f))
        for (i in -1..1 step 2) {
            c.drawLine(i * h, -h, i * h, h, stroke(green, 1.6f))
            if (wide) c.drawLine(i * 21f, -5f, i * 21f, 5f, stroke(muted, 1f))
        }
        c.drawCircle(0f, 0f, h - 3, fill(ink, gradient))
        c.drawCircle(-2f, -2f, 1.5f, fill(ink))
    }

    private fun compass(c: Canvas) {
        c.drawCircle(0f, 0f, 20f, fill(tint(blue, 18)))
        c.drawCircle(0f, 0f, 20f, stroke(muted, 1.4f))
        for (i in 0 until 32) {
            c.drawLine(0f, -17.5f, 0f, if (i % 8 == 0) -13f else -16f,
                stroke(if (i == 0) red else muted, if (i % 8 == 0) 1.6f else 0.9f))
            c.rotate(11.25f)
        }
        c.rotate(38f)
        for (i in 0..1) {
            path.rewind()
            path.moveTo(0f, -16f)
            path.lineTo(4.3f, 0f)
            path.lineTo(-4.3f, 0f)
            path.close()
            c.drawPath(path, fill(if (i == 0) red else blue))
            c.rotate(180f)
        }
        c.drawCircle(0f, 0f, 2.5f, fill(ink))
        c.drawCircle(0f, 0f, 1.2f, fill(surface))
    }

    private fun altitude(c: Canvas) {
        if (!wide) c.scale(0.54f, 0.85f)
        path.rewind()
        path.moveTo(-37f, 13f)
        path.lineTo(-12f, -13f)
        path.lineTo(0f, 1f)
        path.lineTo(18f, -18f)
        path.lineTo(37f, 8f)
        c.drawPath(path, stroke(tint(muted, 140), 1.4f))
        path.rewind()
        path.moveTo(-37f, 15f)
        path.cubicTo(-24f, 13f, -21f, -5f, -8f, 3f)
        path.cubicTo(8f, 14f, 7f, -13f, 22f, -8f)
        path.quadTo(30f, -4f, 36f, -13f)
        c.drawPath(path, stroke(mint, 2f))
        path.lineTo(36f, 19f)
        path.lineTo(-37f, 19f)
        path.close()
        c.drawPath(path, fill(ink, gradient))
        c.drawCircle(36f, -13f, 2.3f, fill(green))
    }

    private fun light(c: Canvas) {
        if (wide) c.translate(-32f, 0f)
        c.drawCircle(0f, 0f, 22f, fill(ink, gradient))
        c.drawCircle(0f, 0f, 9.5f, fill(amber))
        for (i in 0 until 12) {
            c.drawLine(0f, -13f, 0f, if (i % 2 == 0) -19f else -16f, stroke(amber, 2f))
            c.rotate(30f)
        }
        if (wide) {
            for (i in 0..19) {
                val x = 30f + 2.9f * i
                c.drawLine(x, 7f, x, if (i % 4 == 0) -7f else -1f,
                    stroke(if (i < 13) amber else muted, 1.6f))
            }
            c.drawCircle(65f, -12f, 2.4f, fill(amber))
        }
    }

    private fun torch(c: Canvas) {
        if (!wide) {
            c.scale(0.52f, 0.72f)
            c.rotate(-47f)
        } else c.rotate(-12f)
        path.rewind()
        path.moveTo(-3f, -7f)
        path.lineTo(46f, -14f)
        path.lineTo(46f, 14f)
        path.lineTo(-3f, 7f)
        path.close()
        c.drawPath(path, fill(ink, gradient))
        c.drawRoundRect(-40f, -6f, -15f, 6f, 3f, 3f, fill(tint(muted, 75)))
        c.drawRoundRect(-40f, -6f, -15f, 6f, 3f, 3f, stroke(muted))
        path.rewind()
        path.moveTo(-16f, -6f)
        path.lineTo(-9f, -10f)
        path.lineTo(-4f, -10f)
        path.lineTo(-4f, 10f)
        path.lineTo(-9f, 10f)
        path.lineTo(-16f, 6f)
        path.close()
        c.drawPath(path, fill(tint(blue, 90)))
        c.drawPath(path, stroke(blue))
        c.drawLine(-4f, -8f, -4f, 8f, stroke(amber, 2.8f))
        c.drawLine(-29f, 0f, -24f, 0f, stroke(mint, 3f))
    }

    private fun environment(c: Canvas) {
        path.rewind()
        path.moveTo(-19f, -1f)
        path.lineTo(0f, -17f)
        path.lineTo(19f, -1f)
        c.drawPath(path, stroke(mint, 2.3f))
        c.drawRoundRect(-14f, -1f, 14f, 17f, 3f, 3f, stroke(mint, 2f))
        for (i in -1..1) c.drawLine(6f * i, 12f, 6f * i, if (i == 0) 4f else 8f, stroke(amber, 2.6f))
    }

    private companion object {
        val WAVE = intArrayOf(2, 5, 8, 4, 10, 13, 6, 10, 5, 3, 2)
        val BANDS = intArrayOf(8, 14, 12, 22, 27, 17, 26, 35, 23, 15, 18, 29, 20, 12, 9,
            16, 21, 17, 13, 18, 33, 25, 17, 20, 13, 16, 21, 11, 6)
    }
}
