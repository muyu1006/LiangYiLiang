package com.example.liangyiliang.ui.monitor

import android.app.Application
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.audio.AudioEngine
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.domain.*
import com.example.liangyiliang.sensor.DeviceSensors
import com.example.liangyiliang.sensor.MeasurementSession
import com.example.liangyiliang.sensor.SensorHub
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

enum class Meter(val title: String, val unit: String, vararg val sensors: Int) {
    SOUND("分贝仪", "dB"), LIGHT("光照计", "lx", Sensor.TYPE_LIGHT),
    COMPASS("指南针", "°", Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_MAGNETIC_FIELD),
    LEVEL("水平仪", "°", Sensor.TYPE_ACCELEROMETER),
    FREQUENCY("频谱主频", "Hz"), ALTITUDE("海拔仪", "m", Sensor.TYPE_PRESSURE);

    val needsMic get() = sensors.isEmpty()
    companion object {
        fun decode(code: String): List<Meter>? = code.split(",").map { key ->
            entries.find { it.name == key } ?: return null
        }.takeIf { it.size in 2..4 && it.distinct().size == it.size }
    }
}

data class Channel(val value: Double? = null, val curve: List<Double> = emptyList(), val hint: String = "")
enum class Mode { READY, LIVE, PAUSED, FINISHED }
data class Dashboard(
    val meters: List<Meter>, val mode: Mode = Mode.READY, val elapsed: Long = 0,
    val readings: Map<Meter, Channel> = emptyMap(), val message: String = "",
    val saving: Boolean = false, val saved: Boolean = false
)

class MonitorViewModel(app: Application) : AndroidViewModel(app), SensorHub.Listener {
    val supported = Meter.entries.filter { meter ->
        if (meter.needsMic) DeviceSensors.hasMicrophone(app)
        else meter.sensors.all { DeviceSensors.hasSensor(app, it) }
    }
    private val prefs = LiangApp.instance.prefs
    val presets = prefs.monitorSets
    private val current = MutableStateFlow(Dashboard(supported.take(2)))
    val state = current.asStateFlow()
    private val analyzer = SpectrumAnalyzer()
    private val traces = mutableMapOf<Meter, Samples>()
    private val values = mutableMapOf<Meter, Float>()
    private val hints = mutableMapOf<Meter, String>()
    private var gravity: FloatArray? = null
    private var magnetic: FloatArray? = null
    private var tick: Job? = null
    private var since = 0L
    private var accumulated = 0L
    private var endTime = 0L
    private var fftTime = 0L
    private var heading = Float.NaN
    private var offset = 94
    private var north: Float? = null
    private var calibrated = false
    // 每个刷新周期取最后一个有效音频块，不让随后到达的全零帧抹掉读数。
    private val db = java.util.concurrent.atomic.AtomicReference<Float?>()
    private val hz = java.util.concurrent.atomic.AtomicReference<Float?>()

    init {
        viewModelScope.launch {
            prefs.dbOffset.combine(prefs.configuredDeclination) { shift, reference -> shift to reference }
                .collect { (shift, reference) ->
                    if (current.value.mode == Mode.READY) {
                        offset = shift
                        north = reference
                    }
                    calibrated = true
                }
        }
    }

    private val capture = MeasurementSession(app, object : AudioEngine.Listener {
        override fun onFrame(dbfs: Float, rms: Float, samples: ShortArray, count: Int) {
            val layout = current.value.meters
            if (Meter.SOUND in layout && rms > 0f) db.set(SoundLevel.relativeDb(dbfs, offset))
            if (Meter.FREQUENCY in layout) {
                analyzer.push(samples, count)
                val now = SystemClock.elapsedRealtime()
                if (now - fftTime >= 100) {
                    fftTime = now
                    analyzer.analyze(true).dominantHz.takeIf { rms > 0f && it.isFinite() && it > 0 }?.let(hz::set)
                }
            }
        }
        override fun onFailure() {
            pause()
            current.update { it.copy(message = "录音中断，已同步暂停。请检查麦克风后继续。") }
        }
    })

    fun arrange(layout: List<Meter>) {
        if (current.value.mode != Mode.READY || layout.size !in 2..4 ||
            layout.distinct().size != layout.size || !supported.containsAll(layout)) return
        current.value = Dashboard(layout)
    }

    fun preset(layout: List<Meter>, remove: Boolean) {
        viewModelScope.launch {
            try {
                prefs.changeMonitorSet(layout.joinToString(",") { it.name }, remove)
                current.update { it.copy(message = if (remove) "已移除组合" else "组合已保存到常用") }
            } catch (_: java.io.IOException) {
                current.update { it.copy(message = "组合保存失败，请重试") }
            }
        }
    }

    fun start(granted: Boolean) {
        val s = current.value
        if (s.mode != Mode.READY && s.mode != Mode.PAUSED) return
        val audio = s.meters.any { it.needsMic }
        val warning = when {
            s.meters.size < 2 -> "可用仪表不足两个"
            !calibrated -> "正在读取校准值，请稍后重试"
            audio && !granted -> "请授权录音，或选择不需要麦克风的仪表。"
            else -> null
        }
        if (warning != null) {
            current.value = s.copy(message = warning)
            return
        }
        gravity = null
        magnetic = null
        heading = Float.NaN
        db.set(null)
        hz.set(null)
        fftTime = 0L
        values.clear()
        hints.clear()
        analyzer.reset()
        val types = s.meters.flatMap { it.sensors.asList() }.distinct().toIntArray()
        val audioOn = capture.start(audio, this, types, 40_000)
        if ((audio && !audioOn) || types.any { it !in capture.types }) {
            capture.stop()
            current.value = s.copy(message = "硬件不可用或被占用，请重试或更换组合。")
            return
        }
        since = SystemClock.elapsedRealtime()
        current.value = s.copy(mode = Mode.LIVE, message = "", readings = emptyMap())
        tick = viewModelScope.launch {
            while (true) {
                delay(200)
                refresh()
            }
        }
    }

    override fun onSensor(type: Int, values: FloatArray, timestampNanos: Long) {
        val layout = current.value.meters
        when (type) {
            Sensor.TYPE_LIGHT -> if (values[0] >= 0) this.values[Meter.LIGHT] = values[0]
            Sensor.TYPE_PRESSURE -> if (values[0] > 0) {
                this.values[Meter.ALTITUDE] = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, values[0])
                hints[Meter.ALTITUDE] = "按标准气压估算"
            }
            Sensor.TYPE_ACCELEROMETER -> {
                gravity = values.copyOf(3)
                if (Meter.LEVEL in layout) {
                    val tilt = Attitude.tiltDegrees(values)
                    this.values[Meter.LEVEL] = maxOf(abs(tilt[0]), abs(tilt[1]))
                    hints[Meter.LEVEL] = "两轴最大倾角"
                }
            }
            Sensor.TYPE_MAGNETIC_FIELD -> magnetic = values.copyOf(3)
        }
        if (Meter.COMPASS !in layout || type != Sensor.TYPE_ACCELEROMETER && type != Sensor.TYPE_MAGNETIC_FIELD) return
        val angle = Attitude.headingDegrees(gravity ?: return, magnetic ?: return)
        if (!angle.isFinite()) {
            this.values.remove(Meter.COMPASS)
            return
        }
        heading = Attitude.smoothHeading(heading, angle)
        this.values[Meter.COMPASS] = Bearing.normalize(heading + (north ?: 0f))
        hints[Meter.COMPASS] = if (north == null) "磁北" else "手动真北"
    }

    private fun refresh() {
        val s = current.value
        val channels = s.meters.associateWith { meter ->
            val trace = traces.getOrPut(meter) { Samples() }
            val value = when (meter) {
                Meter.SOUND -> db.getAndSet(null)
                Meter.FREQUENCY -> hz.getAndSet(null)
                else -> values[meter]
            }?.takeIf(Float::isFinite)?.toDouble()
            if (value != null) trace.add(value)
            Channel(value, trace.curve(), hints[meter].orEmpty())
        }
        current.value = s.copy(elapsed = accumulated + SystemClock.elapsedRealtime() - since, readings = channels)
    }

    fun pause() {
        if (current.value.mode != Mode.LIVE) return
        tick?.cancel()
        refresh()
        accumulated = current.value.elapsed
        capture.stop()
        current.update { it.copy(mode = Mode.PAUSED) }
    }

    fun finish() {
        pause()
        val s = current.value
        if (s.mode != Mode.PAUSED) return
        endTime = System.currentTimeMillis()
        val results = s.readings.mapValues { (_, channel) ->
            if (channel.value != null || channel.curve.isEmpty()) channel
            else channel.copy(value = channel.curve.last(), hint = "末次有效读数")
        }
        val valid = results.count { it.value.value != null }
        current.value = s.copy(mode = Mode.FINISHED, readings = results, message = when {
            valid < 2 -> "有效读数不足两项，无法保存。请调整组合后重新监测。"
            valid < s.meters.size -> "有仪表暂无读数，保存时将标明缺失项。"
            else -> "监测已结束，可将本次读数与趋势一起保存。"
        })
    }

    fun reset() {
        val s = current.value
        if (s.saving || s.mode == Mode.LIVE) return
        traces.clear()
        accumulated = 0
        current.value = Dashboard(s.meters)
    }

    internal fun buildResult(): RecordEntity? {
        val s = current.value
        val valid = s.readings.count { it.value.value != null }
        if (s.mode != Mode.FINISHED || valid < 2) return null
        val channels = JSONArray()
        for (m in s.meters) {
            val c = s.readings.getValue(m)
            channels.put(JSONObject().put("meter", m.name).put("value", c.value ?: JSONObject.NULL)
                .put("hint", c.hint).put("curve", JSONArray(c.curve)))
        }
        val json = JSONObject().put("channels", channels).put("durationMs", s.elapsed)
        if (Meter.SOUND in s.meters) json.put("offset", offset)
        if (Meter.COMPASS in s.meters) json.put("declination", north ?: JSONObject.NULL)
        return RecordEntity(type = "MONITOR", value = valid.toDouble(), unit = "项", extra = json.toString(),
            createdAt = endTime, note = s.meters.joinToString(" · ") { it.title })
    }

    fun save() {
        if (current.value.saving || current.value.saved) return
        val result = buildResult() ?: return
        current.update { it.copy(saving = true) }
        viewModelScope.launch {
            val ok = try {
                LiangApp.instance.records.insert(result)
                true
            } catch (_: android.database.SQLException) { false }
            current.update { it.copy(saving = false, saved = ok,
                message = if (ok) "已保存，可在记录中查看本次趋势。" else "保存失败，请重试") }
        }
    }

    override fun onCleared() {
        tick?.cancel()
        capture.stop()
    }
}
