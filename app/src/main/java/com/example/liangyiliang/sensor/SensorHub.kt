package com.example.liangyiliang.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/**
 * 传感器统一入口：集中注册与注销，避免生命周期泄漏。
 */
class SensorHub(context: Context) : SensorEventListener {

    interface Listener {
        fun onSensor(type: Int, values: FloatArray, timestampNanos: Long)
        fun onAccuracy(type: Int, accuracy: Int) {}
    }

    private val manager = context.applicationContext
        .getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private var listener: Listener? = null
    private val registered = ArrayList<Sensor>()

    fun sensorOf(type: Int): Sensor? = manager?.getDefaultSensor(type)

    fun has(type: Int): Boolean = sensorOf(type) != null

    val registeredCount: Int get() = registered.size

    fun isRegistered(): Boolean = registered.isNotEmpty()

    /**
     * 注册指定类型的传感器。缺失的类型直接跳过，不会抛异常。
     */
    fun start(listener: Listener, types: IntArray, delayMicros: Int = SensorManager.SENSOR_DELAY_GAME) {
        val mgr = manager ?: return
        stop()
        this.listener = listener
        for (type in types.distinct()) {
            val sensor = mgr.getDefaultSensor(type) ?: continue
            val success = try {
                mgr.registerListener(this, sensor, delayMicros)
            } catch (_: SecurityException) {
                false
            }
            if (success) {
                registered.add(sensor)
            }
        }
    }

    fun stop() {
        val mgr = manager
        if (mgr != null) {
            registered.forEach { mgr.unregisterListener(this, it) }
        }
        registered.clear()
        listener = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        val values = event.values
        if (values.isEmpty() || values.any { !it.isFinite() }) return
        if ((event.sensor.type == Sensor.TYPE_ACCELEROMETER || event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD)
            && values.size < 3) return
        listener?.onSensor(event.sensor.type, event.values, event.timestamp)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        sensor?.let { listener?.onAccuracy(it.type, accuracy) }
    }
}
