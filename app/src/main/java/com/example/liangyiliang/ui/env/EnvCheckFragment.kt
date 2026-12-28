package com.example.liangyiliang.ui.env

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import com.example.liangyiliang.MainActivity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.domain.Scene
import com.example.liangyiliang.domain.ScenePlan
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withResumed
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentEnvCheckBinding
import com.example.liangyiliang.databinding.PanelSceneReportBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.util.Format
import kotlinx.coroutines.launch

class EnvCheckFragment : BaseScreenFragment() {

    private var _binding: FragmentEnvCheckBinding? = null
    private val binding get() = _binding!!

    private val viewModel: EnvCheckViewModel by viewModels()

    private var requested = false
    private var panel: PanelSceneReportBinding? = null
    private var rendered: EnvCheckViewModel.Phase? = null
    private var selected = Scene.STUDY
    private var pending: ScenePlan? = null
    private val micPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (_binding != null) {
                viewLifecycleOwner.lifecycleScope.launch {
                    viewLifecycleOwner.lifecycle.withResumed { viewModel.start(granted, pending ?: readPlan() ?: return@withResumed) }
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
        val b = binding
        Scene.entries.forEach { scene ->
            val item = layoutInflater.inflate(R.layout.item_period, b.scenes, false) as TextView
            item.text = scene.label
            item.setOnClickListener { choose(scene) }
            b.scenes.addView(item)
        }
        b.seconds.setText(getString(R.string.game_stat_value, viewModel.plan.seconds))
        inputs().zip(Scene.CUSTOM.weights).forEach { (box, value) -> box.setText(getString(R.string.game_stat_value, value)) }
        choose(Scene.entries.getOrNull(savedInstanceState?.getInt("scene") ?: selected.ordinal) ?: Scene.STUDY)
        b.history.setOnClickListener { (requireActivity() as MainActivity).showHistoryFromTool(RecordType.ENV) }
        binding.panelRunning.cancel.setOnClickListener { viewModel.abort() }
        binding.permissions.setOnClickListener {
            startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.fromParts("package", requireContext().packageName, null)))
        }
        binding.btnStart.setOnClickListener { beginDetection() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("scene", selected.ordinal)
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
        panel = null
        rendered = null
        _binding = null
    }

    private fun inputs() = with(binding) { listOf(wNoise, wLight, wChange) }

    private fun choose(scene: Scene) {
        selected = scene
        with(binding) {
            for (i in Scene.entries.indices) scenes.getChildAt(i).isSelected = scene.ordinal == i
            custom.isVisible = scene == Scene.CUSTOM
            target.text = scene.target
            guide.text = if (scene == Scene.CUSTOM) "自选检测项 · 使用自习参考范围" else
                "噪声 ${scene.weights[0]}%　照度 ${scene.weights[1]}%　${scene.change} ${scene.weights[2]}%"
        }
    }

    private fun readPlan(): ScenePlan? {
        val seconds = binding.seconds.text.toString().toIntOrNull() ?: return null
        val weights = if (selected == Scene.CUSTOM) inputs().map {
            it.text.toString().toIntOrNull() ?: return null
        } else selected.weights
        return runCatching { ScenePlan(selected, seconds, weights) }.getOrNull()
    }

    private fun beginDetection() {
        val config = readPlan()
        if (config == null) {
            android.widget.Toast.makeText(requireContext(), R.string.scene_invalid, android.widget.Toast.LENGTH_LONG).show()
            return
        }
        pending = config
        WindowCompat.getInsetsController(requireActivity().window, binding.root).hide(WindowInsetsCompat.Type.ime())
        val context = requireContext()
        val hasMic = com.example.liangyiliang.sensor.DeviceSensors.hasMicrophone(context)
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        when {
            !config.audio -> viewModel.start(false, config)
            hasMic && granted -> viewModel.start(true, config)
            hasMic && !blocked() -> {
                requested = true
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            else -> viewModel.start(false, config)
        }
    }

    private fun render(state: EnvCheckViewModel.UiState) {
        if (rendered != state.phase) {
            if (rendered != null) binding.contentGroup.scrollTo(0, 0)
            rendered = state.phase
        }
        binding.history.isVisible = state.phase != EnvCheckViewModel.Phase.RUNNING
        when (state.phase) {
            EnvCheckViewModel.Phase.IDLE -> {
                binding.panelIdle.visibility = View.VISIBLE
                binding.panelRunning.root.visibility = View.GONE
                panel?.root?.isVisible = false
            }

            EnvCheckViewModel.Phase.RUNNING -> {
                binding.panelIdle.visibility = View.GONE
                binding.panelRunning.root.visibility = View.VISIBLE
                panel?.root?.isVisible = false

                binding.panelRunning.dbPlot.plot(state.dbCurve, linear = true)
                binding.panelRunning.luxPlot.plot(state.luxCurve, linear = true)
                binding.panelRunning.progressRing.trackFraction(state.progress, requireContext().getColor(R.color.accent))
                fun source(active: Boolean, value: Float?) = when {
                    !active -> R.string.env_offline
                    value == null -> R.string.lab_wait
                    else -> R.string.env_collecting
                }
                binding.panelRunning.tvRunNoiseState.setText(source(state.audioOn, state.curDb))
                binding.panelRunning.tvRunLightState.setText(source(state.lightOn, state.curLux))
                binding.panelRunning.tvCountdown.text = getString(R.string.env_countdown, state.remainSec)
                binding.panelRunning.tvRunNoise.text = state.curDb?.let { "${Format.one(it)} dB" }
                    ?: getString(R.string.placeholder_empty)
                binding.panelRunning.tvRunLight.text = state.curLux?.let { "${Format.zero(it)} lx" }
                    ?: getString(R.string.placeholder_empty)
            }

            EnvCheckViewModel.Phase.DONE -> {
                binding.panelIdle.visibility = View.GONE
                binding.panelRunning.root.visibility = View.GONE
                bindReport(state)
            }

            EnvCheckViewModel.Phase.EMPTY -> {
                binding.panelIdle.visibility = View.VISIBLE
                binding.panelRunning.root.visibility = View.GONE
                panel?.root?.isVisible = false
                status(R.string.env_retry, R.string.env_no_data, R.drawable.ic_motion, R.string.retry_load) {
                    content()
                    viewModel.consumeEmpty()
                }
            }
        }
    }

    private fun bindReport(state: EnvCheckViewModel.UiState) {
        val report = state.report ?: return
        val data = state.result ?: return
        val card = panel ?: PanelSceneReportBinding.bind(binding.reportStub.inflate()).also {
            panel = it
            it.btnRestart.setOnClickListener { viewModel.abort() }
            it.btnSave.setOnClickListener { _ -> viewModel.save(it.etPlace.text.toString().trim()) }
        }
        val plan = viewModel.plan
        val tint = requireContext().getColor(EnvironmentGrade.forScore(report.score).color)
        fun value(reading: Double?, unit: String): String = reading?.let { "${Format.one(it.toFloat())} $unit" } ?: "—"
        fun part(i: Int) = report.parts[i]?.let { "参考分 ${Format.one(it.toFloat())}" } ?: "未计分"
        with(card) {
            root.isVisible = true
            scoreRing.show(report.score, tint, true)
            tvScore.setTextColor(tint)
            tvScore.text = getString(R.string.game_stat_value, report.score)
            tvGrade.text = viewModel.grade(report.score)
            val sources = listOfNotNull(if (state.audioOn) "噪声" else null, if (state.lightOn) "照度" else null)
            val missing = listOfNotNull(if (plan.audio && !state.audioOn) "噪声" else null,
                if (plan.light && !state.lightOn) "照度" else null)
            val used = sources.joinToString(" + ") + if (missing.isEmpty()) "" else "（${missing.joinToString()}无有效数据）"
            tvSourceHint.text = getString(R.string.scene_sources, plan.scene.label, plan.seconds,
                used, getString(R.string.scene_reference))
            tvNoiseValue.text = value(data.avgDb, "dB")
            tvLightValue.text = value(data.avgLux, "lx")
            tvNoiseEval.text = part(0)
            tvLightEval.text = part(1)
            tvNoiseSpread.text = value(data.dbSpread, "dB")
            tvLightSpread.text = value(data.luxSpread, "lx")
            tvNoiseSpreadEval.text = if (state.audioOn) "最大跳变 ${value(data.dbJump, "dB")}" else ""
            tvLightSpreadEval.text = if (state.lightOn) "最大跳变 ${value(data.luxJump, "lx")}" else ""
            breakdown.text = viewModel.breakdown(report)
            advice.text = report.advice
            basis.text = data.basis
            btnRestart.isEnabled = !state.saving
            btnSave.isEnabled = !state.saving && !state.saved
            btnSave.setText(if (state.saved) R.string.scene_done else R.string.env_save)
            etPlace.isEnabled = !state.saving && !state.saved
        }
    }
}
