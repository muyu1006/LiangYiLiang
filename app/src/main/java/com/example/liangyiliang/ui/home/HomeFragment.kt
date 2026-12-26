package com.example.liangyiliang.ui.home

import android.hardware.Sensor
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.MainActivity
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentHomeBinding
import com.example.liangyiliang.sensor.DeviceSensors
import com.example.liangyiliang.util.Format
import kotlinx.coroutines.launch

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val activity = requireActivity() as MainActivity

        val items = ModuleCatalog.build(requireContext())
        binding.moduleList.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.moduleList.adapter = ModuleAdapter(items) { item ->
            if (item.available) {
                activity.openModule(item.type)
            } else {
                Toast.makeText(requireContext(), item.reason ?: getString(R.string.sensor_missing_title), Toast.LENGTH_SHORT).show()
            }
        }
        binding.moduleList.itemAnimator = null

        binding.btnSettings.setOnClickListener { activity.openSettings() }
        binding.btnRecords.setOnClickListener { activity.openRecords() }

        buildSensorChips()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                LiangApp.instance.records.all.collect { records ->
                    val latest = records.firstOrNull()
                    binding.recordsCount.text = if (latest == null) {
                        getString(R.string.empty_records)
                    } else {
                        getString(R.string.home_records_summary, records.size, Format.time(latest.createdAt))
                    }
                }
            }
        }
    }

    private fun buildSensorChips() {
        val context = requireContext()
        val chips = listOf(
            "麦克风" to DeviceSensors.hasMicrophone(context),
            "加速度" to DeviceSensors.hasSensor(context, Sensor.TYPE_ACCELEROMETER),
            "磁力计" to DeviceSensors.hasSensor(context, Sensor.TYPE_MAGNETIC_FIELD),
            "光线" to DeviceSensors.hasSensor(context, Sensor.TYPE_LIGHT),
            "闪光灯" to DeviceSensors.hasFlash(context),
            getString(R.string.sensor_pressure) to DeviceSensors.hasSensor(context, Sensor.TYPE_PRESSURE)
        )
        binding.sensorRow.removeAllViews()
        chips.forEach { (label, ok) ->
            val chip = TextView(context).apply {
                text = label
                textSize = 11f
                setTextColor(ContextCompat.getColor(context, if (ok) R.color.text_secondary else R.color.text_tertiary))
                setBackgroundResource(R.drawable.bg_pill)
                setCompoundDrawablesWithIntrinsicBounds(
                    if (ok) R.drawable.dot_ok else R.drawable.dot_off, 0, 0, 0
                )
                compoundDrawablePadding = (6 * resources.displayMetrics.density).toInt()
                setPadding(
                    (10 * resources.displayMetrics.density).toInt(),
                    (6 * resources.displayMetrics.density).toInt(),
                    (12 * resources.displayMetrics.density).toInt(),
                    (6 * resources.displayMetrics.density).toInt()
                )
            }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (6 * resources.displayMetrics.density).toInt() }
            binding.sensorRow.addView(chip, params)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
