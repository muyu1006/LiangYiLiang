package com.example.liangyiliang.game.skin

import android.graphics.Canvas
import androidx.core.graphics.withRotation
import androidx.core.graphics.withSave
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader

/**
 * 皮肤球体绘制：游戏画布与商店预览共用，保证所见即所得。
 * 纯 Canvas 实现径向渐变、多层辉光、描边与各皮肤的动态小特效。
 */
object SkinArt {

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val decoPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clipPath = Path()
    private val stars = arrayOf(
        floatArrayOf(-0.32f, -0.10f, 0.10f),
        floatArrayOf(0.22f, -0.30f, 0.07f),
        floatArrayOf(0.34f, 0.18f, 0.09f),
        floatArrayOf(-0.12f, 0.34f, 0.06f),
        floatArrayOf(0.02f, 0.02f, 0.05f)
    )
    private val glowAlphas = intArrayOf(14, 22, 34, 52)
    private val hsvBuffer = FloatArray(3)
    private val gradientMatrix = android.graphics.Matrix()
    private val gradients = arrayOfNulls<RadialGradient>(SkinEffect.entries.size)
    private val tops = IntArray(gradients.size)
    private val bottoms = IntArray(gradients.size)
    private val arcRect = RectF()

    /** 当前时刻的主辉光 / 拖尾色（彩虹、熔岩等会随时间变化）。 */
    fun primary(skin: BallSkin, timeMs: Long): Int {
        val t = timeMs / 1000f
        return when (skin.effect) {
            SkinEffect.RAINBOW -> hsv((t * 140f) % 360f, 0.85f, 1f)
            SkinEffect.LAVA -> {
                val pulse = 0.5f + 0.5f * kotlin.math.sin(t * 5f)
                mix(skin.glowColor, 0xFFFFD166.toInt(), pulse * 0.6f)
            }
            SkinEffect.CYBER -> {
                val pulse = 0.5f + 0.5f * kotlin.math.sin(t * 6f)
                mix(skin.glowColor, 0xFFB14BFF.toInt(), pulse * 0.5f)
            }
            else -> skin.glowColor
        }
    }

    fun draw(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        skin: BallSkin,
        timeMs: Long,
        alpha: Int = 255
    ) {
        if (radius <= 0f) return
        val t = timeMs / 1000f
        val primary = primary(skin, timeMs)

        // 多层外辉光
        for (i in 4 downTo 1) {
            glowPaint.color = primary
            glowPaint.alpha = (glowAlphas[i - 1] * alpha / 255f).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, radius * (1f + 0.30f * i), glowPaint)
        }

        // 主体渐变
        val index = skin.effect.ordinal
        val top = topColor(skin, t)
        val bottom = if (skin.effect == SkinEffect.RAINBOW)
            hsv((t * 140f + 55f) % 360f, 0.85f, 0.92f) else skin.bottomColor
        if (gradients[index] == null || top != tops[index] || bottom != bottoms[index]) {
            gradients[index] = RadialGradient(-.35f, -.42f, 1.35f, top, bottom, Shader.TileMode.CLAMP)
            tops[index] = top
            bottoms[index] = bottom
        }
        val gradient = gradients[index]
        gradientMatrix.setScale(radius, radius)
        gradientMatrix.postTranslate(cx, cy)
        gradient?.setLocalMatrix(gradientMatrix)
        bodyPaint.shader = gradient
        bodyPaint.alpha = alpha
        canvas.drawCircle(cx, cy, radius, bodyPaint)

        // 皮肤内部装饰（裁剪在球内）
        clipPath.reset()
        clipPath.addCircle(cx, cy, radius, Path.Direction.CW)
        canvas.withSave {
            clipPath(SkinArt.clipPath)
            drawInside(canvas, cx, cy, radius, skin, t, alpha)
        }

        // 边缘亮环
        rimPaint.color = mix(top, Color.WHITE, 0.55f)
        rimPaint.alpha = (170 * alpha / 255f).toInt()
        rimPaint.strokeWidth = radius * 0.07f
        canvas.drawCircle(cx, cy, radius * 0.94f, rimPaint)

        // 左上高光
        highlightPaint.color = Color.WHITE
        highlightPaint.alpha = (105 * alpha / 255f).toInt()
        canvas.drawCircle(
            cx - radius * 0.32f,
            cy - radius * 0.38f,
            radius * 0.28f,
            highlightPaint
        )
        highlightPaint.alpha = (60 * alpha / 255f).toInt()
        canvas.drawCircle(
            cx + radius * 0.28f,
            cy + radius * 0.34f,
            radius * 0.12f,
            highlightPaint
        )
    }

    private fun topColor(skin: BallSkin, t: Float): Int = when (skin.effect) {
        SkinEffect.RAINBOW -> {
            val hue = (t * 140f) % 360f
            hsv(hue, 0.72f, 1f)
        }
        SkinEffect.LAVA -> {
            val pulse = 0.5f + 0.5f * kotlin.math.sin(t * 5f)
            mix(skin.topColor, 0xFFFFF3C4.toInt(), pulse * 0.35f)
        }
        SkinEffect.GOLD -> {
            val shine = 0.5f + 0.5f * kotlin.math.sin(t * 3.2f)
            mix(skin.topColor, Color.WHITE, shine * 0.35f)
        }
        else -> skin.topColor
    }

    private fun drawInside(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        skin: BallSkin,
        t: Float,
        alpha: Int
    ) {
        when (skin.effect) {
            SkinEffect.GALAXY -> {
                // 固定在球面上的星点，随时间闪烁
                stars.forEachIndexed { i, s ->
                    val twinkle = 0.45f + 0.55f *
                        (0.5f + 0.5f * kotlin.math.sin(t * 3f + i * 1.7f))
                    decoPaint.color = Color.WHITE
                    decoPaint.alpha = (220 * twinkle * alpha / 255f).toInt()
                    canvas.drawCircle(cx + s[0] * r, cy + s[1] * r, s[2] * r, decoPaint)
                }
            }
            SkinEffect.GOLD -> {
                // 旋转的鎏金光带
                decoPaint.color = Color.WHITE
                decoPaint.alpha = (90 * alpha / 255f).toInt()
                decoPaint.strokeWidth = r * 0.16f
                decoPaint.strokeCap = Paint.Cap.ROUND
                arcRect.set(cx - r * 0.72f, cy - r * 0.72f, cx + r * 0.72f, cy + r * 0.72f)
                canvas.withRotation(t * 55f, cx, cy) { drawArc(arcRect, 18f, 64f, false, decoPaint) }
            }
            SkinEffect.CYBER -> {
                decoPaint.color = 0xFFB14BFF.toInt()
                decoPaint.alpha = (150 * alpha / 255f).toInt()
                decoPaint.strokeWidth = r * 0.10f
                arcRect.set(cx - r * 0.55f, cy - r * 0.55f, cx + r * 0.55f, cy + r * 0.55f)
                canvas.withRotation(-t * 80f, cx, cy) { drawArc(arcRect, 200f, 90f, false, decoPaint) }
            }
            SkinEffect.OCEAN -> {
                decoPaint.color = Color.WHITE
                decoPaint.alpha = (70 * alpha / 255f).toInt()
                val phase = (t * 0.8f) % 1f
                canvas.drawCircle(
                    cx - r * 0.2f,
                    cy + r * (0.35f - phase * 0.7f),
                    r * (0.05f + phase * 0.05f),
                    decoPaint
                )
                canvas.drawCircle(
                    cx + r * 0.22f,
                    cy + r * (0.45f - ((phase + 0.4f) % 1f) * 0.7f),
                    r * 0.05f,
                    decoPaint
                )
            }
            else -> Unit
        }
    }

    private fun hsv(hue: Float, sat: Float, value: Float): Int {
        hsvBuffer[0] = hue
        hsvBuffer[1] = sat
        hsvBuffer[2] = value
        return Color.HSVToColor(hsvBuffer)
    }

    private fun mix(a: Int, b: Int, ratio: Float): Int {
        val f = ratio.coerceIn(0f, 1f)
        val r = (Color.red(a) * (1 - f) + Color.red(b) * f).toInt()
        val g = (Color.green(a) * (1 - f) + Color.green(b) * f).toInt()
        val bl = (Color.blue(a) * (1 - f) + Color.blue(b) * f).toInt()
        return Color.rgb(r, g, bl)
    }
}
