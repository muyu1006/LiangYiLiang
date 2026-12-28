package com.example.liangyiliang.ui.env

import android.app.Application
import android.hardware.Sensor
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.audio.AudioEngine
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.domain.*
import com.example.liangyiliang.sensor.MeasurementSession
import com.example.liangyiliang.sensor.SensorHub
import com.example.liangyiliang.util.Format
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class EnvCheckViewModel(app: Application) : AndroidViewModel(app) {
    enum class Phase { IDLE, RUNNING, DONE, EMPTY }
    data class Result(
        val avgDb: Double?, val dbSpread: Double?, val dbJump: Double?,
        val avgLux: Double?, val luxSpread: Double?, val luxJump: Double?, val basis: String
    )
    data class UiState(
        val phase: Phase = Phase.IDLE, val remainSec: Int = 30, val progress: Float = 0f,
        val curDb: Float? = null, val curLux: Float? = null,
        val audioOn: Boolean = false, val lightOn: Boolean = false,
        val dbCurve: List<Double> = emptyList(), val luxCurve: List<Double> = emptyList(),
        val result: Result? = null, val report: Rating? = null, val saved: Boolean = false, val saving: Boolean = false
    )

    var plan = ScenePlan()
        private set
    private val current = MutableStateFlow(UiState())
    val state = current.asStateFlow()
    private var noise = Samples()
    private var light = Samples()
    private var timer: Job? = null
    @Volatile private var offset: Int? = null
    private val db = java.util.concurrent.atomic.AtomicReference<Float?>()
    private var lux: Float? = null
    private var finishedAt = 0L
    private var calibrated: Int? = null

    init {
        viewModelScope.launch { LiangApp.instance.prefs.dbOffset.collect { offset = it } }
    }

    private val capture = MeasurementSession(app, object : AudioEngine.Listener {
        override fun onFrame(dbfs: Float, rms: Float, samples: ShortArray, count: Int) {
            val shift = calibrated ?: offset ?: return
            if (rms > 0f) db.set(SoundLevel.relativeDb(dbfs, shift))
        }
        override fun onFailure() {
            db.set(null)
            noise = Samples()
            val s = current.value
            current.value = s.copy(audioOn = false, curDb = null, dbCurve = emptyList())
            if (!s.lightOn) finish()
        }
    })

    private val sensor = object : SensorHub.Listener {
        override fun onSensor(type: Int, values: FloatArray, timestampNanos: Long) {
            if (type == Sensor.TYPE_LIGHT && values[0] >= 0) lux = values[0]
        }
    }

    fun start(audioAllowed: Boolean, config: ScenePlan = plan) {
        if (current.value.phase == Phase.RUNNING || current.value.saving) return
        plan = config
        calibrated = offset
        noise = Samples()
        light = Samples()
        db.set(null)
        lux = null
        val types = if (plan.light) intArrayOf(Sensor.TYPE_LIGHT) else intArrayOf()
        val mic = capture.start(audioAllowed && plan.audio, sensor, types)
        val lamp = Sensor.TYPE_LIGHT in capture.types
        if (!mic && !lamp) {
            capture.stop()
            current.value = UiState(phase = Phase.EMPTY)
            return
        }
        current.value = UiState(Phase.RUNNING, plan.seconds, audioOn = mic, lightOn = lamp)
        val start = SystemClock.elapsedRealtime()
        val duration = plan.seconds * 1000L
        timer = viewModelScope.launch {
            var elapsed = 0L
            while (elapsed < duration) {
                delay(minOf(200L, duration - elapsed))
                elapsed = SystemClock.elapsedRealtime() - start
                // 按固定时钟读取最新值，让按变化上报的光照也按持续时间计入。
                val sound = db.getAndSet(null)
                val brightness = lux
                sound?.let { noise.add(it.toDouble()) }
                brightness?.let { light.add(it.toDouble()) }
                current.value = current.value.copy(
                    remainSec = ((duration - elapsed + 999) / 1000).toInt().coerceAtLeast(0),
                    progress = (elapsed.toFloat() / duration).coerceAtMost(1f),
                    curDb = sound, curLux = brightness, dbCurve = noise.curve(), luxCurve = light.curve())
            }
            finish()
        }
    }

    private fun release() {
        timer?.cancel()
        timer = null
        capture.stop()
    }

    fun abort() {
        release()
        if (!current.value.saving) current.value = UiState()
    }

    fun consumeEmpty() = abort()

    private fun finish() {
        release()
        finishedAt = System.currentTimeMillis()
        val rating = plan.evaluate(noise, light)
        val sound = noise.takeIf { it.count > 0 }
        val brightness = light.takeIf { it.count > 0 }
        val result = Result(sound?.mean, sound?.takeIf { it.count > 1 }?.spread, sound?.takeIf { it.count > 1 }?.jump,
            brightness?.mean, brightness?.takeIf { it.count > 1 }?.spread, brightness?.takeIf { it.count > 1 }?.jump,
            plan.scene.target + "\n" + plan.scene.rule)
        current.value = if (rating == null) UiState(Phase.EMPTY) else current.value.copy(
            phase = Phase.DONE, remainSec = 0, progress = 1f, audioOn = noise.count > 0,
            lightOn = light.count > 0, result = result, report = rating)
    }

    fun grade(score: Int) = getApplication<Application>().getString(EnvironmentGrade.forScore(score).label)

    fun breakdown(r: Rating): String {
        val names = listOf("噪声", "照度", plan.scene.change)
        return names.indices.joinToString("\n") { i ->
            val score = r.parts[i]
            val text = when {
                plan.weights[i] == 0 -> "未选择"
                score == null -> "无数据，未计分"
                else -> "${Format.one(score.toFloat())} 分　权重 ${r.effective[i]}/${r.effective.sum()}"
            }
            "${names[i]}　$text"
        }
    }

    fun buildEntity(place: String): RecordEntity? {
        val s = current.value
        val r = s.report ?: return null
        val data = s.result ?: return null
        val scene = plan.scene
        val extra = JSONObject().apply {
            put("scene", scene.label)
            put("durationSec", plan.seconds)
            put("hasAudio", s.audioOn)
            put("hasLight", s.lightOn)
            put("place", place)
            put("gradeLabel", grade(r.score))
            put("weights", JSONArray(plan.weights))
            put("effectiveWeights", JSONArray(r.effective))
            put("breakdown", breakdown(r))
            put("basis", data.basis)
            put("advice", r.advice)
            put("sampleIntervalMs", 200)
            r.parts.forEachIndexed { i, value ->
                if (value != null) put(listOf("noiseScore", "lightScore", "changeScore")[i], value)
            }
            if (s.audioOn) {
                put("offset", calibrated ?: offset)
                put("avgDb", data.avgDb)
                put("dbSpread", data.dbSpread)
                put("dbJump", data.dbJump)
                put("curveDb", JSONArray(s.dbCurve))
            }
            if (s.lightOn) {
                put("avgLux", data.avgLux)
                put("luxSpread", data.luxSpread)
                put("luxJump", data.luxJump)
                put("curveLux", JSONArray(s.luxCurve))
            }
        }
        return RecordEntity(type = "ENV", value = r.score.toDouble(), unit = "分",
            extra = extra.toString(), note = place, createdAt = finishedAt)
    }

    fun save(place: String) {
        if (current.value.saved || current.value.saving) return
        val row = buildEntity(place) ?: return
        current.value = current.value.copy(saving = true)
        viewModelScope.launch {
            val ok = try {
                LiangApp.instance.records.insert(row)
                true
            } catch (_: android.database.SQLException) { false }
            current.value = current.value.copy(saved = ok, saving = false)
            android.widget.Toast.makeText(getApplication(), if (ok) "环境报告已保存" else "保存失败，请重试",
                android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCleared() = release()
}
