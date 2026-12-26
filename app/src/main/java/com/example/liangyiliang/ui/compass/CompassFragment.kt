package com.example.liangyiliang.ui.compass

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.MainActivity
import com.example.liangyiliang.R
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.databinding.FragmentCompassBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.util.Format
import kotlinx.coroutines.launch
import org.json.JSONObject

class CompassFragment : BaseScreenFragment() {

    private var _binding: FragmentCompassBinding? = null
    private val binding get() = _binding!!

    private val viewModel: CompassViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentCompassBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        wireHeader()
        binding.btnSaveReading.setOnClickListener { saveRecord() }
        setTitle(getString(R.string.module_compass))

        binding.tvDeclination.setOnClickListener {
            (requireActivity() as MainActivity).openSettings()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.start()
    }

    override fun onPause() {
        viewModel.stop()
        super.onPause()
    }

    private fun render(state: CompassViewModel.UiState) {
        binding.btnSaveReading.isEnabled = state.ready
        binding.dial.setAzimuth(state.azimuth)
        binding.tvAzimuth.text = if (state.ready) "${Format.zero(state.azimuth)}°" else "--°"
        binding.tvDirection.text = if (state.ready) state.direction else ""
        binding.tvField.text = if (state.ready) "${Format.one(state.field)} μT" else "-- μT"
        binding.tvNorthReference.setText(
            if (state.declination == null) R.string.compass_magnetic_north else R.string.compass_true_north
        )
        binding.tvDeclination.text = state.declination?.let { Format.signed(it, "°") } ?: "—"
        binding.tvWarning.isVisible = state.warning
    }

    private fun saveRecord() {
        val state = viewModel.state.value
        if (!state.ready) {
            Toast.makeText(requireContext(), getString(R.string.compass_hint), Toast.LENGTH_SHORT).show()
            return
        }
        val extra = JSONObject()
            .put("direction", state.direction)
            .put("field", state.field.toDouble())
            .put("declination", state.declination?.toDouble() ?: JSONObject.NULL)
            .put("northReference", if (state.declination == null) "magnetic" else "true_manual")
            .toString()
        val record = RecordEntity(
            type = RecordType.AZIMUTH.key,
            value = state.azimuth.toDouble(),
            unit = RecordType.AZIMUTH.unit,
            extra = extra
        )
        viewLifecycleOwner.lifecycleScope.launch {
            LiangApp.instance.records.insert(record)
            Toast.makeText(requireContext(), getString(R.string.saved), Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
