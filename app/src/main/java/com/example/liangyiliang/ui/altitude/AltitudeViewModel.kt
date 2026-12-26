package com.example.liangyiliang.ui.altitude

import android.app.Application
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.lifecycle.AndroidViewModel
import com.example.liangyiliang.sensor.SensorHub
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class AltitudeViewModel(application: Application) : AndroidViewModel(application) {
    data class Reading(val pressureHpa: Float, val altitudeMeters: Float)

    data class UiState(
        val available: Boolean,
        val registrationFailed: Boolean = false,
        val reading: Reading? = null,
        val reference: Reading? = null
    )

    private val hub = SensorHub(application)
    private val _state = MutableStateFlow(UiState(hub.has(Sensor.TYPE_PRESSURE)))
    val state = _state.asStateFlow()

    private val listener = object : SensorHub.Listener {
        override fun onSensor(type: Int, values: FloatArray, timestampNanos: Long) {
            if (type != Sensor.TYPE_PRESSURE) return
            val sample = values.firstOrNull() ?: return
            if (!sample.isFinite() || sample <= 0f) return

            val current = _state.value
            val previous = current.reading?.pressureHpa
            val pressure = if (previous == null) sample else previous * 0.8f + sample * 0.2f
            val altitude = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, pressure)
            _state.value = current.copy(reading = Reading(pressure, altitude))
        }
    }

    fun start() {
        if (!_state.value.available) return
        hub.start(listener, intArrayOf(Sensor.TYPE_PRESSURE), SensorManager.SENSOR_DELAY_NORMAL)
        _state.value = _state.value.copy(registrationFailed = !hub.isRegistered())
    }

    fun stop() {
        hub.stop()
        _state.value = _state.value.copy(reading = null)
    }

    fun setReference() {
        val current = _state.value
        val reading = current.reading ?: return
        _state.value = current.copy(reference = reading)
    }

    override fun onCleared() {
        hub.stop()
        super.onCleared()
    }
}
