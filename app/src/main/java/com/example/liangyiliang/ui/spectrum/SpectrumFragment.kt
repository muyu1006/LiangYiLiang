package com.example.liangyiliang.ui.spectrum

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentSpectrumBinding
import com.example.liangyiliang.ui.MicrophoneScreen
import com.example.liangyiliang.util.Format
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class SpectrumFragment : MicrophoneScreen() {

    private var _binding: FragmentSpectrumBinding? = null
    private val binding get() = _binding!!

    private val viewModel: SpectrumViewModel by viewModels()
    private var renderedScale: Boolean? = null
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSpectrumBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        wireHeader()
        setTitle(getString(R.string.module_spectrum))

        binding.btnToggle.setOnClickListener {
            pausedByUser = viewModel.state.value.running
            if (pausedByUser) viewModel.pause() else onAuthorized()
        }
        binding.chipLog.setOnClickListener { setScale(true) }
        binding.chipLinear.setOnClickListener { setScale(false) }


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

    private fun setScale(log: Boolean) {
        if (viewModel.state.value.logScale == log) return
        viewModel.toggleScale()
    }

    private fun render(state: SpectrumViewModel.UiState) {
        if (state.failed) {
            audioFailure()
            return
        }
        binding.tvLive.setText(when {
            !state.running -> R.string.sound_paused
            state.dominantHz <= 0f -> R.string.reading_waiting
            else -> R.string.sound_live
        })
        binding.spectrum.logScale = state.logScale
        binding.spectrum.submit(state.bands, state.dominantHz)

        binding.tvDominant.text = if (state.dominantHz > 0f) hzLabel(state.dominantHz) else "-- Hz"
        binding.tvPeaks.text = if (state.failed) {
            getString(R.string.audio_start_failed)
        } else if (state.peaks.isEmpty()) {
            ""
        } else {
            getString(R.string.spectrum_peaks) + "  " + state.peaks.joinToString(" · ") { hzShort(it) }
        }
        binding.tvResolution.text = getString(R.string.spectrum_resolution, Format.zero(state.resolutionHz))
        binding.btnToggle.setText(if (state.running) R.string.action_pause else R.string.action_resume)

        if (renderedScale == state.logScale) return
        renderedScale = state.logScale
        binding.chipLog.isSelected = state.logScale
        binding.chipLinear.isSelected = !state.logScale
    }

    private fun hzLabel(hz: Float): String =
        if (hz >= 1000f) String.format(java.util.Locale.CHINA, "%.1f kHz", hz / 1000f) else "${hz.roundToInt()} Hz"

    private fun hzShort(hz: Float): String =
        if (hz >= 1000f) String.format(java.util.Locale.CHINA, "%.1fk", hz / 1000f) else hz.roundToInt().toString()

    override fun onDestroyView() {
        super.onDestroyView()
        renderedScale = null
        _binding = null
    }
}
