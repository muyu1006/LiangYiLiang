package com.example.liangyiliang.ui.altitude

import android.hardware.SensorManager
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.R
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.databinding.FragmentAltitudeBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.util.Format
import kotlinx.coroutines.launch
import org.json.JSONObject

class AltitudeFragment : BaseScreenFragment(R.layout.fragment_altitude) {
    private val viewModel: AltitudeViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentAltitudeBinding.bind(view)
        wireHeader()
        binding.btnReference.setOnClickListener { viewModel.setReference() }
        binding.btnSaveReading.setOnClickListener { saveRecord() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(binding, it) }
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

    private fun render(binding: FragmentAltitudeBinding, state: AltitudeViewModel.UiState) {
        when {
            !state.available -> status(R.string.status_hardware, R.string.unavailable_pressure, R.drawable.ic_pressure)
            state.registrationFailed -> status(R.string.status_sensor, R.string.altitude_sensor_error,
                R.drawable.ic_pressure, R.string.retry_load) { if (isResumed) viewModel.start() }
            else -> content()
        }
        val reading = state.reading
        binding.btnSaveReading.isEnabled = reading != null
        binding.btnReference.isEnabled = reading != null
        binding.tvAltitude.text = reading?.let { Format.one(it.altitudeMeters) } ?: "—"
        binding.tvPressure.text = when {
            reading != null -> getString(R.string.altitude_pressure_value, Format.one(reading.pressureHpa))
            !state.available -> getString(R.string.unavailable_pressure)
            state.registrationFailed -> getString(R.string.altitude_sensor_error)
            else -> getString(R.string.reading_waiting)
        }
        val reference = state.reference
        binding.tvRelative.text = if (reading != null && reference != null) {
            getString(R.string.altitude_relative_value, Format.signed(reading.altitudeMeters - reference.altitudeMeters, " m"))
        } else {
            getString(R.string.altitude_relative_empty)
        }
    }

    private fun saveRecord() {
        val state = viewModel.state.value
        val reading = state.reading ?: return
        val extra = JSONObject()
            .put("pressureHpa", reading.pressureHpa.toDouble())
            .put("seaLevelPressureHpa", SensorManager.PRESSURE_STANDARD_ATMOSPHERE.toDouble())
        state.reference?.let {
            extra.put("relativeMeters", (reading.altitudeMeters - it.altitudeMeters).toDouble())
        }
        val record = RecordEntity(
            type = RecordType.ALTITUDE.key,
            value = reading.altitudeMeters.toDouble(),
            unit = RecordType.ALTITUDE.unit,
            extra = extra.toString()
        )
        saveReading(record)
    }
}
