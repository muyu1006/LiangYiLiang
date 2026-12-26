package com.example.liangyiliang.ui.env

import android.app.Application
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.R
import com.example.liangyiliang.audio.AudioEngine
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.domain.SoundLevel
import com.example.liangyiliang.sensor.SensorHub
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 自习环境检测：30 秒内同时统计噪声与照度的平均值、波动（标准差），
 * 按经验阈值给出 0–100 的综合评分。缺少某一类传感器时自动降级为单维度评分。
 */
class EnvCheckViewModel(app: Application) : AndroidViewModel(app) {

    enum class Phase { IDLE, RUNNING, DONE, EMPTY }

    data class Report(
        val hasAudio: Boolean,
        val hasLight: Boolean,
        val avgDb: Float?,
        val dbSpread: Float?,
        val avgLux: Float?,
        val luxSpread: Float?,
        val noiseLabel: String?,
        val lightLabel: String?,
        val score: Int,
        val gradeLabel: String
    )

    data class UiState(
        val phase: Phase = Phase.IDLE,
        val remainSec: Int = DURATION_SEC,
        val progress: Float = 0f,
        val curDb: Float? = null,
        val curLux: Float? = null,
        val audioOn: Boolean = false,
        val lightOn: Boolean = false,
        val report: Report? = null,
        val message: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val hub = SensorHub(app)
    private val engine = AudioEngine(listener = object : AudioEngine.Listener {
        override fun onFrame(dbfs: Float, rms: Float, samples: ShortArray, count: Int) {
            if (running) onDb(SoundLevel.relativeDb(dbfs, offset))
        }
    })

    @Volatile
    private var offset = 94

    @Volatile
    private var running = false
    private var timerJob: Job? = null
    private var audioAllowed = false

    private var dbSum = 0.0
    private var dbSq = 0.0
    private var dbN = 0
    private var luxSum = 0.0
    private var luxSq = 0.0
    private var luxN = 0

    private val lightListener = object : SensorHub.Listener {
        override fun onSensor(type: Int, values: FloatArray, timestampNanos: Long) {
            if (running && type == Sensor.TYPE_LIGHT && values.isNotEmpty()) {
                onLux(values[0])
            }
        }
    }

    init {
        viewModelScope.launch {
            LiangApp.instance.prefs.dbOffset.collect { offset = it }
        }
    }

    fun hasLightSensor(): Boolean = hub.has(Sensor.TYPE_LIGHT)

    fun start(audioAllowed: Boolean) {
        timerJob?.cancel()
        resetAccum()
        this.audioAllowed = audioAllowed

        val audioOn = audioAllowed && engine.start()
        val lightOn = hub.has(Sensor.TYPE_LIGHT).also { available ->
            if (available) {
                hub.start(lightListener, intArrayOf(Sensor.TYPE_LIGHT), SensorManager.SENSOR_DELAY_UI)
            }
        }

        if (!audioOn && !lightOn) {
            running = false
            engine.stop()
            hub.stop()
            _state.value = UiState(phase = Phase.EMPTY, message = appString(R.string.env_no_data))
            return
        }

        running = true
        _state.value = UiState(
            phase = Phase.RUNNING,
            audioOn = audioOn,
            lightOn = lightOn,
            remainSec = DURATION_SEC
        )

        timerJob = viewModelScope.launch {
            val startMs = SystemClock.elapsedRealtime()
            while (running) {
                delay(TICK_MS)
                val elapsedSec = (SystemClock.elapsedRealtime() - startMs) / 1000f
                if (elapsedSec >= DURATION_SEC) {
                    finish()
                    break
                }
                _state.value = _state.value.copy(
                    progress = (elapsedSec / DURATION_SEC).coerceIn(0f, 1f),
                    remainSec = (DURATION_SEC - elapsedSec).let { kotlin.math.ceil(it).toInt() }
                )
            }
        }
    }

    /** 页面离开时中止采集，避免占用麦克风与传感器。 */
    fun abort() {
        if (running) {
            running = false
            timerJob?.cancel()
            engine.stop()
            hub.stop()
        }
        _state.value = UiState()
    }

    fun consumeEmpty() {
        if (_state.value.phase == Phase.EMPTY) _state.value = UiState()
    }

    private fun onDb(db: Float) {
        dbSum += db.toDouble()
        dbSq += db.toDouble() * db
        dbN++
        _state.value = _state.value.copy(curDb = db)
    }

    private fun onLux(lux: Float) {
        if (lux < 0f) return
        luxSum += lux.toDouble()
        luxSq += lux.toDouble() * lux
        luxN++
        _state.value = _state.value.copy(curLux = lux)
    }

    private fun finish() {
        if (!running) return
        running = false
        timerJob?.cancel()
        engine.stop()
        hub.stop()

        val avgDb = mean(dbSum, dbN)
        val sdDb = standardDeviation(dbSum, dbSq, dbN)
        val avgLux = mean(luxSum, luxN)
        val sdLux = standardDeviation(luxSum, luxSq, luxN)

        if (avgDb == null && avgLux == null) {
            _state.value = UiState(phase = Phase.EMPTY, message = appString(R.string.env_no_data))
            return
        }

        val score = computeScore(avgDb, sdDb, avgLux, sdLux)
        val report = Report(
            hasAudio = avgDb != null,
            hasLight = avgLux != null,
            avgDb = avgDb?.toFloat(),
            dbSpread = sdDb?.toFloat(),
            avgLux = avgLux?.toFloat(),
            luxSpread = sdLux?.toFloat(),
            noiseLabel = avgDb?.let { noiseLabel(it.toFloat()) },
            lightLabel = avgLux?.let { lightLabel(it.toFloat()) },
            score = score,
            gradeLabel = gradeLabel(score)
        )

        _state.value = UiState(
            phase = Phase.DONE,
            progress = 1f,
            remainSec = 0,
            audioOn = report.hasAudio,
            lightOn = report.hasLight,
            report = report
        )
    }

    private fun computeScore(
        avgDb: Double?,
        sdDb: Double?,
        avgLux: Double?,
        sdLux: Double?
    ): Int {
        val noiseMean = avgDb?.let { db ->
            (100f - max(0f, db.toFloat() - IDEAL_DB) * 2.4f).coerceIn(0f, 100f)
        }
        val lightMean = avgLux?.let { lux -> lightScore(lux.toFloat()) }
        val noiseStable = sdDb?.let { sd ->
            (100f - max(0f, sd.toFloat() - DB_STABLE_SD) * 12f).coerceIn(0f, 100f)
        }
        val lightStable = sdLux?.let { sd ->
            (100f - max(0f, sd.toFloat() - LUX_STABLE_SD) * 0.12f).coerceIn(0f, 100f)
        }

        val score = when {
            noiseMean != null && lightMean != null -> {
                val stable = 0.5f * (noiseStable ?: 100f) + 0.5f * (lightStable ?: 100f)
                0.42f * noiseMean + 0.38f * lightMean + 0.20f * stable
            }
            noiseMean != null -> 0.7f * noiseMean + 0.3f * (noiseStable ?: 100f)
            lightMean != null -> 0.7f * lightMean + 0.3f * (lightStable ?: 100f)
            else -> 0f
        }
        return score.roundToInt().coerceIn(0, 100)
    }

    private fun lightScore(lux: Float): Float = when {
        lux in IDEAL_LUX_MIN..IDEAL_LUX_MAX -> 100f
        lux < IDEAL_LUX_MIN -> (lux / IDEAL_LUX_MIN * 100f).coerceIn(0f, 100f)
        else -> (100f - (lux - IDEAL_LUX_MAX) / 500f * 25f).coerceIn(45f, 100f)
    }

    private fun noiseLabel(db: Float): String = appString(
        when {
            db < 40f -> R.string.env_noise_quiet
            db < 55f -> R.string.env_noise_moderate
            db < 70f -> R.string.env_noise_noisy
            else -> R.string.env_noise_loud
        }
    )

    private fun lightLabel(lux: Float): String = appString(
        when {
            lux < 150f -> R.string.env_light_dark
            lux < 300f -> R.string.env_light_dim
            lux <= 700f -> R.string.env_light_good
            else -> R.string.env_light_strong
        }
    )

    private fun gradeLabel(score: Int): String = appString(
        when {
            score >= 85 -> R.string.env_grade_excellent
            score >= 70 -> R.string.env_grade_good
            score >= 55 -> R.string.env_grade_fair
            else -> R.string.env_grade_poor
        }
    )

    fun buildEntity(place: String): RecordEntity? {
        val report = _state.value.report ?: return null
        val extra = JSONObject().apply {
            put("durationSec", DURATION_SEC)
            put("hasAudio", report.hasAudio)
            put("hasLight", report.hasLight)
            put("place", place)
            report.avgDb?.let { put("avgDb", it.toDouble()) }
            report.dbSpread?.let { put("dbSpread", it.toDouble()) }
            report.avgLux?.let { put("avgLux", it.toDouble()) }
            report.luxSpread?.let { put("luxSpread", it.toDouble()) }
            report.noiseLabel?.let { put("noiseLabel", it) }
            report.lightLabel?.let { put("lightLabel", it) }
            put("gradeLabel", report.gradeLabel)
        }
        return RecordEntity(
            type = RecordType.ENV.key,
            value = report.score.toDouble(),
            unit = RecordType.ENV.unit,
            extra = extra.toString(),
            note = place
        )
    }

    private fun resetAccum() {
        dbSum = 0.0; dbSq = 0.0; dbN = 0
        luxSum = 0.0; luxSq = 0.0; luxN = 0
    }

    private fun mean(sum: Double, n: Int): Double? = if (n > 0) sum / n else null

    private fun standardDeviation(sum: Double, sq: Double, n: Int): Double? {
        if (n <= 1) return null
        val m = sum / n
        val variance = (sq / n - m * m).coerceAtLeast(0.0)
        return sqrt(variance)
    }

    private fun appString(res: Int): String = getApplication<Application>().getString(res)

    override fun onCleared() {
        abort()
        super.onCleared()
    }

    companion object {
        const val DURATION_SEC = 30
        private const val TICK_MS = 200L
        private const val IDEAL_DB = 35f
        private const val DB_STABLE_SD = 4f
        private const val LUX_STABLE_SD = 40f
        private const val IDEAL_LUX_MIN = 300f
        private const val IDEAL_LUX_MAX = 500f
    }
}
