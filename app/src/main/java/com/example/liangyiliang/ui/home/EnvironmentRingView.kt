package com.example.liangyiliang.ui.home

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import com.example.liangyiliang.R

class EnvironmentRingView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 5 * resources.displayMetrics.density
    }
    private val track = context.getColor(R.color.outline)
    private var progress = 0f
    private var tint = track
    private var animator: ValueAnimator? = null

    fun trackFraction(value: Float, color: Int) {
        val sweep = value.coerceIn(0f, 1f) * 360f
        if (progress == sweep && color == tint) return
        progress = sweep
        tint = color
        invalidate()
    }

    fun show(score: Int?, color: Int, animate: Boolean) {
        animator?.cancel()
        tint = color
        val end = (score ?: 0) * 3.6f
        if (animate && end > 0f) {
            animator = ValueAnimator.ofFloat(progress, end).apply {
                duration = 260
                addUpdateListener {
                    progress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            progress = end
            invalidate()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.end()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val inset = paint.strokeWidth * 0.65f
        paint.color = track
        canvas.drawArc(inset, inset, width - inset, height - inset, 0f, 360f, false, paint)
        if (progress > 0f) {
            paint.color = tint
            canvas.drawArc(inset, inset, width - inset, height - inset, -90f, progress, false, paint)
        }
    }
}
