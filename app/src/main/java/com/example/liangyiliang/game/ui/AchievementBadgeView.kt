package com.example.liangyiliang.game.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.PathParser
import com.example.liangyiliang.R

/** 以成就 ID 选择徽章和刻纹。未解锁时保留轮廓，仅改用灰蓝金属色。 */
class AchievementBadgeView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val ribbon = PathParser.createPathFromPathData("M14,37L8,60L20,56L27,63L32,42L37,63L44,56L56,60L49,37Z")
    private var rim = Path()
    private var glyph = Path()
    private var metal: Shader? = null
    private var edge = 0
    private var face = 0
    private var detail = 0

    fun bind(key: String, earned: Boolean) {
        val shape = when (key) {
            "first_play", "perfect", "plays_10", "versus_win" -> SHIELD
            "clear_all", "clear_1", "ai_win", "plays_50" -> HEXAGON
            else -> SEAL
        }
        rim = PathParser.createPathFromPathData(shape)
        glyph = PathParser.createPathFromPathData(when (key) {
            "first_play" -> "M26,19L43,29L26,39Z"
            "clear_1" -> "M24,41V17Q28,14 33,18T43,18V31Q38,34 33,31T24,31"
            "clear_all" -> "M20,23L26,28L32,18L38,28L44,23L41,37H23Z M24,41H40"
            "perfect" -> "M20,29L29,38L44,21"
            "ai_win" -> "M21,23H43V38H21Z M32,17V23 M27,29V31 M37,29V31"
            "plays_10" -> "M20,24L25,20V38 M32,20H42V38H32Z"
            "plays_50" -> "M33,15Q45,29 42,35Q34,47 24,37Q18,31 24,24L28,29Z"
            "coins_1000" -> "M32,17L43,29L32,41L21,29Z M32,23V35"
            "wins_20" -> "M23,19H41V26Q41,34 32,34Q23,34 23,26Z M32,34V40 M26,40H38"
            "versus_win" -> "M20,17L43,41 M44,17L21,41 M19,33L28,42 M45,33L36,42"
            "stars_9" -> "M32,16L36,26L46,29L36,32L32,43L28,32L18,29L28,26Z"
            else -> "M32,16L36,25L46,26L39,33L41,43L32,38L23,43L25,33L18,26L28,25Z"
        })
        val hue = when (shape) {
            SHIELD -> R.color.secondary
            HEXAGON -> R.color.violet
            else -> R.color.amber
        }
        edge = context.getColor(if (earned) hue else R.color.badge_steel)
        face = context.getColor(R.color.badge_face)
        if (earned) face = ColorUtils.blendARGB(face, edge, 0.18f)
        detail = context.getColor(if (earned) hue else R.color.badge_engraving)
        metal = LinearGradient(8f, 4f, 52f, 54f, intArrayOf(edge, ColorUtils.blendARGB(edge,
            android.graphics.Color.WHITE, 0.63f), edge, ColorUtils.blendARGB(edge,
            android.graphics.Color.BLACK, 0.3f)), null, Shader.TileMode.CLAMP)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = minOf(width, height) / 64f
        canvas.save()
        canvas.translate(width / 2f - 32 * scale, height / 2f - 32 * scale)
        canvas.scale(scale, scale)
        paint.style = Paint.Style.FILL
        paint.color = edge
        canvas.drawPath(ribbon, paint)
        paint.shader = metal
        canvas.drawPath(rim, paint)
        paint.shader = null
        canvas.save()
        canvas.scale(0.83f, 0.83f, 32f, 29f)
        paint.color = face
        canvas.drawPath(rim, paint)
        canvas.scale(0.90f, 0.90f, 32f, 29f)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.4f
        paint.color = edge
        canvas.drawPath(rim, paint)
        canvas.restore()
        paint.strokeWidth = 2.7f
        paint.color = detail
        canvas.drawPath(glyph, paint)
        canvas.restore()
    }

    private companion object {
        const val SHIELD = "M32,2L56,11V29Q55,47 32,57Q9,47 8,29V11Z"
        const val HEXAGON = "M32,1L56,15V43L32,57L8,43V15Z"
        const val SEAL = "M32,1L42,5L52,9L56,19L60,29L56,39L52,49L42,53L32,57L22,53L12,49L8,39L4,29L8,19L12,9L22,5Z"
    }
}
