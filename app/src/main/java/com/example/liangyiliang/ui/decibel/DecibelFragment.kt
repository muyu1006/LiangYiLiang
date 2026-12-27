package com.example.liangyiliang.ui.decibel

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentDecibelBinding
import com.example.liangyiliang.domain.SoundLevel
import com.example.liangyiliang.ui.MicrophoneScreen
import com.example.liangyiliang.ui.chooseNumber
import com.example.liangyiliang.util.Format
import com.example.liangyiliang.widget.ArcGaugeView
import kotlin.math.ceil
import kotlinx.coroutines.launch

class DecibelFragment : MicrophoneScreen() {

    private var editor: AlertDialog? = null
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

        binding.duration.setOnClickListener {
            val s = viewModel.state.value
            editor = chooseNumber(R.string.noise_timer, R.string.noise_timer_help,
                s.durationSec, 0..3600) { restart(it, s.threshold) }
        }
        binding.threshold.setOnClickListener {
            val s = viewModel.state.value
            editor = chooseNumber(R.string.noise_limit_title, R.string.noise_limit_help,
                s.threshold, 20..110) { restart(s.durationSec, it) }
        }
        binding.finish.setOnClickListener { viewModel.finish() }
        binding.btnReset.setOnClickListener { if (!viewModel.state.value.finished) viewModel.reset() }
        binding.tvOffset.setOnClickListener { (requireActivity() as com.example.liangyiliang.MainActivity).openCalibration() }
        binding.btnToggle.setOnClickListener {
            val s = viewModel.state.value
            if (s.finished) return@setOnClickListener restart(s.durationSec, s.threshold)
            pausedByUser = s.running
            if (pausedByUser) viewModel.pause() else onAuthorized()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    private fun restart(seconds: Int, threshold: Int) {
        if (!isResumed || !hasPermission()) return
        pausedByUser = false
        if (!viewModel.restart(seconds, threshold)) audioFailure()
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
        val alert = state.running && state.hasSample && state.db > state.threshold
        binding.tvLive.setTextColor(requireContext().getColor(if (alert) R.color.danger else R.color.accent))
        binding.tvLive.text = if (alert) getString(R.string.noise_alert, state.threshold) else getString(when {
            state.finished -> R.string.noise_report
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

        binding.btnToggle.setText(when {
            state.finished -> R.string.noise_again
            state.running -> R.string.action_pause
            else -> R.string.action_resume
        })
        binding.btnReset.isVisible = !state.finished
        binding.finish.isVisible = !state.finished
        binding.finish.isEnabled = state.hasSample
        binding.btnSaveReading.setText(if (state.finished) R.string.noise_save else R.string.action_save_reading)
        binding.duration.text = if (state.durationSec == 0) getString(R.string.noise_timer)
            else getString(R.string.noise_timer_value, state.durationSec)
        binding.threshold.text = getString(R.string.noise_limit, state.threshold)
        val elapsed = Format.one(state.elapsed.toFloat())
        binding.sessionClock.text = if (state.durationSec == 0 || state.finished)
            getString(R.string.noise_elapsed, elapsed) else
            getString(R.string.noise_left, ceil(state.durationSec - state.elapsed).toInt())
        val over = Format.two(state.overSec.toFloat())
        binding.overTime.text = getString(R.string.noise_over, over)
        binding.overTime.setTextColor(requireContext().getColor(if (alert) R.color.danger else R.color.text_secondary))
        val equivalent = state.leq?.let { Format.one(it.toFloat()) } ?: "—"
        binding.equivalent.text = getString(R.string.noise_equivalent, equivalent)
        binding.historyPlot.plot(state.curve)
        binding.historyPlot.isVisible = state.curve.size >= 2
        binding.axis.text = if (state.curve.size < 2) getString(R.string.noise_wait)
            else getString(R.string.noise_axis, elapsed, Format.one(state.curve.min().toFloat()),
                Format.one(state.curve.max().toFloat()))
        val show = state.finished && !binding.report.isVisible
        binding.report.isVisible = state.finished
        if (state.finished) {
            binding.summary.text = getString(R.string.noise_details, elapsed, state.threshold, over,
                Format.one((100 * state.overSec / state.elapsed).toFloat()), Format.one(state.min),
                Format.one(state.max), Format.one(state.avg), equivalent, state.offset)
            if (show) binding.report.post {
                _binding?.let { if (it.report.isVisible) it.contentGroup.smoothScrollTo(0, it.report.top) }
            }
        }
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
        editor?.dismiss()
        editor = null
        super.onDestroyView()
        _binding = null
    }
}
