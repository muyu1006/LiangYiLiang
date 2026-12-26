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

        binding.btnStart.setOnClickListener { beginDetection() }
        binding.btnRestart.setOnClickListener { beginDetection() }
        binding.btnSave.setOnClickListener { saveReport() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    override fun onPause() {
        if (viewModel.state.value.phase == EnvCheckViewModel.Phase.RUNNING) {
            viewModel.abort()
        }
        super.onPause()
    }

    override fun onDestroyView() {
        super.onDestroyView()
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
            hasMic -> micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            else -> viewModel.start(false)
        }
    }

    private fun render(state: EnvCheckViewModel.UiState) {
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

                binding.progressBar.progress = (state.progress * 1000).toInt()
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
                state.message?.let {
                    Toast.makeText(requireContext(), it, Toast.LENGTH_SHORT).show()
                }
                viewModel.consumeEmpty()
            }
        }
    }

    private fun bindReport(state: EnvCheckViewModel.UiState) {
        val report = state.report ?: return
        val none = getString(R.string.placeholder_empty)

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
            else -> ""
        }
        if (report.hasAudio && report.hasLight) {
            binding.tvSourceHint.visibility = View.GONE
        }

        binding.btnSave.isEnabled = true
    }

    private fun saveReport() {
        val place = binding.etPlace.text?.toString()?.trim().orEmpty()
        val entity = viewModel.buildEntity(place) ?: return

        viewLifecycleOwner.lifecycleScope.launch {
            LiangApp.instance.records.insert(entity)
            Toast.makeText(requireContext(), R.string.env_saved, Toast.LENGTH_SHORT).show()
            binding.btnSave.isEnabled = false
        }
    }

    companion object {
        private const val DB_STABLE_THRESHOLD = 4f
        private const val LUX_STABLE_THRESHOLD = 40f
    }
}
