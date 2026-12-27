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
import com.example.liangyiliang.ui.MicrophoneScreen
import com.example.liangyiliang.util.Format
import com.example.liangyiliang.widget.ArcGaugeView
import kotlinx.coroutines.launch

class DecibelFragment : MicrophoneScreen() {

    private var _binding: FragmentDecibelBinding? = null
    private val binding get() = _binding!!

    private val viewModel: DecibelViewModel by viewModels()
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
                ArcGaugeView.Zone(65f, 75f, ContextCompat.getColor(requireContext(), R.color.amber)),
                ArcGaugeView.Zone(75f, 85f, ContextCompat.getColor(requireContext(), R.color.orange)),
                ArcGaugeView.Zone(85f, 110f, ContextCompat.getColor(requireContext(), R.color.danger))
            )
        )

        binding.btnReset.setOnClickListener { viewModel.reset() }
        binding.tvOffset.setOnClickListener { (requireActivity() as com.example.liangyiliang.MainActivity).openCalibration() }
        binding.btnToggle.setOnClickListener {
            pausedByUser = viewModel.state.value.running
            if (pausedByUser) viewModel.pause() else onAuthorized()
        }


        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    override fun startAudio() = viewModel.start()

    override fun onPause() {
        viewModel.pause()
        super.onPause()
    }

    private fun render(state: DecibelViewModel.UiState) {
        if (state.failed) {
            audioFailure()
            return
        }
        binding.tvLive.setText(when {
            !state.running -> R.string.sound_paused
            !state.hasSample -> R.string.reading_waiting
            else -> R.string.sound_live
        })
        binding.btnSaveReading.isEnabled = state.hasSample
        binding.tvOffset.text = getString(R.string.sound_offset, state.offset)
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
            state.failed -> getString(R.string.audio_start_failed)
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
        val record = viewModel.snapshot() ?: return
        saveReading(record)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
