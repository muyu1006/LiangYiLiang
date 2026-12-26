package com.example.liangyiliang.ui.decibel

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentDecibelBinding
import com.example.liangyiliang.domain.SoundLevel
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.util.Format
import com.example.liangyiliang.widget.ArcGaugeView
import kotlinx.coroutines.launch

class DecibelFragment : BaseScreenFragment() {

    private var _binding: FragmentDecibelBinding? = null
    private val binding get() = _binding!!

    private val viewModel: DecibelViewModel by viewModels()
    private var askedPermission = false

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            startMeasuring()
        } else {
            showPermissionPanel(permanentlyDenied = !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO))
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDecibelBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        wireHeader()
        binding.btnSaveReading.setOnClickListener { saveRecord() }
        setTitle(getString(R.string.module_decibel))

        binding.gauge.setZones(
            listOf(
                ArcGaugeView.Zone(20f, 65f, ContextCompat.getColor(requireContext(), R.color.accent)),
                ArcGaugeView.Zone(65f, 85f, ContextCompat.getColor(requireContext(), R.color.amber)),
                ArcGaugeView.Zone(85f, 110f, ContextCompat.getColor(requireContext(), R.color.danger))
            )
        )

        binding.btnToggle.setOnClickListener {
            if (viewModel.state.value.running) viewModel.pause() else startMeasuring()
        }
        binding.stateButton.setOnClickListener { onStateButton() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (hasPermission()) {
            startMeasuring()
        } else {
            showPermissionPanel(false)
            if (!askedPermission) {
                askedPermission = true
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    override fun onPause() {
        viewModel.pause()
        super.onPause()
    }

    private fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun startMeasuring() {
        askedPermission = true
        binding.statePanel.isVisible = false
        binding.contentGroup.isVisible = true
        if (!viewModel.start()) {
            Toast.makeText(requireContext(), getString(R.string.audio_start_failed), Toast.LENGTH_SHORT).show()
        }
    }

    private fun showPermissionPanel(permanentlyDenied: Boolean) {
        binding.statePanel.isVisible = true
        binding.stateTitle.text = getString(R.string.permission_needed)
        binding.stateHint.text = getString(R.string.permission_needed_hint)
        binding.stateButton.text = getString(
            if (permanentlyDenied) R.string.permission_go_settings else R.string.permission_grant
        )
    }

    private fun onStateButton() {
        if (hasPermission()) {
            startMeasuring()
        } else if (shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            openAppSettings()
        }
    }

    private fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", requireContext().packageName, null))
        runCatching { startActivity(intent) }
    }

    private fun render(state: DecibelViewModel.UiState) {
        binding.btnSaveReading.isEnabled = state.hasSample
        binding.gauge.setValue(state.db)
        binding.waveform.submit(state.history, state.head, SoundLevel.normalize(state.peak))

        binding.tvValue.text = if (state.hasSample) gaugeReading(state.db) else "—"
        binding.tvMax.text = if (state.hasSample) gaugeReading(state.max) else "—"
        binding.tvMin.text = if (state.hasSample) gaugeReading(state.min) else "—"
        binding.tvAvg.text = if (state.hasSample) gaugeReading(state.avg) else "—"
        binding.tvPeak.text = getString(
            R.string.decibel_peak,
            if (state.hasSample) gaugeReading(state.peak) else "—"
        )
        binding.tvGrade.text = when {
            !state.hasSample -> getString(R.string.reading_waiting)
            state.db < SoundLevel.DISPLAY_MIN -> getString(R.string.decibel_below_range)
            state.db > SoundLevel.DISPLAY_MAX -> getString(R.string.decibel_above_range)
            else -> state.grade.label
        }
        val gradeColor = when (state.grade.level) {
            3 -> R.color.amber
            4 -> R.color.danger
            else -> R.color.accent
        }
        binding.tvGrade.setTextColor(ContextCompat.getColor(requireContext(), gradeColor))

        binding.btnToggle.setText(if (state.running) R.string.action_pause else R.string.action_resume)
    }

    private fun gaugeReading(value: Float): String = when {
        value < SoundLevel.DISPLAY_MIN -> "<" + Format.zero(SoundLevel.DISPLAY_MIN)
        value > SoundLevel.DISPLAY_MAX -> ">" + Format.zero(SoundLevel.DISPLAY_MAX)
        else -> Format.zero(value)
    }

    private fun saveRecord() {
        if (!viewModel.state.value.hasSample) {
            Toast.makeText(requireContext(), getString(R.string.empty_records_hint), Toast.LENGTH_SHORT).show()
            return
        }
        val record = viewModel.snapshot()
        viewLifecycleOwner.lifecycleScope.launch {
            LiangApp.instance.records.insert(record)
            Toast.makeText(requireContext(), getString(R.string.saved), Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
