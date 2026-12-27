package com.example.liangyiliang.ui.compass

import android.app.Application
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.R
import com.example.liangyiliang.domain.Attitude
import com.example.liangyiliang.sensor.SensorHub
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class CompassViewModel(application: Application) : AndroidViewModel(application) {

    data class UiState(
        val azimuth: Float = 0f,
        val direction: String = "",
        val field: Float = 0f,
        val declination: Float? = null,
        val warning: Boolean = false,
        val ready: Boolean = false
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val hub = SensorHub(application)
    private var accel: FloatArray? = null
    private var mag: FloatArray? = null
    private var smoothed = Float.NaN
    private var lastEmit = 0L

    @Volatile
    private var declination: Float? = null

    private val directionRes = intArrayOf(
        R.string.compass_n,
        R.string.compass_ne,
        R.string.compass_e,
        R.string.compass_se,
        R.string.compass_s,
        R.string.compass_sw,
        R.string.compass_w,
        R.string.compass_nw
    )

    private val listener = object : SensorHub.Listener {
        override fun onSensor(type: Int, values: FloatArray, timestampNanos: Long) {
            when (type) {
                Sensor.TYPE_ACCELEROMETER -> accel = values.copyInto(accel ?: FloatArray(3), endIndex = 3)
                Sensor.TYPE_MAGNETIC_FIELD -> mag = values.copyInto(mag ?: FloatArray(3), endIndex = 3)
                else -> return
            }
            val a = accel ?: return
            val m = mag ?: return

            val now = SystemClock.elapsedRealtime()
            if (now - lastEmit < 50L) return

            val heading = Attitude.headingDegrees(a, m)
            if (!heading.isFinite()) {
                _state.value = UiState(declination = declination, warning = true)
                return
            }
            smoothed = Attitude.smoothHeading(smoothed, heading, 0.16f)
            lastEmit = now

            val reference = declination
            val corrected = ((smoothed + (reference ?: 0f)) % 360f + 360f) % 360f
            val index = ((corrected / 45f).roundToInt()) % 8
            val field = Attitude.fieldStrength(m)

            _state.value = UiState(
                azimuth = corrected,
                direction = getApplication<Application>().getString(directionRes[index]),
                field = field,
                declination = reference,
                warning = field < 20f || field > 85f,
                ready = true
            )
        }
    }

    init {
        viewModelScope.launch {
            LiangApp.instance.prefs.configuredDeclination.collect { declination = it?.takeIf(Float::isFinite) }
        }
    }

    fun start(): Boolean {
        hub.start(
            listener,
            intArrayOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_MAGNETIC_FIELD),
            SensorManager.SENSOR_DELAY_GAME
        )
        return hub.registeredCount == 2
    }

    fun stop() {
        hub.stop()
        smoothed = Float.NaN
        accel = null
        mag = null
        _state.value = UiState(declination = declination)
    }

    override fun onCleared() {
        hub.stop()
        super.onCleared()
    }
}
