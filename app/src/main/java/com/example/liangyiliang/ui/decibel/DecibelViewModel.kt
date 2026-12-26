package com.example.liangyiliang.ui.decibel

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.audio.AudioEngine
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.domain.SoundLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.max

/**
 * 分贝仪：音频采集在独立线程，界面只消费状态。
 */
class DecibelViewModel(application: Application) : AndroidViewModel(application) {

    data class UiState(
        val running: Boolean = false,
        val hasSample: Boolean = false,
        val db: Float = SoundLevel.DISPLAY_MIN,
        val peak: Float = SoundLevel.DISPLAY_MIN,
        val max: Float = SoundLevel.DISPLAY_MIN,
        val min: Float = SoundLevel.DISPLAY_MAX,
        val avg: Float = SoundLevel.DISPLAY_MIN,
        val grade: SoundLevel.Grade = SoundLevel.Grade.VERY_QUIET,
        val history: FloatArray = FloatArray(HISTORY_SIZE),
        val head: Int = 0,
        val offset: Int = 94
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val history = FloatArray(HISTORY_SIZE)
    private var head = 0
    private var sum = 0.0
    private var count = 0
    private var maxDb = Float.NEGATIVE_INFINITY
    private var minDb = Float.POSITIVE_INFINITY
    private var peakDb = Float.NEGATIVE_INFINITY
    private var peakAt = 0L

    @Volatile
    private var offset = 94

    @Volatile
    private var running = false

    private val engine = AudioEngine(listener = object : AudioEngine.Listener {
        override fun onFrame(dbfs: Float, rms: Float, samples: ShortArray, count: Int) {
            handleFrame(dbfs)
        }
    })

    init {
        viewModelScope.launch {
            LiangApp.instance.prefs.dbOffset.collect { value ->
                offset = value
                _state.value = _state.value.copy(offset = value)
            }
        }
    }

    fun start(): Boolean {
        if (running) return true
        return if (engine.start()) {
            running = true
            _state.value = _state.value.copy(running = true, offset = offset)
            true
        } else {
            false
        }
    }

    fun pause() {
        engine.stop()
        running = false
        _state.value = _state.value.copy(running = false)
    }

    fun reset() {
        head = 0
        sum = 0.0
        count = 0
        maxDb = Float.NEGATIVE_INFINITY
        minDb = Float.POSITIVE_INFINITY
        peakDb = Float.NEGATIVE_INFINITY
        history.fill(0f)
        _state.value = _state.value.copy(
            db = SoundLevel.DISPLAY_MIN,
            peak = SoundLevel.DISPLAY_MIN,
            max = SoundLevel.DISPLAY_MIN,
            min = SoundLevel.DISPLAY_MAX,
            avg = SoundLevel.DISPLAY_MIN,
            head = 0,
            hasSample = false
        )
    }

    private fun handleFrame(dbfs: Float) {
        if (!running) return
        val calibrationOffset = offset
        val db = SoundLevel.relativeDb(dbfs, calibrationOffset)
        val now = SystemClock.elapsedRealtime()

        if (db > maxDb) maxDb = db
        if (db < minDb) minDb = db
        sum += db.toDouble()
        count++

        if (db >= peakDb) {
            peakDb = db
            peakAt = now
        } else if (now - peakAt > PEAK_HOLD_MS) {
            peakDb = max(db, peakDb - 1.1f)
        }

        history[head] = SoundLevel.normalize(db)
        head = (head + 1) % HISTORY_SIZE

        _state.value = UiState(
            running = true,
            hasSample = true,
            db = db,
            peak = peakDb,
            max = maxDb,
            min = minDb,
            avg = (sum / count).toFloat(),
            grade = SoundLevel.grade(db),
            history = history,
            head = head,
            offset = calibrationOffset
        )
    }

    fun snapshot(): RecordEntity {
        val s = _state.value
        val extra = JSONObject()
            .put("peak", s.peak.toDouble())
            .put("max", s.max.toDouble())
            .put("min", s.min.toDouble())
            .put("avg", s.avg.toDouble())
            .put("offset", s.offset)
            .put("valueKind", "current")
            .toString()
        return RecordEntity(
            type = RecordType.DECIBEL.key,
            value = s.db.toDouble(),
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
        private const val PEAK_HOLD_MS = 3000L
    }
}
