package com.example.liangyiliang.ui.torch

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentTorchBinding
import com.example.liangyiliang.ui.PermissionScreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class TorchFragment : PermissionScreen(Manifest.permission.CAMERA) {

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
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentTorchBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        wireHeader()
        setTitle(getString(R.string.module_torch))
        controller = TorchController(requireContext())

        binding.indicator.setOnClickListener { select(if (mode == Mode.OFF) Mode.STEADY else Mode.OFF) }
        binding.chipOff.setOnClickListener { select(Mode.OFF) }
        binding.chipSteady.setOnClickListener { select(Mode.STEADY) }
        binding.chipSlow.setOnClickListener { select(Mode.SLOW) }
        binding.chipSos.setOnClickListener { select(Mode.SOS) }

        select(Mode.OFF)
    }

    override fun onAuthorized() {
        if (!controller.available) {
            status(R.string.status_hardware, R.string.unavailable_torch, R.drawable.ic_flash)
            return
        }
        controller.observeUnavailable {
            if (mode != Mode.OFF) showFailure(R.string.torch_failed)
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

    }

    private fun showFailure(message: Int) {
        blinkJob?.cancel()
        controller.setTorch(false)
        mode = Mode.OFF
        updateChips()
        updateIndicator()
        status(R.string.status_torch, message, R.drawable.ic_flash, R.string.retry_load) {
            if (isResumed) {
                content()
                select(Mode.STEADY)
            }
        }
    }

    private fun updateChips() {
        binding.chipOff.isSelected = mode == Mode.OFF
        binding.chipSteady.isSelected = mode == Mode.STEADY
        binding.chipSlow.isSelected = mode == Mode.SLOW
        binding.chipSos.isSelected = mode == Mode.SOS
    }

    private fun updateIndicator() {
        binding.indicator.isSelected = mode != Mode.OFF
        binding.indicator.contentDescription = getString(R.string.torch_switch) + " · " + getString(mode.labelRes)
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
