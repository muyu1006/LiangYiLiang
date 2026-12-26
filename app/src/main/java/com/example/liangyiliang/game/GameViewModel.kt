package com.example.liangyiliang.game

import android.app.Application
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.lifecycle.AndroidViewModel
import com.example.liangyiliang.domain.Attitude
import com.example.liangyiliang.sensor.SensorHub
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class GameViewModel(application: Application) : AndroidViewModel(application) {

    data class Tilt(val x: Float = 0f, val y: Float = 0f, val available: Boolean = false)

    private val _tilt = MutableStateFlow(Tilt())
    val tilt: StateFlow<Tilt> = _tilt.asStateFlow()

    private val hub = SensorHub(application)
    private var smoothX = 0f
    private var smoothY = 0f

    private val listener = object : SensorHub.Listener {
        override fun onSensor(type: Int, values: FloatArray, timestampNanos: Long) {
            if (type != Sensor.TYPE_ACCELEROMETER) return
            val angle = Attitude.tiltDegrees(values)
            // 低通平滑，抑制手持抖动；保留足够响应速度
            smoothX = smoothX * 0.66f + angle[0] * 0.34f
            smoothY = smoothY * 0.66f + angle[1] * 0.34f
            _tilt.value = Tilt(smoothX, smoothY, true)
        }
    }

    fun startSensors() {
        if (hub.has(Sensor.TYPE_ACCELEROMETER)) {
            hub.start(listener, intArrayOf(Sensor.TYPE_ACCELEROMETER), SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun stopSensors() {
        hub.stop()
        smoothX = 0f
        smoothY = 0f
        _tilt.value = Tilt()
    }

    override fun onCleared() {
        hub.stop()
        super.onCleared()
    }
}
