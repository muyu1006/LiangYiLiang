package com.example.liangyiliang.ui

import android.content.Context
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.isVisible
import com.example.liangyiliang.databinding.PanelStatusBinding
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.R
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.ui.records.History
import com.example.liangyiliang.ui.records.HistoryFilter
import com.example.liangyiliang.util.CsvExporter
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 各测量页共用的骨架：统一处理返回键与右上角动作按钮。
 */
abstract class BaseScreenFragment(contentLayoutId: Int = 0) : Fragment(contentLayoutId) {

    protected fun status(title: Int, reason: Int, icon: Int, action: Int = R.string.action_back,
                         onAction: () -> Unit = { parentFragmentManager.popBackStack() }) {
        val root = requireView()
        root.findViewById<View>(R.id.contentGroup)?.isVisible = false
        root.findViewById<View>(R.id.btnSaveReading)?.isVisible = false
        PanelStatusBinding.bind(root.findViewById(R.id.statePanel)).apply {
            this.root.isVisible = true
            stateTitle.setText(title)
            stateHint.setText(reason)
            stateIcon.setImageResource(icon)
            stateButton.setText(action)
            stateButton.setOnClickListener { onAction() }
        }
    }

    protected fun content() {
        val root = requireView()
        root.findViewById<View>(R.id.contentGroup).isVisible = true
        root.findViewById<View>(R.id.btnSaveReading)?.isVisible = true
        root.findViewById<View>(R.id.statePanel).isVisible = false
    }

    protected fun startSensor(missing: Int?, start: () -> Boolean) {
        when {
            missing != null -> status(R.string.status_hardware, missing, R.drawable.ic_motion)
            !start() -> status(R.string.status_sensor, R.string.status_sensor_hint, R.drawable.ic_motion,
                R.string.retry_load) { if (isResumed) startSensor(null, start) }
            else -> content()
        }
    }

    protected fun saveReading(record: RecordEntity, message: Int = R.string.saved, failed: () -> Unit = {}, saved: () -> Unit = {}) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                LiangApp.instance.records.insert(record)
            } catch (failure: android.database.SQLException) {
                failed()
                Toast.makeText(requireContext(), R.string.save_error, Toast.LENGTH_LONG).show()
                return@launch
            }
            saved()
            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
        }
    }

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

    private val exports: CsvJob by activityViewModels()
    private var choosing: AlertDialog? = null
    private var loading = false

    protected fun exportSelected(rows: List<RecordEntity>) {
        if (exports.busy) {
            Toast.makeText(requireContext(), R.string.csv_busy, Toast.LENGTH_SHORT).show()
            return
        }
        choosing = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.action_export).setMessage(getString(R.string.batch_csv_hint, rows.size))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.action_export) { _, _ -> exports.write(requireContext().applicationContext, rows) }
            .show()
    }

    protected fun requestCsv(snapshot: History? = null) {
        if (choosing?.isShowing == true || loading) return
        if (exports.busy) {
            Toast.makeText(requireContext(), R.string.csv_busy, Toast.LENGTH_SHORT).show()
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            loading = true
            try {
                val all = snapshot?.exportRows(false) ?: try {
                    withContext(Dispatchers.IO) { LiangApp.instance.records.loadAll() }
                } catch (failure: android.database.SQLException) {
                    Toast.makeText(requireContext(), R.string.status_data, Toast.LENGTH_LONG).show()
                    return@launch
                }
                val filtered = snapshot?.takeIf { it.filter != HistoryFilter() }
                if (all.isEmpty()) {
                    Toast.makeText(requireContext(), R.string.export_empty, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val options = buildList {
                    add(getString(R.string.csv_all, all.size))
                    filtered?.let { add(getString(R.string.csv_current, it.filter.label, it.visible.size)) }
                }
                var index = if (filtered != null) 1 else 0
                choosing = MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.action_export)
                    .setSingleChoiceItems(options.toTypedArray(), index) { dialog, selected ->
                        index = selected
                        val empty = selected == 1 && filtered?.visible.isNullOrEmpty()
                        (dialog as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = !empty
                        if (empty) Toast.makeText(requireContext(), R.string.export_empty, Toast.LENGTH_SHORT).show()
                    }
                    .setPositiveButton(R.string.action_export) { _, _ ->
                        val records = if (index == 1) requireNotNull(filtered).exportRows(true) else all
                        exports.write(requireContext().applicationContext, records)
                    }
                    .setNegativeButton(android.R.string.cancel, null).show()
                if (filtered != null && filtered.visible.isEmpty()) {
                    choosing?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = false
                }
            } finally {
                loading = false
            }
        }
    }

    override fun onDestroyView() {
        choosing?.dismiss()
        choosing = null
        super.onDestroyView()
    }
}

// 两个入口共享同一个写入任务。切换根页不会取消文件写入或丢失位置提示。
class CsvJob : ViewModel() {
    var busy = false
        private set

    fun write(context: Context, records: List<RecordEntity>) {
        if (busy || records.isEmpty()) return
        busy = true
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { CsvExporter.export(context, records) }
                val message = result.fold(
                    onSuccess = { context.getString(R.string.export_done) + "\n$it" },
                    onFailure = { context.getString(R.string.export_failed, it.message ?: context.getString(R.string.unknown_error)) }
                )
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }
}
