package com.example.liangyiliang.ui.light

import android.os.Bundle
import com.example.liangyiliang.sensor.DeviceSensors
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
import com.example.liangyiliang.databinding.FragmentLightBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.util.Format
import kotlinx.coroutines.launch
import org.json.JSONObject

class LightFragment : BaseScreenFragment() {

    private var _binding: FragmentLightBinding? = null
    private val binding get() = _binding!!

    private val viewModel: LightViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentLightBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        wireHeader()
        binding.btnHistory.setOnClickListener { (requireActivity() as com.example.liangyiliang.MainActivity).showHistoryFromTool() }
        binding.btnSaveReading.setOnClickListener { saveRecord() }
        setTitle(getString(R.string.module_light))

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        startSensor(if (DeviceSensors.hasLight(requireContext())) null else R.string.unavailable_light, viewModel::start)
    }

    override fun onPause() {
        viewModel.stop()
        super.onPause()
    }

    private fun render(state: LightViewModel.UiState) {
        binding.btnSaveReading.isEnabled = state.ready
        binding.scale.setLux(state.lux)
        if (!state.ready) {
            binding.tvLux.text = "--"
            binding.tvRating.text = getString(R.string.light_hint)
            binding.tvHint.text = ""
            return
        }
        binding.tvLux.text = if (state.lux >= 1000f) Format.zero(state.lux) else Format.one(state.lux)
        binding.tvRating.text = state.ratingLabel
        binding.tvHint.text = state.hint
        val colorRes = when (state.level) {
            0, 1 -> R.color.amber
            4, 5 -> R.color.amber
            else -> R.color.accent
        }
        binding.tvRating.setTextColor(ContextCompat.getColor(requireContext(), colorRes))
    }

    private fun saveRecord() {
        val state = viewModel.state.value
        if (!state.ready) {
            Toast.makeText(requireContext(), getString(R.string.light_hint), Toast.LENGTH_SHORT).show()
            return
        }
        val extra = JSONObject()
            .put("rating", state.ratingLabel)
            .put("level", state.level)
            .toString()
        val record = RecordEntity(
            type = RecordType.LUX.key,
            value = state.lux.toDouble(),
            unit = RecordType.LUX.unit,
            extra = extra
        )
        saveReading(record)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
