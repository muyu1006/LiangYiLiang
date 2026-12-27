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
import com.example.liangyiliang.domain.Bearing
import com.example.liangyiliang.domain.MagneticQuality
import com.example.liangyiliang.sensor.SensorHub
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal class CompassViewModel(application: Application) : AndroidViewModel(application) {
    data class UiState(
        val live: Float? = null,
        val locked: Float? = null,
        val target: Float? = null,
        val field: Float? = null,
        val declination: Float? = null,
        val warning: MagneticQuality.Issue? = null,
        val curve: List<Double> = emptyList()
    ) {
        val azimuth get() = locked ?: live
        val deviation get() = target?.let { to -> azimuth?.let { Bearing.turn(it, to) } }
    }

    private val current = MutableStateFlow(UiState())
    val state = current.asStateFlow()
    private val hub = SensorHub(application)
    private var accel: FloatArray? = null
    private var mag: FloatArray? = null
    private var smoothed = Float.NaN
    private var lastEmit = 0L
    private var lastPoint = 0L
    private var lowAccuracy = false
    private var quality = MagneticQuality()

    private val directions = intArrayOf(
        R.string.compass_n, R.string.compass_ne, R.string.compass_e, R.string.compass_se,
        R.string.compass_s, R.string.compass_sw, R.string.compass_w, R.string.compass_nw
    )

    fun direction(angle: Float) =
        getApplication<Application>().getString(directions[(angle / 45f).roundToInt() % 8])

    fun toggleLock() {
        val s = current.value
        current.value = s.copy(locked = if (s.locked == null) s.live else null)
    }

    fun target(angle: Float?) {
        current.value = current.value.copy(target = angle?.let(Bearing::normalize))
    }

    private val listener = object : SensorHub.Listener {
        override fun onAccuracy(type: Int, accuracy: Int) {
            if (type == Sensor.TYPE_MAGNETIC_FIELD) lowAccuracy = accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW
        }

        override fun onSensor(type: Int, values: FloatArray, timestampNanos: Long) {
            when (type) {
                Sensor.TYPE_ACCELEROMETER -> accel = values.copyInto(accel ?: FloatArray(3), endIndex = 3)
                Sensor.TYPE_MAGNETIC_FIELD -> mag = values.copyInto(mag ?: FloatArray(3), endIndex = 3)
                else -> return
            }
            val a = accel ?: return
            val m = mag ?: return
            val now = SystemClock.elapsedRealtime()
            val elapsed = now - lastEmit
            if (elapsed < 50L) return
            lastEmit = now
            val s = current.value
            val field = Attitude.fieldStrength(m)
            if (!field.isFinite()) return
            val curve = if (now - lastPoint >= 250L) {
                lastPoint = now
                s.curve.takeLast(79) + field.toDouble()
            } else s.curve
            val heading = Attitude.headingDegrees(a, m)
            smoothed = if (heading.isFinite()) Bearing.follow(smoothed, heading, elapsed) else Float.NaN
            current.value = s.copy(
                live = smoothed.takeIf(Float::isFinite)?.let { Bearing.normalize(it + (s.declination ?: 0f)) },
                field = field, curve = curve,
                warning = quality.assess(field, lowAccuracy, heading.isFinite())
            )
        }
    }

    init {
        viewModelScope.launch {
            LiangApp.instance.prefs.configuredDeclination.collect { value ->
                val s = current.value
                val reference = value?.takeIf(Float::isFinite)
                // 保留原来的物理方向，按新基准同步换算锁定值与标记。
                val shift = (reference ?: 0f) - (s.declination ?: 0f)
                fun adjust(angle: Float?) = angle?.let { Bearing.normalize(it + shift) }
                current.value = s.copy(declination = reference, live = adjust(s.live),
                    locked = adjust(s.locked), target = adjust(s.target))
            }
        }
    }

    fun start(): Boolean {
        hub.start(listener, intArrayOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_MAGNETIC_FIELD),
            SensorManager.SENSOR_DELAY_GAME)
        if (hub.registeredCount == 2) return true
        stop()
        return false
    }

    fun stop() {
        hub.stop()
        accel = null
        mag = null
        smoothed = Float.NaN
        lowAccuracy = false
        lastEmit = 0L
        lastPoint = 0L
        quality = MagneticQuality()
        current.value = current.value.copy(live = null, warning = null, field = null, curve = emptyList())
    }

    override fun onCleared() = stop()
}
