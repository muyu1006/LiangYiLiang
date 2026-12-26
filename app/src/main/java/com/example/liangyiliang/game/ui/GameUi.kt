package com.example.liangyiliang.game.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.example.liangyiliang.R

/** 游戏子页面共用的纯代码标题栏 + 滚动容器，减少重复 XML 与属性遗漏。 */
object GameUi {

    fun dp(context: Context, value: Number): Int =
        (value.toFloat() * context.resources.displayMetrics.density).toInt()

    fun page(
        fragment: Fragment,
        title: String,
        showBack: Boolean = true
    ): Pair<View, LinearLayout> {
        val context = fragment.requireContext()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.bg))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 56)
            )
            setPadding(dp(context, 6), 0, dp(context, 12), 0)
        }

        val titleView = TextView(context).apply {
            text = title
            textSize = if (showBack) 15f else 18f
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(context, if (showBack) 6 else 12) }
        }

        if (showBack) {
            val back = ImageButton(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(context, 44), dp(context, 44))
                setBackgroundResource(android.R.color.transparent)
                setImageResource(R.drawable.ic_back)
                setColorFilter(ContextCompat.getColor(context, R.color.text_primary))
                contentDescription = "返回"
                setOnClickListener { fragment.parentFragmentManager.popBackStack() }
            }
            bar.addView(back)
        }
        bar.addView(titleView)

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 16), dp(context, 4), dp(context, 16), dp(context, 28))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        scroll.addView(content)

        root.addView(bar)
        root.addView(scroll)
        return root to content
    }

    fun label(
        context: Context,
        text: String,
        size: Float = 12f,
        colorRes: Int = R.color.text_secondary
    ): TextView = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(ContextCompat.getColor(context, colorRes))
    }

    fun button(context: Context, text: String, filled: Boolean): TextView =
        TextView(context).apply {
            this.text = text
            gravity = Gravity.CENTER
            textSize = 13f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            minWidth = dp(context, 84)
            setPadding(dp(context, 16), dp(context, 9), dp(context, 16), dp(context, 9))
            if (filled) {
                setBackgroundResource(R.drawable.bg_game_primary)
                setTextColor(ContextCompat.getColor(context, R.color.on_accent))
            } else {
                setBackgroundResource(R.drawable.bg_chip_selected)
                setTextColor(ContextCompat.getColor(context, R.color.accent))
            }
        }
}
