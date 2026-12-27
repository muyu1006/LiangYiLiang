package com.example.liangyiliang.game

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatTextView

/** 按住连续移动。键盘或无障碍单击则发出一次短按。 */
class DirectionKey(context: Context, attrs: AttributeSet) : AppCompatTextView(context, attrs) {
    var move: (Boolean) -> Unit = {}
    private var touch = false
    private val release = Runnable {
        isSelected = false
        move(false)
    }

    init { isClickable = true }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                removeCallbacks(release)
                touch = true
                isSelected = true
                isPressed = true
                move(true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (touch && event.actionMasked == MotionEvent.ACTION_UP) performClick()
                isPressed = false
                touch = false
                release.run()
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        if (!touch) {
            removeCallbacks(release)
            isSelected = true
            move(true)
            postDelayed(release, 150L)
        }
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(release)
        super.onDetachedFromWindow()
    }
}
