package com.example.liangyiliang.ui.lab

import com.example.liangyiliang.util.CsvExporter
import kotlin.math.abs
import kotlin.math.sqrt

/** 每次继续都开启新段。时间戳保留系统原值，曲线和频率不跨段插值。 */
internal class LabSeries(val axes: Int, private val capacity: Int = 12_000) {
    data class Sample(val nanos: Long, val segment: Int, val values: FloatArray)

    private val rows = ArrayList<Sample>()
    val samples: List<Sample> get() = rows
    val full get() = rows.size >= capacity
    val low = FloatArray(axes) { Float.POSITIVE_INFINITY }
    val high = FloatArray(axes) { Float.NEGATIVE_INFINITY }
    var running = false
        private set
    private var segment = 0
    private var rateStart = 0
    val hz: Double? get() {
        val last = rows.lastIndex
        if (last <= rateStart) return null
        return (last - rateStart) * 1e9 / (rows[last].nanos - rows[rateStart].nanos)
    }

    fun resume() {
        if (running || full) return
        running = true
        segment++
        rateStart = rows.size
    }

    fun pause() { running = false }

    fun accept(nanos: Long, values: FloatArray): Boolean {
        if (!running || values.size < axes || values.any { !it.isFinite() } ||
            (rows.isNotEmpty() && nanos <= rows.last().nanos)) return false
        rows.add(Sample(nanos, segment, values.copyOf()))
        for (i in 0 until axes) {
            low[i] = minOf(low[i], values[i])
            high[i] = maxOf(high[i], values[i])
        }
        while (rateStart + 1 < rows.lastIndex && nanos - rows[rateStart].nanos > 1_000_000_000L) rateStart++
        if (full) pause()
        return true
    }
}

internal fun writeLabCsv(
    out: Appendable, sensor: String, type: Int, unit: String, axes: Int, samples: List<LabSeries.Sample>
) {
    val width = samples.maxOf { it.values.size }
    val prefix = "${CsvExporter.escape(sensor)},$type,${CsvExporter.escape(unit)},"
    out.append("sensor,type,unit,segment,timestamp_ns")
    repeat(width) { i ->
        val label = if (axes == 3 && i < 3) "xyz"[i].toString() else "value_$i"
        out.append(',').append(label)
    }
    out.append("\r\n")
    for (row in samples) {
        out.append(prefix).append(row.segment.toString()).append(',').append(row.nanos.toString())
        repeat(width) { i ->
            out.append(',')
            if (i < row.values.size) out.append(row.values[i].toString())
        }
        out.append("\r\n")
    }
}

internal enum class Experiment(val title: String, val steps: String, val interpretation: String) {
    TILT("倾斜与重力", "平放手机，记录基准后缓慢抬起一侧，再放平。", "静止时重力在三轴间重新分配，Z 轴变化越大，倾斜通常越明显。"),
    FIELD("不同位置的磁场", "记录基准，保持朝向不变，从桌面移到窗边。", "比较三轴合成强度。附近的金属和磁性配件也会改变结果。"),
    LIGHT("遮挡与照度", "在明亮处记录基准，用手遮住屏幕上沿，稍等后移开。", "负差值表示变暗。部分设备只在照度变化后上报。"),
    SPIN("旋转与角速度", "静止时记录基准，沿桌面慢转手机，再快转一次。", "转得越快，合成角速度一般越大。停下时读数应接近基准。");

    fun measure(values: FloatArray): Double = when (this) {
        TILT -> values[2].toDouble()
        LIGHT -> values[0].toDouble()
        else -> sqrt((0..2).sumOf { values[it].toDouble() * values[it] })
    }

    class Trial(val experiment: Experiment, values: FloatArray) {
        val initial = experiment.measure(values)
        var delta = 0.0
            private set
        var peak = 0.0
            private set
        fun observe(values: FloatArray) {
            delta = experiment.measure(values) - initial
            if (abs(delta) > abs(peak)) peak = delta
        }
    }
}
