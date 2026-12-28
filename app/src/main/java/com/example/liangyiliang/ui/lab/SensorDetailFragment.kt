package com.example.liangyiliang.ui.lab

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentSensorDetailBinding
import com.example.liangyiliang.ui.BaseScreenFragment
import com.example.liangyiliang.util.CsvExporter
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

internal class LabSession : ViewModel() {
    lateinit var series: LabSeries
    var trial: Experiment.Trial? = null
    var firstOpen = true
}

class SensorDetailFragment : BaseScreenFragment(R.layout.fragment_sensor_detail), SensorEventListener {
    private val session by viewModels<LabSession>()
    private val series get() = session.series
    private val type get() = requireArguments().getInt("type")
    private val unit get() = requireArguments().getString("unit").orEmpty()
    private lateinit var manager: SensorManager
    private var sensor: Sensor? = null
    private var ui: FragmentSensorDetailBinding? = null
    private var confirm: AlertDialog? = null
    private val cells = mutableListOf<TextView>()
    private var unavailable = false
    private var lastRender = 0L
    private val experiment get() = when (type) {
        Sensor.TYPE_ACCELEROMETER -> Experiment.TILT
        Sensor.TYPE_GYROSCOPE -> Experiment.SPIN
        Sensor.TYPE_LIGHT -> Experiment.LIGHT
        Sensor.TYPE_MAGNETIC_FIELD -> Experiment.FIELD
        else -> null
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        wireHeader()
        val args = requireArguments()
        setTitle(args.getString("title").orEmpty())
        manager = requireNotNull(requireContext().getSystemService(SensorManager::class.java))
        sensor = manager.getSensorList(Sensor.TYPE_ALL).getOrNull(args.getInt("index"))
            ?.takeIf { it.type == type && it.name == args.getString("name") }
        if (session.firstOpen) session.series = LabSeries(args.getInt("axes"))
        val b = FragmentSensorDetailBinding.bind(view)
        ui = b
        b.hardware.text = args.getString("hardware")
        b.theory.text = explanation(type)
        b.trialPanel.isVisible = experiment != null
        experiment?.let { task ->
            b.trialTitle.text = getString(R.string.lab_task, task.title)
            b.steps.text = task.steps
            b.baseline.setOnClickListener {
                val sample = series.samples.lastOrNull() ?: return@setOnClickListener
                session.trial = Experiment.Trial(task, sample.values)
                render()
            }
        }
        b.toggle.setOnClickListener { if (series.running) pause() else start() }
        b.reset.setOnClickListener {
            confirm = MaterialAlertDialogBuilder(requireContext())
                .setTitle("重新采集？").setMessage("当前样本、统计和实验基准将清空。需要保留时请先导出 CSV。")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.lab_reset) { _, _ ->
                    pause()
                    session.series = LabSeries(series.axes)
                    session.trial = null
                    start()
                }.show()
        }
        b.export.setOnClickListener { export() }
        repeat(series.axes + 1) { row ->
            val strip = LinearLayout(view.context)
            b.stats.addView(strip)
            repeat(4) { col ->
                val cell = TextView(view.context).apply {
                    gravity = if (col == 0) Gravity.START else Gravity.END
                    setTextAppearance(if (row == 0) R.style.Text_Label else R.style.Text_Body)
                    if (row == 0) text = listOf("通道", "当前", "最小", "最大")[col]
                    else if (col == 0) {
                        text = if (series.axes == 1) "值" else "XYZ"[row - 1].toString()
                        setTextColor(context.getColor(b.plot.colors[row - 1]))
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                    } else cells.add(this)
                }
                strip.addView(cell, LinearLayout.LayoutParams(0, -2, if (col == 0) 0.55f else 1f))
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (session.firstOpen) {
            session.firstOpen = false
            start()
        } else render()
    }

    override fun onPause() {
        pause()
        super.onPause()
    }

    private fun pause() {
        series.pause()
        manager.unregisterListener(this)
        render()
    }

    private fun start() {
        if (!isResumed || series.full || series.running) return
        val device = sensor
        unavailable = device == null || device.reportingMode == Sensor.REPORTING_MODE_ONE_SHOT ||
            !runCatching { manager.registerListener(this, device, SensorManager.SENSOR_DELAY_GAME) }.getOrDefault(false)
        if (!unavailable) series.resume()
        render()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!isResumed || event.sensor != sensor || !series.accept(event.timestamp, event.values)) return
        session.trial?.observe(event.values)
        if (series.full) manager.unregisterListener(this)
        if (series.full || sensor?.reportingMode != Sensor.REPORTING_MODE_CONTINUOUS ||
            series.samples.size == 1 || SystemClock.uptimeMillis() - lastRender >= 100) render()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun render() {
        val b = ui ?: return
        lastRender = SystemClock.uptimeMillis()
        val rows = series.samples
        val current = rows.lastOrNull()?.values
        val rate = when {
            sensor?.reportingMode != Sensor.REPORTING_MODE_CONTINUOUS -> "按事件上报"
            else -> series.hz?.let { "%.1f Hz".format(Locale.ROOT, it) } ?: "等待采样"
        }
        b.state.text = when {
            unavailable -> "此传感器无法实时读取"
            series.full -> "已达采集上限，请导出或重新采集"
            else -> (if (series.running) "采集中" else "已暂停") + "  ·  $rate  ·  ${rows.size} 点"
        }
        val channel = if (series.axes == 3) "三轴" else "首通道"
        b.range.text = getString(R.string.lab_range, channel, unit)
        b.plot.series = series
        b.plot.invalidate()
        for (i in 0 until series.axes) {
            cells[3 * i].text = if (current == null) "—" else fmt(current[i])
            cells[3 * i + 1].text = if (current == null) "—" else fmt(series.low[i])
            cells[3 * i + 2].text = if (current == null) "—" else fmt(series.high[i])
        }
        b.toggle.isEnabled = !series.full && sensor != null && sensor?.reportingMode != Sensor.REPORTING_MODE_ONE_SHOT
        b.toggle.text = when {
            series.running -> "暂停"
            unavailable -> "重试"
            else -> "继续"
        }
        b.export.isEnabled = current != null
        b.reset.isEnabled = current != null
        b.baseline.isEnabled = current != null && series.running
        val trial = session.trial
        b.baseline.text = if (trial == null) "记录基准" else "重新记录基准"
        b.result.isVisible = trial != null
        if (trial != null) {
            val label = when (trial.experiment) {
                Experiment.TILT -> "Z 轴"
                Experiment.LIGHT -> "照度"
                else -> "合成值"
            }
            b.result.text = getString(R.string.lab_difference, label, fmt(trial.initial), unit,
                fmt(trial.delta), fmt(trial.peak), trial.experiment.interpretation)
        }
    }

    private fun fmt(value: Number) = "%.2f".format(Locale.ROOT, value.toDouble())

    private fun export() {
        pause()
        val snapshot = series.samples.toList()
        val name = sensor?.name.orEmpty()
        val id = type
        val units = unit
        val axes = series.axes
        val context = requireContext().applicationContext
        requireActivity().lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                CsvExporter.writeCsv(context, "sensor_${id}_") { writeLabCsv(it, name, id, units, axes, snapshot) }
            }
            Toast.makeText(context, result.fold({ "已导出 ${snapshot.size} 点\n$it" }, { "导出失败，请检查可用空间" }), Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroyView() {
        confirm?.dismiss()
        confirm = null
        cells.clear()
        ui = null
        super.onDestroyView()
    }
}

private fun explanation(type: Int) = when (type) {
    Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_ACCELEROMETER_UNCALIBRATED ->
        "微小质量块的偏移反映各轴加速度，静止时也能测出重力分量。水平仪、自动旋屏和体感迷宫都用它判断姿态。"
    Sensor.TYPE_GYROSCOPE, Sensor.TYPE_GYROSCOPE_UNCALIBRATED ->
        "芯片内振动结构在旋转时产生侧向偏移，由此测出各轴角速度。相机防抖和动作追踪用它捕捉快速转动。"
    Sensor.TYPE_MAGNETIC_FIELD, Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED ->
        "磁敏元件把三个方向的磁场转换为电信号。指南针结合重力方向估算磁北，附近的磁体可能使方向偏离。"
    Sensor.TYPE_LIGHT -> "光敏元件把入射光转换为电信号，估算环境照度。自动亮度和光照计会根据这个数值响应环境变化。"
    Sensor.TYPE_PRESSURE -> "气压变化使敏感薄膜形变。短时间内对比气压可以估计高度差，天气变化也会影响结果。"
    Sensor.TYPE_PROXIMITY -> "常见方案用反射的红外光判断物体靠近，通话时可据此关闭屏幕。有些设备只区分远和近。"
    Sensor.TYPE_GRAVITY, Sensor.TYPE_LINEAR_ACCELERATION -> "系统估计重力分量，将运动和重力分开，可用于姿态判断与动作识别。"
    Sensor.TYPE_STEP_COUNTER, Sensor.TYPE_STEP_DETECTOR -> "系统根据周期性的运动特征识别步伐，可用于步行统计。读取可能需要活动识别权限。"
    Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR ->
        "系统融合多个传感器估计空间姿态，常用于三维视角控制。曲线仅显示第一个分量，完整矢量可在 CSV 中查看。"
    else -> "此类型由系统或厂商定义。可改变手机姿态或环境，比较首通道读数和响应延迟，导出全部通道进一步分析。具体含义以设备说明为准。"
}
