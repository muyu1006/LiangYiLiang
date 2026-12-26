package com.example.liangyiliang.ui.torch

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentTorchBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class TorchFragment : BaseScreenFragment() {

    private enum class Mode(val labelRes: Int) {
        OFF(R.string.torch_mode_off),
        STEADY(R.string.torch_mode_steady),
        SLOW(R.string.torch_mode_slow),
        SOS(R.string.torch_mode_sos)
    }

    private var _binding: FragmentTorchBinding? = null
    private val binding get() = _binding!!

    private lateinit var controller: TorchController
    private var mode = Mode.OFF
    private var blinkJob: Job? = null
    private var askedPermission = false

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (_binding != null && !granted) showFailure(R.string.torch_permission)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentTorchBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        wireHeader()
        setTitle(getString(R.string.module_torch))
        controller = TorchController(requireContext())

        binding.chipOff.setOnClickListener { select(Mode.OFF) }
        binding.chipSteady.setOnClickListener { select(Mode.STEADY) }
        binding.chipSlow.setOnClickListener { select(Mode.SLOW) }
        binding.chipSos.setOnClickListener { select(Mode.SOS) }

        select(Mode.OFF)
    }

    private fun hasPermission() =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    override fun onResume() {
        super.onResume()
        controller.observeUnavailable {
            if (mode != Mode.OFF) showFailure(R.string.torch_failed)
        }
        if (!hasPermission() && !askedPermission) {
            askedPermission = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onPause() {
        select(Mode.OFF)
        controller.release()
        super.onPause()
    }

    private fun select(newMode: Mode) {
        blinkJob?.cancel()
        blinkJob = null
        if (newMode != Mode.OFF && !isResumed) return
        if (newMode != Mode.OFF && !hasPermission()) {
            showFailure(R.string.torch_permission)
            return
        }
        mode = newMode
        when (newMode) {
            Mode.OFF, Mode.STEADY -> if (!controller.setTorch(newMode == Mode.STEADY)) {
                showFailure(R.string.torch_failed)
                return
            }
            Mode.SLOW, Mode.SOS -> {
                val pattern = if (newMode == Mode.SOS) BlinkPattern.sos else BlinkPattern.slow
                blinkJob = viewLifecycleOwner.lifecycleScope.launch {
                    while (isActive) {
                        for (flash in pattern) {
                            if (!controller.setTorch(true)) return@launch showFailure(R.string.torch_failed)
                            delay(flash.onMs)
                            if (!controller.setTorch(false)) return@launch showFailure(R.string.torch_failed)
                            delay(flash.offMs)
                        }
                    }
                }
                if (mode == Mode.OFF) return
            }
        }
        updateChips()
        updateIndicator()
        if (!controller.available) binding.tvState.setText(R.string.unavailable_torch)
    }

    private fun showFailure(message: Int) {
        blinkJob?.cancel()
        controller.setTorch(false)
        mode = Mode.OFF
        updateChips()
        updateIndicator()
        binding.indicator.text = "—"
        binding.tvState.setText(message)
    }

    private fun updateChips() {
        val selected = GradientDrawable().apply {
            cornerRadius = 99f * resources.displayMetrics.density
            setColor(ContextCompat.getColor(requireContext(), R.color.surface_alt))
            setStroke((1.2f * resources.displayMetrics.density).roundToInt(), ContextCompat.getColor(requireContext(), R.color.accent))
        }
        val normal = ContextCompat.getDrawable(requireContext(), R.drawable.bg_pill)
        val accent = ContextCompat.getColor(requireContext(), R.color.accent)
        val secondary = ContextCompat.getColor(requireContext(), R.color.text_secondary)

        listOf(
            Mode.OFF to binding.chipOff,
            Mode.STEADY to binding.chipSteady,
            Mode.SLOW to binding.chipSlow,
            Mode.SOS to binding.chipSos
        ).forEach { (m, chip: TextView) ->
            chip.background = if (m == mode) selected else normal
            chip.setTextColor(if (m == mode) accent else secondary)
        }
    }

    private fun updateIndicator() {
        val on = mode != Mode.OFF
        val accent = ContextCompat.getColor(requireContext(), R.color.accent)
        val surface = ContextCompat.getColor(requireContext(), R.color.surface)
        val divider = ContextCompat.getColor(requireContext(), R.color.divider)
        val circle = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (on) accent else surface)
            setStroke((1.4f * resources.displayMetrics.density).roundToInt(), if (on) accent else divider)
        }
        binding.indicator.background = circle
        binding.indicator.setTextColor(
            ContextCompat.getColor(requireContext(), if (on) R.color.on_accent else R.color.text_secondary)
        )
        binding.indicator.text = getString(mode.labelRes)
        binding.tvState.text = when (mode) {
            Mode.OFF -> getString(R.string.torch_state_off)
            Mode.STEADY -> getString(R.string.torch_state_steady)
            Mode.SLOW -> getString(R.string.torch_state_slow)
            Mode.SOS -> getString(R.string.torch_state_sos)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        blinkJob?.cancel()
        controller.release()
        _binding = null
    }
}
