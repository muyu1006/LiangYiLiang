package com.example.liangyiliang.ui.env

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withResumed
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentEnvCheckBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.util.Format
import kotlinx.coroutines.launch

class EnvCheckFragment : BaseScreenFragment() {

    private var _binding: FragmentEnvCheckBinding? = null
    private val binding get() = _binding!!

    private val viewModel: EnvCheckViewModel by viewModels()

    private var requested = false
    private var rendered: EnvCheckViewModel.Phase? = null
    private var savedReport: EnvCheckViewModel.Report? = null
    private val micPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (_binding != null) {
                viewLifecycleOwner.lifecycleScope.launch {
                    viewLifecycleOwner.lifecycle.withResumed { viewModel.start(granted) }
                }
            }
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentEnvCheckBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        wireHeader()
        setTitle(getString(R.string.env_title))

        requested = savedInstanceState?.getBoolean("requested") ?: requested
        binding.cancel.setOnClickListener { viewModel.abort() }
        binding.permissions.setOnClickListener {
            startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.fromParts("package", requireContext().packageName, null)))
        }
        binding.btnStart.setOnClickListener { beginDetection() }
        binding.btnRestart.setOnClickListener { beginDetection() }
        binding.btnSave.setOnClickListener { saveReport() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("requested", requested)
        super.onSaveInstanceState(outState)
    }

    private fun blocked() = requested && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)

    override fun onResume() {
        super.onResume()
        val mic = com.example.liangyiliang.sensor.DeviceSensors.hasMicrophone(requireContext())
        val light = com.example.liangyiliang.sensor.DeviceSensors.hasLight(requireContext())
        val granted = ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        binding.idleNoise.setText(when {
            !mic -> R.string.lab_absent
            granted -> R.string.env_available
            else -> R.string.permission_needed
        })
        binding.idleLight.setText(if (light) R.string.env_available else R.string.lab_absent)
        binding.idleNoiseState.setText(R.string.decibel_unit)
        binding.idleLightState.setText(R.string.light_unit)
        binding.permissions.visibility = if (mic && !granted && blocked()) View.VISIBLE else View.GONE
        binding.btnStart.isEnabled = light || (mic && (granted || !blocked()))
        if (!light && !mic) status(R.string.status_hardware, R.string.unavailable_env, R.drawable.ic_motion)
    }

    override fun onPause() {
        if (viewModel.state.value.phase == EnvCheckViewModel.Phase.RUNNING) {
            viewModel.abort()
        }
        super.onPause()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        rendered = null
        _binding = null
    }

    private fun beginDetection() {
        val context = requireContext()
        val hasMic = context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        when {
            hasMic && granted -> viewModel.start(true)
            hasMic && !blocked() -> {
                requested = true
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            else -> viewModel.start(false)
        }
    }

    private fun render(state: EnvCheckViewModel.UiState) {
        if (rendered != state.phase) {
            if (rendered != null) binding.contentGroup.scrollTo(0, 0)
            rendered = state.phase
        }
        when (state.phase) {
            EnvCheckViewModel.Phase.IDLE -> {
                binding.panelIdle.visibility = View.VISIBLE
                binding.panelRunning.visibility = View.GONE
                binding.panelResult.visibility = View.GONE
            }

            EnvCheckViewModel.Phase.RUNNING -> {
                binding.panelIdle.visibility = View.GONE
                binding.panelRunning.visibility = View.VISIBLE
                binding.panelResult.visibility = View.GONE

                binding.progressRing.trackFraction(state.progress, requireContext().getColor(R.color.accent))
                fun source(active: Boolean, value: Float?) = when {
                    !active -> R.string.env_offline
                    value == null -> R.string.lab_wait
                    else -> R.string.env_collecting
                }
                binding.tvRunNoiseState.setText(source(state.audioOn, state.curDb))
                binding.tvRunLightState.setText(source(state.lightOn, state.curLux))
                binding.tvCountdown.text = getString(R.string.env_countdown, state.remainSec)
                binding.tvRunNoise.text = state.curDb?.let { "${Format.one(it)} dB" }
                    ?: getString(R.string.placeholder_empty)
                binding.tvRunLight.text = state.curLux?.let { "${Format.zero(it)} lx" }
                    ?: getString(R.string.placeholder_empty)
            }

            EnvCheckViewModel.Phase.DONE -> {
                binding.panelIdle.visibility = View.GONE
                binding.panelRunning.visibility = View.GONE
                binding.panelResult.visibility = View.VISIBLE
                bindReport(state)
            }

            EnvCheckViewModel.Phase.EMPTY -> {
                binding.panelIdle.visibility = View.VISIBLE
                binding.panelRunning.visibility = View.GONE
                binding.panelResult.visibility = View.GONE
                status(R.string.env_retry, R.string.env_no_data, R.drawable.ic_motion, R.string.retry_load) {
                    content()
                    viewModel.consumeEmpty()
                }
            }
        }
    }

    private fun bindReport(state: EnvCheckViewModel.UiState) {
        val report = state.report ?: return
        val none = getString(R.string.placeholder_empty)

        val tint = requireContext().getColor(EnvironmentGrade.forScore(report.score).color)
        binding.scoreRing.show(report.score, tint, true)
        binding.tvScore.setTextColor(tint)
        binding.tvScore.text = report.score.toString()
        binding.tvGrade.text = report.gradeLabel

        binding.tvNoiseValue.text = report.avgDb?.let { "${Format.one(it)} dB" } ?: none
        binding.tvNoiseEval.text = report.noiseLabel ?: none

        binding.tvLightValue.text = report.avgLux?.let { "${Format.zero(it)} lx" } ?: none
        binding.tvLightEval.text = report.lightLabel ?: none

        binding.tvNoiseSpread.text = report.dbSpread?.let { "${Format.one(it)} dB" } ?: none
        binding.tvNoiseSpreadEval.text = report.dbSpread?.let {
            getString(if (it < DB_STABLE_THRESHOLD) R.string.env_stable else R.string.env_unstable)
        } ?: none

        binding.tvLightSpread.text = report.luxSpread?.let { "${Format.zero(it)} lx" } ?: none
        binding.tvLightSpreadEval.text = report.luxSpread?.let {
            getString(if (it < LUX_STABLE_THRESHOLD) R.string.env_stable else R.string.env_unstable)
        } ?: none

        binding.tvSourceHint.visibility = View.VISIBLE
        binding.tvSourceHint.text = when {
            !report.hasAudio -> getString(R.string.env_only_light)
            !report.hasLight -> getString(R.string.env_only_noise)
            else -> getString(R.string.env_full)
        }
        binding.btnSave.isEnabled = savedReport !== report
    }

    private fun saveReport() {
        val report = viewModel.state.value.report ?: return
        val place = binding.etPlace.text?.toString()?.trim().orEmpty()
        val entity = viewModel.buildEntity(place) ?: return
        binding.btnSave.isEnabled = false
        saveReading(entity, R.string.env_saved, failed = { binding.btnSave.isEnabled = true }) {
            savedReport = report
        }
    }

    companion object {
        private const val DB_STABLE_THRESHOLD = 4f
        private const val LUX_STABLE_THRESHOLD = 40f
    }
}
