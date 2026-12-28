package com.example.liangyiliang.ui.spectrum

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import com.example.liangyiliang.audio.AudioEngine
import com.example.liangyiliang.sensor.MeasurementSession
import com.example.liangyiliang.domain.SpectrumAnalyzer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 频谱：与分贝仪共用音频采集链路，但把 PCM 送入 1024 点 FFT。
 */
class SpectrumViewModel(application: Application) : AndroidViewModel(application) {

    data class UiState(
        val running: Boolean = false,
        val failed: Boolean = false,
        val bands: FloatArray = FloatArray(BAND_COUNT),
        val dominantHz: Float = 0f,
        val peaks: List<Float> = emptyList(),
        val logScale: Boolean = true,
        val resolutionHz: Float = 43f
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val analyzer = SpectrumAnalyzer(sampleRate = AudioEngine.SAMPLE_RATE)
    private var lastAnalyze = 0L

    @Volatile
    private var running = false

    private val engine = MeasurementSession(application, listener = object : AudioEngine.Listener {
        override fun onFrame(dbfs: Float, rms: Float, samples: ShortArray, count: Int) {
            if (!running) return
            analyzer.push(samples, count)
            val now = SystemClock.elapsedRealtime()
            if (now - lastAnalyze < 33L) return
            lastAnalyze = now
            val logScale = _state.value.logScale
            val frame = analyzer.analyze(logScale)
            val next = UiState(
                running = true,
                bands = frame.bands.copyOf(),
                dominantHz = frame.dominantHz,
                peaks = frame.peaks,
                logScale = logScale,
                resolutionHz = analyzer.resolutionHz
            )
            _state.update { if (it.logScale == logScale) next else it }
        }

        override fun onFailure() {
            pause()
            _state.value = _state.value.copy(failed = true, running = false)
        }
    })

    fun start(): Boolean {
        if (running) return true
        return if (engine.start()) {
            _state.value = _state.value.copy(running = true, failed = false)
            running = true
            true
        } else {
            _state.value = _state.value.copy(failed = true, running = false)
            false
        }
    }

    fun pause() {
        engine.stop()
        running = false
        analyzer.reset()
        _state.value = _state.value.copy(running = false, bands = FloatArray(BAND_COUNT), dominantHz = 0f, peaks = emptyList())
    }

    fun toggleScale() {
        _state.update { it.copy(logScale = !it.logScale) }
    }

    override fun onCleared() {
        engine.stop()
        super.onCleared()
    }

    companion object {
        const val BAND_COUNT = 32
    }
}
