package com.example.liangyiliang.ui.spectrum

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import com.example.liangyiliang.audio.AudioEngine
import com.example.liangyiliang.domain.SpectrumAnalyzer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 频谱：与分贝仪共用音频采集链路，但把 PCM 送入 1024 点 FFT。
 */
class SpectrumViewModel(application: Application) : AndroidViewModel(application) {

    data class UiState(
        val running: Boolean = false,
        val bands: FloatArray = FloatArray(BAND_COUNT),
        val dominantHz: Float = 0f,
        val peaks: List<Float> = emptyList(),
        val logScale: Boolean = true,
        val resolutionHz: Float = 43f
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val analyzer = SpectrumAnalyzer(sampleRate = AudioEngine.SAMPLE_RATE)
    private var logScale = true
    private var lastAnalyze = 0L

    @Volatile
    private var running = false

    private val engine = AudioEngine(listener = object : AudioEngine.Listener {
        override fun onFrame(dbfs: Float, rms: Float, samples: ShortArray, count: Int) {
            if (!running) return
            analyzer.push(samples, count)
            val now = SystemClock.elapsedRealtime()
            if (now - lastAnalyze < 33L) return
            lastAnalyze = now
            val frame = analyzer.analyze(logScale)
            _state.value = UiState(
                running = true,
                bands = frame.bands.copyOf(),
                dominantHz = frame.dominantHz,
                peaks = frame.peaks,
                logScale = logScale,
                resolutionHz = analyzer.resolutionHz
            )
        }
    })

    fun start(): Boolean {
        if (running) return true
        return if (engine.start()) {
            running = true
            _state.value = _state.value.copy(running = true)
            true
        } else {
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
        logScale = !logScale
        _state.value = _state.value.copy(logScale = logScale)
    }

    override fun onCleared() {
        engine.stop()
        super.onCleared()
    }

    companion object {
        const val BAND_COUNT = 32
    }
}
