package com.example.liangyiliang.game.ui

import android.content.Context
import android.graphics.Canvas
import android.os.PowerManager
import android.os.SystemClock
import com.example.liangyiliang.game.skin.SkinEffect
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
    private val power by lazy { context.getSystemService(PowerManager::class.java) }
    private var canAnimate = false
    private val tick = Runnable { if (canAnimate) invalidate() }
    private val scrollListener = android.view.ViewTreeObserver.OnScrollChangedListener {
        schedulePreview()
    }

    private fun schedulePreview() {
        removeCallbacks(tick)
        val effect = skin?.effect ?: return
        if (canAnimate && effect != SkinEffect.CLASSIC && effect != SkinEffect.NEON &&
            getLocalVisibleRect(visibleRect) && power?.isPowerSaveMode != true) {
            postOnAnimationDelayed(tick, 50L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnScrollChangedListener(scrollListener)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        canAnimate = isVisible && android.provider.Settings.Global.getFloat(
            context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) > 0f
        if (isVisible) invalidate() else removeCallbacks(tick)
    }

    override fun onDetachedFromWindow() {
        canAnimate = false
        viewTreeObserver.removeOnScrollChangedListener(scrollListener)
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = skin ?: return
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) * 0.30f
        SkinArt.draw(canvas, cx, cy, r, s, SystemClock.uptimeMillis())
        schedulePreview()
    }
}
