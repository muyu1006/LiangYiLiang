package com.example.liangyiliang.ui.lab

import android.app.Dialog
import android.os.Bundle
import android.widget.LinearLayout
import androidx.core.os.bundleOf
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.ItemLessonBinding
import com.example.liangyiliang.ui.home.ModuleType
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object SensorLessons {
    private data class Lesson(val icon: ModuleType, val title: Int, val content: Int)
    private val lessons = listOf(
        Lesson(ModuleType.LEVEL, R.string.lesson_accel, R.string.lesson_accel_body),
        Lesson(ModuleType.COMPASS, R.string.lesson_north, R.string.lesson_north_body),
        Lesson(ModuleType.LIGHT, R.string.lesson_lux, R.string.lesson_lux_body),
        Lesson(ModuleType.DECIBEL, R.string.lesson_mic, R.string.lesson_mic_body),
        Lesson(ModuleType.ALTITUDE, R.string.lesson_pressure, R.string.lesson_pressure_body),
        Lesson(ModuleType.SPECTRUM, R.string.lesson_play, R.string.lesson_play_body)
    )

    fun populate(host: Fragment, container: LinearLayout) {
        val gap = container.resources.getDimensionPixelSize(R.dimen.space_8)
        lessons.chunked(2).forEach { pair ->
            val row = LinearLayout(container.context).apply { isBaselineAligned = false }
            container.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = gap })
            pair.forEachIndexed { index, lesson ->
                val card = ItemLessonBinding.inflate(host.layoutInflater, row, true)
                if (index > 0) card.root.updateLayoutParams<LinearLayout.LayoutParams> { marginStart = gap }
                card.icon.type = lesson.icon
                card.question.setText(lesson.title)
                card.root.setOnClickListener {
                    LessonDialog().apply {
                        arguments = bundleOf("title" to lesson.title, "content" to lesson.content)
                    }.show(host.childFragmentManager, "lesson")
                }
            }
        }
    }
}

class LessonDialog : DialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(requireArguments().getInt("title"))
            .setMessage(getText(requireArguments().getInt("content")))
            .setPositiveButton(android.R.string.ok, null)
            .create()
}
