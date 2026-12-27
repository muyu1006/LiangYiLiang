package com.example.liangyiliang.ui.level

import android.app.Application
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import com.example.liangyiliang.domain.Attitude
import com.example.liangyiliang.sensor.SensorHub
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

class LevelViewModel(application: Application) : AndroidViewModel(application) {

    data class UiState(
        val tiltX: Float = 0f,
        val tiltY: Float = 0f,
        val leveled: Boolean = false,
        val ready: Boolean = false
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val hub = SensorHub(application)
    private var smoothX = 0f
    private var smoothY = 0f
    private var lastEmit = 0L

    private val listener = object : SensorHub.Listener {
        override fun onSensor(type: Int, values: FloatArray, timestampNanos: Long) {
            if (type != Sensor.TYPE_ACCELEROMETER) return
            val tilt = Attitude.tiltDegrees(values)
            smoothX = if (_state.value.ready) smoothX * 0.72f + tilt[0] * 0.28f else tilt[0]
            smoothY = if (_state.value.ready) smoothY * 0.72f + tilt[1] * 0.28f else tilt[1]
            val now = SystemClock.elapsedRealtime()
            if (now - lastEmit < 40L) return
            lastEmit = now
            _state.value = UiState(
                tiltX = smoothX,
                tiltY = smoothY,
                leveled = abs(smoothX) < LEVEL_THRESHOLD && abs(smoothY) < LEVEL_THRESHOLD,
                ready = true
            )
        }
    }

    fun start(): Boolean {
        hub.start(listener, intArrayOf(Sensor.TYPE_ACCELEROMETER), SensorManager.SENSOR_DELAY_GAME)
        return hub.registeredCount == 1
    }

    fun stop() {
        hub.stop()
        _state.value = UiState()
    }

    override fun onCleared() {
        hub.stop()
        super.onCleared()
    }

    companion object {
        const val LEVEL_THRESHOLD = 1.0f
    }
}
