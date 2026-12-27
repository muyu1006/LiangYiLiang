package com.example.liangyiliang.ui.records

import android.app.DatePickerDialog
import android.app.Dialog
import android.app.TimePickerDialog
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.DialogHistoryFilterBinding
import com.example.liangyiliang.util.Format
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Calendar

internal fun Fragment.filterDialog(filter: HistoryFilter, apply: (HistoryFilter) -> Unit): AlertDialog {
    val b = DialogHistoryFilterBinding.inflate(layoutInflater)
    val context = requireContext()
    var picker: Dialog? = null
    var from = filter.from
    var to = filter.through
    b.keyword.setText(filter.keyword)
    b.favoritesOnly.isChecked = filter.favoriteOnly

    fun update() {
        fun time(value: Long?) = value?.let { Format.fullTime(it).dropLast(3) } ?: getString(R.string.query_any)
        b.fromTime.text = getString(R.string.query_from, time(from))
        b.toTime.text = getString(R.string.query_to, time(to))
        b.error.isVisible = (from ?: Long.MIN_VALUE) > (to ?: Long.MAX_VALUE)
    }

    fun preset(days: Int) {
        val date = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_MONTH, 1)
        }
        to = date.timeInMillis - 1
        date.add(Calendar.DAY_OF_MONTH, -days)
        from = date.timeInMillis
        update()
    }

    fun pick(start: Boolean) {
        val date = Calendar.getInstance()
        val prior = if (start) from else to
        date.timeInMillis = prior ?: (if (start) to else from) ?: System.currentTimeMillis()
        val hour = if (prior == null) (if (start) 0 else 23) else date.get(Calendar.HOUR_OF_DAY)
        val minute = if (prior == null) (if (start) 0 else 59) else date.get(Calendar.MINUTE)
        picker = DatePickerDialog(context, { _, y, m, d ->
            picker = TimePickerDialog(context, { _, h, min ->
                date.clear()
                date.set(y, m, d, h, min, 0)
                if (start) from = date.timeInMillis else to = date.timeInMillis + 59999L
                update()
            }, hour, minute, true).apply { show() }
        }, date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH)).apply { show() }
    }

    b.fromTime.setOnClickListener { pick(true) }
    b.toTime.setOnClickListener { pick(false) }
    b.today.setOnClickListener { preset(1) }
    b.week.setOnClickListener { preset(7) }
    b.allTime.setOnClickListener { from = null; to = null; update() }
    update()
    val dialog = MaterialAlertDialogBuilder(context).setTitle(R.string.query_filter).setView(b.root)
        .setNeutralButton(R.string.query_reset) { _, _ -> apply(HistoryFilter()) }
        .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.query_apply, null)
        .setOnDismissListener { picker?.dismiss() }.show()
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        if (!b.error.isVisible) {
            apply(filter.copy(keyword = b.keyword.text.toString().trim(), favoriteOnly = b.favoritesOnly.isChecked,
                from = from, through = to))
            dialog.dismiss()
        }
    }
    return dialog
}
