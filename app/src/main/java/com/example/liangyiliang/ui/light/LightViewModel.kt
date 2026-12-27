package com.example.liangyiliang.ui.light

import android.app.Application
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.lifecycle.AndroidViewModel
import com.example.liangyiliang.R
import com.example.liangyiliang.sensor.SensorHub
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LightViewModel(application: Application) : AndroidViewModel(application) {

    data class UiState(
        val lux: Float = 0f,
        val ratingLabel: String = "",
        val hint: String = "",
        val level: Int = 0,
        val ready: Boolean = false
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val hub = SensorHub(application)

    private val ratings = intArrayOf(
        R.string.light_rating_dark,
        R.string.light_rating_dim,
        R.string.light_rating_normal,
        R.string.light_rating_reading,
        R.string.light_rating_bright,
        R.string.light_rating_harsh
    )

    private val hints = intArrayOf(
        R.string.light_hint_dark,
        R.string.light_hint_dim,
        R.string.light_hint_normal,
        R.string.light_hint_reading,
        R.string.light_hint_bright,
        R.string.light_hint_harsh
    )

    private val listener = object : SensorHub.Listener {
        override fun onSensor(type: Int, values: FloatArray, timestampNanos: Long) {
            if (type != Sensor.TYPE_LIGHT) return
            val lux = values.firstOrNull() ?: return
            if (!lux.isFinite() || lux < 0f) return

            val level = levelOf(lux)
            val context = getApplication<Application>()
            _state.value = UiState(
                lux = lux,
                ratingLabel = context.getString(ratings[level]),
                hint = context.getString(hints[level]),
                level = level,
                ready = true
            )
        }
    }

    private fun levelOf(lux: Float): Int = when {
        lux < 10f -> 0
        lux < 50f -> 1
        lux < 150f -> 2
        lux < 400f -> 3
        lux < 1000f -> 4
        else -> 5
    }

    fun start(): Boolean {
        hub.start(listener, intArrayOf(Sensor.TYPE_LIGHT), SensorManager.SENSOR_DELAY_UI)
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
}
