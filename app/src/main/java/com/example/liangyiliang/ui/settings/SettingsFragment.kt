package com.example.liangyiliang.ui.settings

import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.MainActivity
import com.example.liangyiliang.R
import com.example.liangyiliang.data.PrefsRepository
import com.example.liangyiliang.databinding.FragmentSettingsBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.util.CsvExporter
import com.example.liangyiliang.util.Format
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class SettingsFragment : BaseScreenFragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private val prefs get() = LiangApp.instance.prefs
    private var currentDeclination = 0f

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        wireHeader()
        setTitle(getString(R.string.settings_title))

        binding.rowCalibration.setOnClickListener { (requireActivity() as MainActivity).openCalibration() }
        binding.rowTheme.setOnClickListener { cycleTheme() }
        binding.rowDeclination.setOnClickListener { editDeclination() }
        binding.rowExport.setOnClickListener { export() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    prefs.dbOffset.collect { offset ->
                        binding.tvOffset.text = getString(R.string.settings_calibration_desc, offset.toString())
                    }
                }
                launch {
                    prefs.theme.collect { theme ->
                        binding.tvTheme.text = getString(
                            when (theme) {
                                PrefsRepository.THEME_LIGHT -> R.string.settings_theme_light
                                PrefsRepository.THEME_SYSTEM -> R.string.settings_theme_system
                                else -> R.string.settings_theme_dark
                            }
                        )
                    }
                }
                launch {
                    prefs.declination.collect { value ->
                        currentDeclination = value
                        binding.tvDeclination.text = getString(R.string.settings_declination_desc, Format.one(value))
                    }
                }
            }
        }
    }

    private fun cycleTheme() {
        viewLifecycleOwner.lifecycleScope.launch {
            val current = prefs.themeOnce()
            val next = when (current) {
                PrefsRepository.THEME_DARK -> PrefsRepository.THEME_LIGHT
                PrefsRepository.THEME_LIGHT -> PrefsRepository.THEME_SYSTEM
                else -> PrefsRepository.THEME_DARK
            }
            prefs.setTheme(next)
            AppCompatDelegate.setDefaultNightMode(LiangApp.nightModeOf(next))
        }
    }

    private fun editDeclination() {
        val input = EditText(requireContext()).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            hint = getString(R.string.settings_declination)
            setText(Format.one(currentDeclination))
        }
        val container = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).roundToInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.settings_declination)
            .setMessage(R.string.declination_lead)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val value = input.text.toString().toFloatOrNull() ?: 0f
                viewLifecycleOwner.lifecycleScope.launch { prefs.setDeclination(value) }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun export() {
        viewLifecycleOwner.lifecycleScope.launch {
            val records = LiangApp.instance.records.loadAll()
            if (records.isEmpty()) {
                Toast.makeText(requireContext(), getString(R.string.export_empty), Toast.LENGTH_SHORT).show()
                return@launch
            }
            val result = CsvExporter.export(requireContext(), records)
            val message = result.fold(
                onSuccess = { getString(R.string.export_done) + "\n$it" },
                onFailure = { getString(R.string.export_failed, it.message ?: "未知错误") }
            )
            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
