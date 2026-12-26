package com.example.liangyiliang.ui

import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.liangyiliang.R
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.util.CsvExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 各测量页共用的骨架：统一处理返回键与右上角动作按钮。
 */
abstract class BaseScreenFragment(contentLayoutId: Int = 0) : Fragment(contentLayoutId) {

    protected fun wireHeader(action: (() -> Unit)? = null, actionIcon: Int = R.drawable.ic_bookmark) {
        val view = view ?: return
        view.findViewById<ImageButton?>(R.id.btnBack)?.setOnClickListener {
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

    protected fun exportRecords(load: suspend () -> List<RecordEntity>) {
        viewLifecycleOwner.lifecycleScope.launch {
            val records = load()
            if (records.isEmpty()) {
                Toast.makeText(requireContext(), getString(R.string.export_empty), Toast.LENGTH_SHORT).show()
                return@launch
            }
            val context = requireContext().applicationContext
            val result = withContext(Dispatchers.IO) { CsvExporter.export(context, records) }
            val message = result.fold(
                onSuccess = { getString(R.string.export_done) + "\n$it" },
                onFailure = { getString(R.string.export_failed, it.message ?: getString(R.string.unknown_error)) }
            )
            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
        }
    }
}
