package com.example.liangyiliang.ui.level

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import com.example.liangyiliang.sensor.DeviceSensors
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.R
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.databinding.FragmentLevelBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.util.Format
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max

class LevelFragment : BaseScreenFragment() {

    private var _binding: FragmentLevelBinding? = null
    private val binding get() = _binding!!

    private val viewModel: LevelViewModel by viewModels()
    private var tone: ToneGenerator? = null
    private var wasLeveled = false
    private var lastBeep = 0L

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentLevelBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        wireHeader()
        binding.btnSaveReading.setOnClickListener { saveRecord() }
        setTitle(getString(R.string.module_level))

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        startSensor(if (DeviceSensors.hasAccelerometer(requireContext())) null else R.string.unavailable_accel, viewModel::start)
    }

    override fun onPause() {
        viewModel.stop()
        super.onPause()
    }

    private fun render(state: LevelViewModel.UiState) {
        binding.btnSaveReading.isEnabled = state.ready
        binding.bubble.visibility = if (state.ready) View.VISIBLE else View.INVISIBLE
        if (!state.ready) {
            binding.tvX.setText(R.string.placeholder_empty)
            binding.tvY.setText(R.string.placeholder_empty)
            binding.tvStatus.setText(R.string.reading_waiting)
            return
        }
        binding.bubble.setTilt(state.tiltX, state.tiltY, state.leveled)
        binding.tvX.text = getString(R.string.reading_angle, Format.one(state.tiltX))
        binding.tvY.text = getString(R.string.reading_angle, Format.one(state.tiltY))

        if (state.leveled) {
            binding.tvStatus.text = getString(R.string.level_leveled)
            binding.tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.amber))
        } else {
            val tilt = max(abs(state.tiltX), abs(state.tiltY))
            binding.tvStatus.text = getString(R.string.level_tilt, Format.one(tilt))
            binding.tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
        }

        if (state.leveled && !wasLeveled) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastBeep > 1200L) {
                lastBeep = now
                beep()
            }
        }
        wasLeveled = state.leveled
    }

    private fun beep() {
        val generator = tone ?: runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 45) }.getOrNull()?.also { tone = it }
        runCatching { generator?.startTone(ToneGenerator.TONE_PROP_BEEP, 70) }
    }

    private fun saveRecord() {
        val state = viewModel.state.value
        if (!state.ready) {
            Toast.makeText(requireContext(), getString(R.string.level_hint), Toast.LENGTH_SHORT).show()
            return
        }
        val tilt = max(abs(state.tiltX), abs(state.tiltY))
        val extra = JSONObject()
            .put("tiltX", state.tiltX.toDouble())
            .put("tiltY", state.tiltY.toDouble())
            .put("leveled", state.leveled)
            .toString()
        val record = RecordEntity(
            type = RecordType.TILT.key,
            value = tilt.toDouble(),
            unit = RecordType.TILT.unit,
            extra = extra
        )
        saveReading(record)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        tone?.release()
        tone = null
        _binding = null
    }
}
