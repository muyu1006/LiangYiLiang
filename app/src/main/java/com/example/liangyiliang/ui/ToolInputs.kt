package com.example.liangyiliang.ui

import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.example.liangyiliang.R
import com.google.android.material.dialog.MaterialAlertDialogBuilder

internal fun Fragment.chooseNumber(
    title: Int, hint: Int, value: Int, range: IntRange, apply: (Int) -> Unit
): AlertDialog {
    val pad = resources.getDimensionPixelSize(R.dimen.space_20)
    val input = EditText(requireContext()).apply {
        inputType = InputType.TYPE_CLASS_NUMBER
        setBackgroundResource(R.drawable.bg_input)
        setPadding(pad, pad / 2, pad, pad / 2)
        setText(String.format(java.util.Locale.CHINA, "%d", value))
        selectAll()
    }
    val box = FrameLayout(requireContext()).apply {
        setPadding(pad, pad / 2, pad, 0)
        addView(input)
    }
    val dialog = MaterialAlertDialogBuilder(requireContext())
        .setTitle(title).setMessage(hint).setView(box)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(android.R.string.ok, null).show()
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val number = input.text.toString().trim().toIntOrNull()
        if (number == null || number !in range) {
            input.error = getString(R.string.tool_number_error, range.first, range.last)
        } else {
            dialog.dismiss()
            apply(number)
        }
    }
    return dialog
}
