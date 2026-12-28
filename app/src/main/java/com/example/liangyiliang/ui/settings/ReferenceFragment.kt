package com.example.liangyiliang.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import com.example.liangyiliang.MainActivity
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentReferenceBinding
import com.example.liangyiliang.databinding.ItemTopicBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.ui.records.MaintenanceFragment

class ReferenceFragment : BaseScreenFragment(R.layout.fragment_reference) {
    private val expanded = mutableSetOf(0)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        wireHeader()
        val privacy = arguments?.getBoolean("privacy") == true
        setTitle(getString(if (privacy) R.string.profile_privacy else R.string.profile_guide))
        val page = FragmentReferenceBinding.bind(view)
        page.intro.setText(if (privacy) R.string.privacy_intro else R.string.guide_intro)
        savedInstanceState?.getIntArray("expanded")?.let {
            expanded.clear()
            expanded.addAll(it.toList())
        }
        val questions = resources.getStringArray(if (privacy) R.array.privacy_questions else R.array.guide_questions)
        val answers = resources.getStringArray(if (privacy) R.array.privacy_answers else R.array.guide_answers)
        questions.forEachIndexed { index, title ->
            val row = ItemTopicBinding.inflate(layoutInflater, page.topics, true)
            row.question.text = title
            row.answer.text = answers[index]
            fun update() {
                val open = index in expanded
                row.answer.isVisible = open
                val icon = if (open) R.drawable.ic_fold else R.drawable.ic_unfold
                row.question.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, icon, 0)
                ViewCompat.setStateDescription(row.question, getString(
                    if (open) R.string.topic_open else R.string.topic_closed
                ))
            }
            row.question.setOnClickListener {
                if (!expanded.add(index)) expanded.remove(index)
                update()
            }
            update()
        }
        page.manage.setText(if (privacy) R.string.privacy_manage else R.string.storage_backup)
        page.manage.setOnClickListener {
            if (privacy) openPermissions()
            else (requireActivity() as MainActivity).open(MaintenanceFragment())
        }
    }

    private fun openPermissions() {
        val uri = Uri.fromParts("package", requireContext().packageName, null)
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), R.string.privacy_unavailable, Toast.LENGTH_LONG).show()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putIntArray("expanded", expanded.toIntArray())
    }

    companion object {
        fun privacy() = ReferenceFragment().apply { arguments = bundleOf("privacy" to true) }
    }
}
