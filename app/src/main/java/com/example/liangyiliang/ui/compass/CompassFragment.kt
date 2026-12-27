package com.example.liangyiliang.ui.compass

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.R
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.databinding.FragmentCompassBinding
import com.example.liangyiliang.domain.MagneticQuality.Issue
import com.example.liangyiliang.sensor.DeviceSensors
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.ui.chooseNumber
import com.example.liangyiliang.ui.settings.editDeclination
import com.example.liangyiliang.util.Format
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.json.JSONObject

class CompassFragment : BaseScreenFragment() {

    private var editor: androidx.appcompat.app.AlertDialog? = null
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

        binding.lock.setOnClickListener { viewModel.toggleLock() }
        binding.mark.setOnClickListener {
            val s = viewModel.state.value
            viewModel.target(if (s.target == null) s.azimuth else null)
        }
        binding.setTarget.setOnClickListener {
            val s = viewModel.state.value
            editor = chooseNumber(R.string.bearing_target, R.string.bearing_target_hint,
                (s.target ?: s.azimuth ?: 0f).roundToInt() % 360, 0..359) { viewModel.target(it.toFloat()) }
        }
        binding.guide.setOnClickListener {
            editor = MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.bearing_guide)
                .setMessage(R.string.bearing_steps).setPositiveButton(android.R.string.ok, null).show()
        }
        binding.tvDeclination.setOnClickListener {
            if (editor?.isShowing != true) editor = editDeclination(viewModel.state.value.declination)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        startSensor(when {
            !DeviceSensors.hasAccelerometer(requireContext()) -> R.string.unavailable_accel
            !DeviceSensors.hasMagnetometer(requireContext()) -> R.string.unavailable_mag
            else -> null
        }, viewModel::start)
    }

    override fun onPause() {
        viewModel.stop()
        super.onPause()
    }

    private fun render(state: CompassViewModel.UiState) {
        val angle = state.azimuth
        binding.btnSaveReading.isEnabled = angle != null
        binding.dial.isVisible = angle != null
        binding.dial.mark(state.target)
        if (angle != null) binding.dial.setAzimuth(angle)
        binding.tvAzimuth.text = angle?.let { "${it.roundToInt() % 360}°" } ?: "--°"
        binding.tvDirection.text = angle?.let(viewModel::direction).orEmpty()
        binding.tvField.text = state.field?.let { "${Format.one(it)} μT" } ?: "-- μT"
        binding.lock.isEnabled = angle != null
        binding.lock.setText(if (state.locked != null) R.string.bearing_unlock else R.string.bearing_lock)
        binding.lockedHint.isVisible = state.locked != null
        binding.mark.isEnabled = state.target != null || angle != null
        binding.mark.setText(if (state.target != null) R.string.bearing_clear else R.string.bearing_mark)
        binding.deviation.isVisible = state.target != null
        state.target?.let { target ->
            val delta = state.deviation
            val turn = when {
                delta == null -> getString(R.string.reading_waiting)
                abs(delta) < 0.5f -> getString(R.string.bearing_aligned)
                else -> getString(if (delta > 0f) R.string.bearing_right else R.string.bearing_left, Format.one(abs(delta)))
            }
            binding.deviation.text = getString(R.string.bearing_delta, Format.one(target), turn)
        }
        binding.fieldPlot.plot(state.curve)
        binding.fieldRange.text = if (state.curve.size < 2) getString(R.string.reading_waiting)
            else getString(R.string.bearing_range, Format.one(state.curve.min().toFloat()), Format.one(state.curve.max().toFloat()))
        binding.tvNorthReference.setText(
            if (state.declination == null) R.string.compass_magnetic_north else R.string.compass_true_north
        )
        binding.tvDeclination.text = state.declination?.let { Format.signed(it, "°") } ?: "—"
        binding.tvWarning.isVisible = state.warning != null
        state.warning?.let {
            binding.tvWarning.setText(when (it) {
                Issue.WEAK -> R.string.bearing_weak
                Issue.STRONG -> R.string.compass_warn
                Issue.UNSTABLE -> R.string.bearing_invalid
                Issue.LOW_ACCURACY -> R.string.bearing_low
            })
        }
    }

    private fun saveRecord() {
        val state = viewModel.state.value
        val angle = state.azimuth ?: return
        val extra = JSONObject()
            .put("direction", viewModel.direction(angle))
            .put("field", state.field?.toDouble())
            .put("locked", state.locked != null)
            .put("target", state.target?.toDouble())
            .put("turn", state.deviation?.toDouble())
            .put("declination", state.declination?.toDouble() ?: JSONObject.NULL)
            .put("northReference", if (state.declination == null) "magnetic" else "true_manual")
            .toString()
        val record = RecordEntity(
            type = RecordType.AZIMUTH.key,
            value = angle.toDouble(),
            unit = RecordType.AZIMUTH.unit,
            extra = extra
        )
        saveReading(record)
    }

    override fun onDestroyView() {
        editor?.dismiss()
        editor = null
        super.onDestroyView()
        _binding = null
    }
}
