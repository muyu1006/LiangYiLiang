package com.example.liangyiliang.ui

import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.example.liangyiliang.R

/**
 * 各测量页共用的骨架：统一处理返回键与右上角动作按钮。
 */
abstract class BaseScreenFragment(contentLayoutId: Int = 0) : Fragment(contentLayoutId) {

    protected fun wireHeader(action: (() -> Unit)? = null, actionIcon: Int = R.drawable.ic_bookmark) {
        val view = view ?: return
        view.findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            parentFragmentManager.popBackStack()
        }
        val button = view.findViewById<ImageButton?>(R.id.btnAction)
        if (button != null) {
            if (action == null) {
                button.visibility = View.GONE
            } else {
                button.visibility = View.VISIBLE
                button.setImageResource(actionIcon)
                button.setOnClickListener { action.invoke() }
            }
        }
    }

    protected fun setTitle(text: CharSequence) {
        view?.findViewById<TextView?>(R.id.tvTitle)?.text = text
    }
}
