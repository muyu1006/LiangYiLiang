package com.example.liangyiliang.ui.decibel

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.audio.AudioEngine
import com.example.liangyiliang.sensor.MeasurementSession
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.domain.SoundLevel
import com.example.liangyiliang.domain.SoundSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * 分贝仪：音频采集在独立线程，界面只消费状态。
 */
class DecibelViewModel(application: Application) : AndroidViewModel(application) {

    data class UiState(
        val running: Boolean = false,
        val failed: Boolean = false,
        val hasSample: Boolean = false,
        val db: Float = SoundLevel.DISPLAY_MIN,
        val peak: Float = SoundLevel.DISPLAY_MIN,
        val max: Float = SoundLevel.DISPLAY_MIN,
        val min: Float = SoundLevel.DISPLAY_MAX,
        val avg: Float = SoundLevel.DISPLAY_MIN,
        val grade: SoundLevel.Grade = SoundLevel.Grade.VERY_QUIET,
        val history: FloatArray = FloatArray(HISTORY_SIZE),
        val head: Int = 0,
        val finished: Boolean = false,
        val durationSec: Int = 0,
        val threshold: Int = 70,
        val elapsed: Double = 0.0,
        val overSec: Double = 0.0,
        val leq: Double? = null,
        val curve: List<Double> = emptyList(),
        val offset: Int = 94
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val history = FloatArray(HISTORY_SIZE)
    private var head = 0
    private var session = SoundSession(rate = AudioEngine.SAMPLE_RATE)
    private var offset: Int? = null

    private val engine = MeasurementSession(application, listener = object : AudioEngine.Listener {
        override fun onFrame(dbfs: Float, rms: Float, samples: ShortArray, count: Int) {
            handleFrame(dbfs, count)
        }

        override fun onFailure() {
            if (_state.value.running) _state.value = _state.value.copy(running = false, failed = true)
        }
    })

    init {
        viewModelScope.launch {
            LiangApp.instance.prefs.dbOffset.collect { value ->
                synchronized(this@DecibelViewModel) {
                    if (offset != value) {
                        offset = value
                        reset()
                    }
                }
            }
        }
    }

    fun start(): Boolean {
        if (_state.value.running || _state.value.finished) return true
        _state.value = _state.value.copy(running = true, failed = false)
        if (engine.start()) return true
        _state.value = _state.value.copy(running = false, failed = true)
        return false
    }

    fun pause() {
        engine.stop()
        _state.value = _state.value.copy(running = false)
    }

    fun finish() {
        pause()
        if (_state.value.hasSample) {
            _state.value = _state.value.copy(finished = true, curve = session.finalCurve())
        }
    }

    fun restart(seconds: Int = session.durationSec, threshold: Int = session.threshold): Boolean {
        pause()
        session = SoundSession(seconds, threshold, AudioEngine.SAMPLE_RATE)
        clear()
        return start()
    }

    @Synchronized
    fun reset() {
        session = SoundSession(session.durationSec, session.threshold, AudioEngine.SAMPLE_RATE)
        clear()
    }

    private fun clear() {
        head = 0
        history.fill(0f)
        val previous = _state.value
        _state.value = UiState(running = previous.running, failed = previous.failed,
            durationSec = session.durationSec, threshold = session.threshold, offset = offset ?: previous.offset)
    }

    @Synchronized
    private fun handleFrame(dbfs: Float, count: Int) {
        if (!_state.value.running) return
        val calibrationOffset = offset ?: return
        val db = SoundLevel.relativeDb(dbfs, calibrationOffset)
        if (!session.add(db, count, SystemClock.elapsedRealtime())) return
        val stats = session.stats
        history[head] = SoundLevel.normalize(db)
        head = (head + 1) % HISTORY_SIZE

        _state.value = UiState(
            running = !session.complete,
            finished = session.complete,
            elapsed = session.elapsed,
            threshold = session.threshold,
            durationSec = session.durationSec,
            overSec = session.overSec,
            leq = session.leq,
            curve = if (session.complete) session.finalCurve() else session.curve,
            hasSample = true,
            db = db,
            peak = stats.peak,
            max = stats.max,
            min = stats.min,
            avg = stats.average ?: return,
            grade = SoundLevel.grade(db),
            history = history.copyOf(),
            head = head,
            offset = calibrationOffset
        )
        // AudioEngine 在采集线程持有回调锁。回到主线程停止，不在锁内等待采集线程。
        if (session.complete) {
            val completed = session
            viewModelScope.launch {
                if (session === completed) engine.stop()
            }
        }
    }

    fun snapshot(): RecordEntity? {
        val s = _state.value
        if (!s.hasSample) return null
        val extra = JSONObject()
            .put("peak", s.peak.toDouble())
            .put("max", s.max.toDouble())
            .put("min", s.min.toDouble())
            .put("avg", s.avg.toDouble())
            .put("offset", s.offset)
            .put("valueKind", if (s.finished) "leq" else "current")
            .put("durationSec", s.elapsed)
            .put("threshold", s.threshold)
            .put("overSec", s.overSec)
            .put("leq", s.leq)
            .put("curveDb", JSONArray(s.curve))
            .toString()
        return RecordEntity(
            type = RecordType.DECIBEL.key,
            value = if (s.finished) s.leq ?: return null else s.db.toDouble(),
            unit = RecordType.DECIBEL.unit,
            extra = extra
        )
    }

    override fun onCleared() {
        engine.stop()
        super.onCleared()
    }

    companion object {
        const val HISTORY_SIZE = 240
    }
}
