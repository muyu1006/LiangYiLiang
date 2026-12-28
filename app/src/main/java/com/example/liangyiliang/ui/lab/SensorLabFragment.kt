package com.example.liangyiliang.ui.lab

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentSensorLabBinding
import com.example.liangyiliang.databinding.ItemSensorRowBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.util.Format
import com.example.liangyiliang.MainActivity
import androidx.core.os.bundleOf
import kotlin.math.sqrt
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.LinearLayoutManager

/**
 * 手机传感器实验室：列出常用传感器与设备上的全部传感器，
 * 实时显示读数，点击行查看厂商、量程、分辨率、功耗等参数。
 */
class SensorLabFragment : BaseScreenFragment(), SensorEventListener {

    private var _binding: FragmentSensorLabBinding? = null
    private val binding get() = _binding!!

    private lateinit var sensorManager: SensorManager
    private data class Entry(val title: String, val type: Int? = null, val sensor: Sensor? = null)
    private val entries = mutableListOf<Entry>()
    private val visible = mutableMapOf<Sensor, ItemSensorRowBinding>()

    private val triaxialTypes = setOf(
        Sensor.TYPE_ACCELEROMETER,
        Sensor.TYPE_GYROSCOPE,
        Sensor.TYPE_MAGNETIC_FIELD,
        Sensor.TYPE_GRAVITY,
        Sensor.TYPE_LINEAR_ACCELERATION,
        Sensor.TYPE_GYROSCOPE_UNCALIBRATED,
        Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED
    ).let { types ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) types + Sensor.TYPE_ACCELEROMETER_UNCALIBRATED else types
    }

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
        binding.sensors.layoutManager = LinearLayoutManager(requireContext())
        binding.sensors.adapter = Sensors()
    }

    // 列表复用时先解绑旧传感器。只订阅在屏幕上且处于前台的行。
    private fun start(sensor: Sensor, row: ItemSensorRowBinding) {
        val registered = try {
            sensor.reportingMode != Sensor.REPORTING_MODE_ONE_SHOT &&
                sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        } catch (_: RuntimeException) {
            false
        }
        row.tvStatus.setText(if (registered) R.string.lab_available else R.string.lab_unreadable)
        row.tvStatus.setTextColor(requireContext().getColor(if (registered) R.color.success else R.color.amber))
        row.tvValue.setText(if (registered) R.string.lab_wait else R.string.placeholder_empty)
        row.axes.isVisible = false
    }

    override fun onResume() {
        super.onResume()
        visible.forEach(::start)
    }

    override fun onPause() {
        sensorManager.unregisterListener(this)
        super.onPause()
    }

    override fun onDestroyView() {
        binding.sensors.adapter = null
        visible.clear()
        entries.clear()
        super.onDestroyView()
        _binding = null
    }

    private fun buildRows() {
        val all = sensorManager.getSensorList(Sensor.TYPE_ALL)
        entries.add(Entry(getString(R.string.lab_count, all.size) + "\n" + getString(R.string.lab_lead)))
        entries.add(Entry(getString(R.string.lab_section_builtin)))
        val known = linkedMapOf(
            Sensor.TYPE_ACCELEROMETER to R.string.lab_name_accel,
            Sensor.TYPE_GYROSCOPE to R.string.lab_name_gyro,
            Sensor.TYPE_MAGNETIC_FIELD to R.string.lab_name_mag,
            Sensor.TYPE_LIGHT to R.string.lab_name_light,
            Sensor.TYPE_PROXIMITY to R.string.lab_name_proximity,
            Sensor.TYPE_PRESSURE to R.string.lab_name_pressure
        )

        val shown = HashSet<Sensor>()
        known.forEach { (type, res) ->
            val sensor = sensorManager.getDefaultSensor(type)
            if (sensor != null) shown.add(sensor)
            entries.add(Entry(getString(res), type, sensor))
        }

        val others = all
            .filter { it !in shown }
        if (others.isNotEmpty()) {
            entries.add(Entry(getString(R.string.lab_section_all, others.size)))
            others.forEach { sensor ->
                entries.add(Entry(sensor.name.ifBlank { typeName(sensor.type) }, sensor.type, sensor))
            }
        }
    }

    private class Holder(view: View, val row: ItemSensorRowBinding? = null) : RecyclerView.ViewHolder(view) {
        var sensor: Sensor? = null
    }

    private inner class Sensors : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = entries.size
        override fun getItemViewType(position: Int) = if (entries[position].type == null) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            if (viewType == 0) return Holder(TextView(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            val row = ItemSensorRowBinding.inflate(layoutInflater, parent, false)
            return Holder(row.root, row)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val entry = entries[position]
            val row = holder.row
            if (row == null) {
                (holder.itemView as TextView).apply {
                    text = entry.title
                    setTextAppearance(if (position == 0) R.style.Text_Body else R.style.Text_Section)
                    setBackgroundResource(if (position == 0) R.drawable.bg_lab else 0)
                    val pad = if (position == 0) dp(14) else 0
                    setPadding(pad, dp(16), pad, if (position == 0) pad else dp(4))
                }
                return
            }
            val sensor = entry.sensor
            holder.sensor = sensor
            val type = requireNotNull(entry.type)
            row.tvName.text = entry.title
            row.tvSub.text = sensor?.vendor?.takeIf { it.isNotBlank() } ?: typeName(type)
            val (icon, color) = when (type) {
                Sensor.TYPE_LIGHT -> R.drawable.ic_sun to R.color.amber
                Sensor.TYPE_MAGNETIC_FIELD -> R.drawable.ic_declination to R.color.secondary
                Sensor.TYPE_PRESSURE -> R.drawable.ic_pressure to R.color.violet
                Sensor.TYPE_GYROSCOPE -> R.drawable.ic_target to R.color.secondary
                Sensor.TYPE_PROXIMITY -> R.drawable.ic_phone to R.color.success
                else -> R.drawable.ic_motion to R.color.accent
            }
            row.icon.setImageResource(icon)
            row.icon.setColorFilter(requireContext().getColor(if (sensor == null) R.color.text_tertiary else color))
            row.tvStatus.setText(R.string.lab_absent)
            row.tvStatus.setTextColor(requireContext().getColor(R.color.text_tertiary))
            row.tvValue.isVisible = sensor != null
            row.axes.isVisible = false
            row.root.setOnClickListener(if (sensor == null) null else View.OnClickListener { showDetail(sensor, entry.title) })
            row.root.isClickable = sensor != null
            row.root.isFocusable = sensor != null
        }

        override fun onViewAttachedToWindow(holder: Holder) {
            val sensor = holder.sensor ?: return
            val row = holder.row ?: return
            visible[sensor] = row
            if (isResumed) start(sensor, row)
        }

        override fun onViewDetachedFromWindow(holder: Holder) {
            val sensor = holder.sensor ?: return
            if (visible[sensor] === holder.row) {
                visible.remove(sensor)
                sensorManager.unregisterListener(this@SensorLabFragment, sensor)
            }
        }
    }

    private fun TextView.showValue(value: String) {
        if (!android.text.TextUtils.equals(text, value)) text = value
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!isResumed) return
        val row = visible[event.sensor] ?: return
        val tv = row.tvValue
        val values = event.values
        if (values.isEmpty() || values.any { !it.isFinite() }) return
        val num = when {
            event.sensor.type in triaxialTypes && values.size >= 3 -> {
                row.axes.isVisible = true
                row.axisX.showValue(getString(R.string.lab_axis, "X", Format.one(values[0])))
                row.axisY.showValue(getString(R.string.lab_axis, "Y", Format.one(values[1])))
                row.axisZ.showValue(getString(R.string.lab_axis, "Z", Format.one(values[2])))
                val magnitude = sqrt(
                    values[0] * values[0] + values[1] * values[1] + values[2] * values[2]
                )
                Format.one(magnitude)
            }
            event.sensor.type == Sensor.TYPE_STEP_COUNTER -> Format.zero(values[0])
            else -> Format.one(values[0])
        }
        val unit = unitOf(event.sensor.type)
        tv.showValue(if (unit.isNotEmpty()) "$num $unit" else num)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun showDetail(sensor: Sensor, displayName: String) {
        val message = buildString {
            appendLine(sensor.name)
            appendLine(getString(R.string.lab_version) + "　" + sensor.version)
            appendLine("${getString(R.string.lab_vendor)}：${sensor.vendor.ifBlank { "—" }}")
            appendLine("${getString(R.string.lab_type)}：${sensor.type}（${typeName(sensor.type)}）")
            appendLine("${getString(R.string.lab_resolution)}：${sensor.resolution}")
            appendLine("${getString(R.string.lab_max_range)}：${sensor.maximumRange}")
            appendLine("${getString(R.string.lab_power)}：${sensor.power} mA")
            appendLine("${getString(R.string.lab_intervals)}：${sensor.minDelay} / ${sensor.maxDelay} μs")
            append("${getString(R.string.lab_dynamic)}：${if (sensor.isDynamicSensor) getString(R.string.lab_available) else "否"}")
        }
        (requireActivity() as MainActivity).open(SensorDetailFragment().apply {
            arguments = bundleOf(
                "title" to displayName, "hardware" to message, "name" to sensor.name,
                "index" to sensorManager.getSensorList(Sensor.TYPE_ALL).indexOf(sensor),
                "type" to sensor.type, "unit" to unitOf(sensor.type),
                "axes" to if (sensor.type in triaxialTypes) 3 else 1
            )
        })
    }

    private fun unitOf(type: Int): String = when (type) {
        Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_ACCELEROMETER_UNCALIBRATED, Sensor.TYPE_GRAVITY, Sensor.TYPE_LINEAR_ACCELERATION -> getString(R.string.lab_unit_accel)
        Sensor.TYPE_GYROSCOPE, Sensor.TYPE_GYROSCOPE_UNCALIBRATED -> getString(R.string.lab_unit_gyro)
        Sensor.TYPE_MAGNETIC_FIELD, Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED -> getString(R.string.lab_unit_mag)
        Sensor.TYPE_LIGHT -> getString(R.string.lab_unit_light)
        Sensor.TYPE_PROXIMITY -> getString(R.string.lab_unit_proximity)
        Sensor.TYPE_PRESSURE -> getString(R.string.lab_unit_pressure)
        Sensor.TYPE_RELATIVE_HUMIDITY -> getString(R.string.lab_unit_humidity)
        Sensor.TYPE_AMBIENT_TEMPERATURE -> getString(R.string.lab_unit_temperature)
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
