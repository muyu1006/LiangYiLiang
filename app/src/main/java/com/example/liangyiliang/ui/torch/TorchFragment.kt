package com.example.liangyiliang.ui.torch

import android.Manifest
import android.os.Bundle
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentTorchBinding
import com.example.liangyiliang.ui.PermissionScreen
import com.example.liangyiliang.ui.chooseNumber
import com.example.liangyiliang.ui.torch.TorchController.Failure
import com.example.liangyiliang.util.Format
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class TorchFragment : PermissionScreen(Manifest.permission.CAMERA) {
    private enum class Mode { OFF, STEADY, BLINK, SOS }

    private var _binding: FragmentTorchBinding? = null
    private val binding get() = _binding!!
    private lateinit var controller: TorchController
    private var mode = Mode.OFF
    private var blinkJob: Job? = null
    private var timerJob: Job? = null
    private val timer = TorchTimer()
    private var editor: AlertDialog? = null
    private var frequency = 10
    private var level = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentTorchBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        wireHeader()
        controller = TorchController(requireContext())
        binding.indicator.setOnClickListener { select(if (mode == Mode.OFF) Mode.STEADY else Mode.OFF) }
        binding.chipOff.setOnClickListener { select(Mode.OFF) }
        binding.chipSteady.setOnClickListener { select(Mode.STEADY) }
        binding.chipSlow.setOnClickListener { select(Mode.BLINK) }
        binding.chipSos.setOnClickListener { select(Mode.SOS) }
        binding.timer.setOnClickListener {
            editor = chooseNumber(R.string.light_timer, R.string.light_timer_hint, timer.seconds, 0..3600) {
                timer.configure(it, SystemClock.elapsedRealtime(), mode != Mode.OFF)
                updateTimer()
            }
        }
        binding.frequency.progress = frequency - 5
        binding.frequency.onUserChange {
            frequency = it + 5
            labels()
            if (mode == Mode.BLINK) select(Mode.BLINK)
        }
        binding.brightness.onUserChange {
            level = it + 1
            labels()
            if (mode == Mode.STEADY) switch(true)
        }
    }

    private fun SeekBar.onUserChange(change: (Int) -> Unit) {
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) change(progress)
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
    }

    override fun onAuthorized() {
        controller.release()
        controller.connect(::failure)?.let { return failure(it) }
        if (level == 0) level = controller.defaultLevel
        level = level.coerceIn(1, controller.maxLevel)
        binding.brightness.isVisible = controller.maxLevel > 1
        binding.brightness.max = controller.maxLevel - 1
        binding.brightness.progress = level - 1
        labels()
        select(Mode.OFF)
    }

    private fun labels() {
        binding.brightnessLabel.text = if (controller.maxLevel > 1)
            getString(R.string.light_level, level, controller.maxLevel) else getString(R.string.light_fixed)
        binding.frequencyLabel.text = getString(R.string.light_frequency, Format.one(frequency / 10f))
    }

    private fun updateTimer() {
        timerJob?.cancel()
        timerJob = null
        if (mode == Mode.OFF || timer.seconds == 0) {
            binding.timer.text = if (timer.seconds == 0) getString(R.string.light_none)
                else getString(R.string.light_pending, timer.seconds)
            return
        }
        timerJob = viewLifecycleOwner.lifecycleScope.launch {
            while (isActive) {
                val left = timer.remainingMs(SystemClock.elapsedRealtime()) ?: break
                if (left == 0L) {
                    select(Mode.OFF)
                    if (binding.contentGroup.isVisible) binding.tvState.setText(R.string.light_expired)
                    break
                }
                binding.timer.text = getString(R.string.light_remaining, (left + 999) / 1000)
                delay((left - 1) % 1000 + 1)
            }
        }
    }

    private fun select(next: Mode) {
        if (next != Mode.OFF && !isResumed) return
        if (next != Mode.OFF && !hasPermission()) return failure(Failure.DENIED)
        blinkJob?.cancel()
        blinkJob = null
        mode = next
        if (next == Mode.OFF) timer.clear() else timer.start(SystemClock.elapsedRealtime())
        render()
        updateTimer()
        if (mode == Mode.OFF || mode == Mode.STEADY) {
            switch(mode == Mode.STEADY)
            return
        }
        val sos = mode == Mode.SOS
        val pattern = if (sos) BlinkPattern.sos else BlinkPattern.custom(frequency)
        blinkJob = viewLifecycleOwner.lifecycleScope.launch {
            var group = 0
            while (isActive) {
                group++
                for ((index, pulse) in pattern.withIndex()) {
                    if (!switch(true)) return@launch
                    if (sos) binding.tvState.text = getString(R.string.light_sos, group, index + 1)
                    delay(pulse.onMs)
                    if (!switch(false)) return@launch
                    delay(pulse.offMs)
                }
            }
        }
    }

    private fun switch(on: Boolean): Boolean {
        val error = controller.switch(on, level) ?: return true
        failure(error)
        return false
    }

    private fun failure(reason: Failure) {
        shutdown()
        val message = when (reason) {
            Failure.DENIED -> R.string.torch_permission
            Failure.BUSY -> R.string.light_busy
            Failure.INTERRUPTED -> R.string.light_interrupted
            Failure.UNAVAILABLE -> R.string.torch_failed
        }
        status(R.string.status_torch, message, R.drawable.ic_flash, R.string.retry_load) {
            if (isResumed && hasPermission()) {
                content()
                onAuthorized()
            }
        }
    }

    private fun render() {
        binding.chipOff.isSelected = mode == Mode.OFF
        binding.chipSteady.isSelected = mode == Mode.STEADY
        binding.chipSlow.isSelected = mode == Mode.BLINK
        binding.chipSos.isSelected = mode == Mode.SOS
        binding.indicator.isSelected = mode != Mode.OFF
        binding.tvState.text = when (mode) {
            Mode.OFF -> getString(R.string.torch_state_off)
            Mode.STEADY -> getString(R.string.torch_state_steady)
            Mode.BLINK -> getString(R.string.light_pulsing, Format.one(frequency / 10f))
            Mode.SOS -> getString(R.string.torch_state_sos)
        }
        binding.indicator.contentDescription = getString(R.string.torch_switch) + " · " + binding.tvState.text
    }

    private fun shutdown() {
        editor?.dismiss()
        editor = null
        blinkJob?.cancel()
        blinkJob = null
        mode = Mode.OFF
        timer.clear()
        updateTimer()
        controller.release()
        render()
    }

    override fun onPause() {
        shutdown()
        super.onPause()
    }

    override fun onDestroyView() {
        shutdown()
        super.onDestroyView()
        _binding = null
    }
}
