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
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.util.Format
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class SpectrumFragment : BaseScreenFragment() {

    private var _binding: FragmentSpectrumBinding? = null
    private val binding get() = _binding!!

    private val viewModel: SpectrumViewModel by viewModels()
    private var renderedScale: Boolean? = null
    private var askedPermission = false
    private var pausedByUser = false

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (_binding != null && isResumed) {
            if (granted) startMeasuring() else showPermissionPanel()
        }
    }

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
            if (pausedByUser) viewModel.pause() else startMeasuring()
        }
        binding.chipLog.setOnClickListener { setScale(true) }
        binding.chipLinear.setOnClickListener { setScale(false) }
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
            showPermissionPanel()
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
        if (!pausedByUser) viewModel.start()
    }

    private fun showPermissionPanel() {
        val permanentlyDenied = askedPermission && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
        binding.contentGroup.isVisible = false
        binding.statePanel.isVisible = true
        binding.stateTitle.text = getString(R.string.permission_needed)
        binding.stateHint.text = getString(R.string.permission_needed_hint)
        binding.stateButton.text = getString(if (permanentlyDenied) R.string.permission_go_settings else R.string.permission_grant)
    }

    private fun onStateButton() {
        if (hasPermission()) {
            startMeasuring()
        } else if (shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", requireContext().packageName, null))
                )
            }
        }
    }

    private fun setScale(log: Boolean) {
        if (viewModel.state.value.logScale == log) return
        viewModel.toggleScale()
    }

    private fun render(state: SpectrumViewModel.UiState) {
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
        val selected = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 99f * resources.displayMetrics.density
            setColor(ContextCompat.getColor(requireContext(), R.color.surface_alt))
            setStroke((1.2f * resources.displayMetrics.density).roundToInt(), ContextCompat.getColor(requireContext(), R.color.accent))
        }
        val unselected = ContextCompat.getDrawable(requireContext(), R.drawable.bg_pill)
        val accent = ContextCompat.getColor(requireContext(), R.color.accent)
        val secondary = ContextCompat.getColor(requireContext(), R.color.text_secondary)
        binding.chipLog.background = if (state.logScale) selected else unselected
        binding.chipLog.setTextColor(if (state.logScale) accent else secondary)
        binding.chipLinear.background = if (state.logScale) unselected else selected
        binding.chipLinear.setTextColor(if (state.logScale) secondary else accent)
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
