package com.example.liangyiliang.ui.lab

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentSensorLabBinding
import com.example.liangyiliang.databinding.ItemSensorRowBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.util.Format
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.math.sqrt

/**
 * 手机传感器实验室：列出常用传感器与设备上的全部传感器，
 * 实时显示读数，点击行查看厂商、量程、分辨率、功耗等参数。
 */
class SensorLabFragment : BaseScreenFragment(), SensorEventListener {

    private var _binding: FragmentSensorLabBinding? = null
    private val binding get() = _binding!!

    private lateinit var sensorManager: SensorManager
    private val valueViews = HashMap<Sensor, TextView>()

    private val triaxialTypes = setOf(
        Sensor.TYPE_ACCELEROMETER,
        Sensor.TYPE_GYROSCOPE,
        Sensor.TYPE_MAGNETIC_FIELD,
        Sensor.TYPE_GRAVITY,
        Sensor.TYPE_LINEAR_ACCELERATION,
        Sensor.TYPE_ACCELEROMETER_UNCALIBRATED,
        Sensor.TYPE_GYROSCOPE_UNCALIBRATED,
        Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED
    )

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSensorLabBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        wireHeader()
        setTitle(getString(R.string.lab_title))
        sensorManager = requireContext().getSystemService(Context.SENSOR_SERVICE) as SensorManager
        buildRows()
    }

    override fun onResume() {
        super.onResume()
        valueViews.keys.forEach { sensor ->
            sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onPause() {
        sensorManager.unregisterListener(this)
        super.onPause()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun buildRows() {
        binding.container.removeAllViews()
        valueViews.clear()

        addSection(getString(R.string.lab_section_builtin))
        val known = linkedMapOf(
            Sensor.TYPE_ACCELEROMETER to (R.string.lab_name_accel to R.string.lab_unit_accel),
            Sensor.TYPE_GYROSCOPE to (R.string.lab_name_gyro to R.string.lab_unit_gyro),
            Sensor.TYPE_MAGNETIC_FIELD to (R.string.lab_name_mag to R.string.lab_unit_mag),
            Sensor.TYPE_LIGHT to (R.string.lab_name_light to R.string.lab_unit_light),
            Sensor.TYPE_PROXIMITY to (R.string.lab_name_proximity to R.string.lab_unit_proximity),
            Sensor.TYPE_PRESSURE to (R.string.lab_name_pressure to R.string.lab_unit_pressure)
        )

        val shown = HashSet<Sensor>()
        known.forEach { (type, res) ->
            val sensor = sensorManager.getDefaultSensor(type)
            if (sensor != null) shown.add(sensor)
            addRow(sensor, type, getString(res.first), getString(res.second))
        }

        val others = sensorManager.getSensorList(Sensor.TYPE_ALL)
            .filter { it !in shown }
        if (others.isNotEmpty()) {
            addSection(getString(R.string.lab_section_all, others.size))
            others.forEach { sensor ->
                addRow(sensor, sensor.type, sensor.name.ifBlank { typeName(sensor.type) }, unitOf(sensor.type))
            }
        }
    }

    private fun addSection(text: String) {
        val tv = TextView(requireContext()).apply {
            this.text = text
            setTextColor(ContextCompat.getColor(requireContext(), R.color.text_tertiary))
            textSize = 11f
            letterSpacing = 0.08f
            setPadding(dp(20), dp(16), dp(20), dp(4))
        }
        binding.container.addView(tv)
    }

    private fun addRow(sensor: Sensor?, type: Int, displayName: String, unit: String) {
        val item = ItemSensorRowBinding.inflate(layoutInflater, binding.container, false)
        item.tvName.text = displayName
        item.tvSub.text = sensor?.vendor?.takeIf { it.isNotBlank() } ?: typeName(type)

        if (sensor == null) {
            item.tvValue.text = "--"
            item.tvValue.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_tertiary))
            item.tvStatus.text = getString(R.string.lab_absent)
            item.tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_tertiary))
        } else {
            item.tvValue.text = "--"
            item.tvValue.setTextColor(ContextCompat.getColor(requireContext(), R.color.accent))
            item.tvStatus.text = getString(R.string.lab_available)
            item.tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.accent))
            valueViews[sensor] = item.tvValue
            item.root.setOnClickListener { showDetail(sensor, displayName) }
        }
        binding.container.addView(item.root)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val tv = valueViews[event.sensor] ?: return
        val values = event.values
        if (values.isEmpty()) return
        val num = when {
            event.sensor.type in triaxialTypes && values.size >= 3 -> {
                val magnitude = sqrt(
                    values[0] * values[0] + values[1] * values[1] + values[2] * values[2]
                )
                Format.one(magnitude)
            }
            event.sensor.type == Sensor.TYPE_STEP_COUNTER -> Format.zero(values[0])
            else -> Format.one(values[0])
        }
        val unit = unitOf(event.sensor.type)
        tv.text = if (unit.isNotEmpty()) "$num $unit" else num
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun showDetail(sensor: Sensor, displayName: String) {
        val message = buildString {
            appendLine("${getString(R.string.lab_vendor)}：${sensor.vendor.ifBlank { "—" }}")
            appendLine("${getString(R.string.lab_type)}：${sensor.type}（${typeName(sensor.type)}）")
            appendLine("${getString(R.string.lab_resolution)}：${sensor.resolution}")
            appendLine("${getString(R.string.lab_max_range)}：${sensor.maximumRange}")
            appendLine("${getString(R.string.lab_power)}：${sensor.power} mA")
            appendLine("${getString(R.string.lab_sampling)}：${sensor.minDelay} / ${sensor.maxDelay} μs")
            append("${getString(R.string.lab_dynamic)}：${if (sensor.isDynamicSensor) getString(R.string.lab_available) else "否"}")
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(displayName)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun unitOf(type: Int): String = when (type) {
        Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GRAVITY, Sensor.TYPE_LINEAR_ACCELERATION -> getString(R.string.lab_unit_accel)
        Sensor.TYPE_GYROSCOPE -> getString(R.string.lab_unit_gyro)
        Sensor.TYPE_MAGNETIC_FIELD -> getString(R.string.lab_unit_mag)
        Sensor.TYPE_LIGHT -> getString(R.string.lab_unit_light)
        Sensor.TYPE_PROXIMITY -> getString(R.string.lab_unit_proximity)
        Sensor.TYPE_PRESSURE -> getString(R.string.lab_unit_pressure)
        Sensor.TYPE_RELATIVE_HUMIDITY -> "%"
        Sensor.TYPE_AMBIENT_TEMPERATURE -> "℃"
        Sensor.TYPE_STEP_COUNTER -> getString(R.string.lab_unit_step)
        else -> ""
    }

    private fun typeName(type: Int): String = when (type) {
        Sensor.TYPE_ACCELEROMETER -> getString(R.string.lab_name_accel)
        Sensor.TYPE_GYROSCOPE -> getString(R.string.lab_name_gyro)
        Sensor.TYPE_MAGNETIC_FIELD -> getString(R.string.lab_name_mag)
        Sensor.TYPE_LIGHT -> getString(R.string.lab_name_light)
        Sensor.TYPE_PROXIMITY -> getString(R.string.lab_name_proximity)
        Sensor.TYPE_PRESSURE -> getString(R.string.lab_name_pressure)
        Sensor.TYPE_GRAVITY -> "重力传感器"
        Sensor.TYPE_LINEAR_ACCELERATION -> "线性加速度"
        Sensor.TYPE_ROTATION_VECTOR -> "旋转矢量"
        Sensor.TYPE_ORIENTATION -> "方向传感器"
        Sensor.TYPE_STEP_COUNTER -> "计步器"
        Sensor.TYPE_STEP_DETECTOR -> "步检测"
        Sensor.TYPE_RELATIVE_HUMIDITY -> "相对湿度"
        Sensor.TYPE_AMBIENT_TEMPERATURE -> "环境温度"
        Sensor.TYPE_GAME_ROTATION_VECTOR -> "游戏旋转矢量"
        Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> "地磁旋转矢量"
        else -> "类型 $type"
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
