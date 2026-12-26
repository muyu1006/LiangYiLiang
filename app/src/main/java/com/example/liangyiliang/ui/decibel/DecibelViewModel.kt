package com.example.liangyiliang.ui.decibel

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.audio.AudioEngine
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.domain.DecibelStats
import com.example.liangyiliang.domain.SoundLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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
        val offset: Int = 94
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val history = FloatArray(HISTORY_SIZE)
    private var head = 0
    private var stats = DecibelStats()
    private var offset: Int? = null

    private val engine = AudioEngine(listener = object : AudioEngine.Listener {
        override fun onFrame(dbfs: Float, rms: Float, samples: ShortArray, count: Int) {
            handleFrame(dbfs)
        }

        override fun onFailure() {
            _state.value = _state.value.copy(running = false, failed = true)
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
        if (_state.value.running) return true
        _state.value = _state.value.copy(running = true, failed = false)
        if (engine.start()) return true
        _state.value = _state.value.copy(running = false, failed = true)
        return false
    }

    fun pause() {
        engine.stop()
        _state.value = _state.value.copy(running = false)
    }

    @Synchronized
    fun reset() {
        head = 0
        stats = DecibelStats()
        history.fill(0f)
        val previous = _state.value
        _state.value = UiState(running = previous.running, failed = previous.failed, offset = offset ?: previous.offset)
    }

    @Synchronized
    private fun handleFrame(dbfs: Float) {
        val calibrationOffset = offset ?: return
        val db = SoundLevel.relativeDb(dbfs, calibrationOffset)
        if (!stats.add(db, SystemClock.elapsedRealtime())) return
        history[head] = SoundLevel.normalize(db)
        head = (head + 1) % HISTORY_SIZE

        _state.value = UiState(
            running = true,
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
    }
}
