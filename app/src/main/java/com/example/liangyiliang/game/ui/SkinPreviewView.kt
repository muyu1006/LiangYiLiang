package com.example.liangyiliang.game.ui

import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import com.example.liangyiliang.game.skin.BallSkin
import com.example.liangyiliang.game.skin.SkinArt

/** 商店皮肤卡片上的动态小球预览。 */
class SkinPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var skin: BallSkin? = null
        set(value) {
            field = value
            invalidate()
        }

    private val visibleRect = android.graphics.Rect()
    private val ticker = object : Runnable {
        override fun run() {
            if (getLocalVisibleRect(visibleRect)) invalidate()
            postOnAnimationDelayed(this, 32L)
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        removeCallbacks(ticker)
        if (isVisible && android.provider.Settings.Global.getFloat(
                context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
            ) > 0f) postOnAnimation(ticker)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = skin ?: return
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) * 0.30f
        SkinArt.draw(canvas, cx, cy, r, s, SystemClock.uptimeMillis())
    }
}
