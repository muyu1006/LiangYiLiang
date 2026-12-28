package com.example.liangyiliang.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.annotation.MainThread

/** 每种默认传感器只有一个底层监听，按最快订阅者的周期注册。事件与订阅均在主线程。 */
class SensorHub(context: Context) {
    interface Listener {
        fun onSensor(type: Int, values: FloatArray, timestampNanos: Long)
        fun onAccuracy(type: Int, accuracy: Int) {}
    }

    private val manager = context.applicationContext.getSystemService(SensorManager::class.java)
    private val registered = mutableSetOf<Int>()
    val registeredTypes: Set<Int> get() = registered.toSet()
    val registeredCount get() = registered.size
    fun sensorOf(type: Int): Sensor? = manager?.getDefaultSensor(type)
    fun has(type: Int) = sensorOf(type) != null
    fun isRegistered() = registered.isNotEmpty()

    @MainThread
    fun start(listener: Listener, types: IntArray, delayMicros: Int = SensorManager.SENSOR_DELAY_GAME) {
        stop()
        val mgr = manager ?: return
        val period = when (delayMicros) {
            SensorManager.SENSOR_DELAY_NORMAL -> 200_000
            SensorManager.SENSOR_DELAY_UI -> 66_667
            SensorManager.SENSOR_DELAY_GAME -> 20_000
            else -> delayMicros.coerceAtLeast(0)
        }
        for (type in types.distinct()) {
            val sensor = sensorOf(type) ?: continue
            val stream = streams[type] ?: Stream(mgr, sensor)
            if (stream.add(this, Request(listener, period))) {
                streams[type] = stream
                registered.add(type)
            }
        }
    }

    @MainThread
    fun stop() {
        for (type in registered) {
            val stream = streams[type] ?: continue
            stream.remove(this)
            if (stream.clients.isEmpty()) streams.remove(type)
        }
        registered.clear()
    }

    private class Request(val listener: Listener, val period: Int, var last: Long = 0)

    private class Stream(val manager: SensorManager, val sensor: Sensor) : SensorEventListener {
        val clients = linkedMapOf<SensorHub, Request>()
        private var recipients = emptyList<Request>()
        private var period: Int? = null
        private var lastChange: FloatArray? = null
        private var stamp = 0L

        private fun update(rate: Int): Boolean {
            if (period == rate) return true
            // 重复注册同一监听器并不能可靠地修改采样周期。保留订阅列表，
            // 先撤销旧注册，再按新频率注册。失败时回到此前可用的周期。
            val previous = period
            if (previous != null) manager.unregisterListener(this, sensor)
            fun register(interval: Int) = try {
                manager.registerListener(this, sensor, interval)
            } catch (_: RuntimeException) { false }
            period = when {
                register(rate) -> rate
                previous != null && register(previous) -> previous
                else -> null
            }
            return period != null
        }

        fun add(hub: SensorHub, request: Request): Boolean {
            if (!update(minOf(period ?: Int.MAX_VALUE, request.period))) return false
            clients[hub] = request
            recipients = clients.values.toList()
            // 光照等按变化上报的设备在读数不变时不会给后来加入的会话重发。
            lastChange?.let { values ->
                val time = stamp
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (clients[hub] === request && request.last == 0L) {
                        request.listener.onSensor(sensor.type, values, time)
                    }
                }
            }
            return true
        }

        fun remove(hub: SensorHub) {
            clients.remove(hub)
            recipients = clients.values.toList()
            if (clients.isEmpty()) manager.unregisterListener(this, sensor)
            else update(clients.values.minOf { it.period })
        }

        override fun onSensorChanged(event: SensorEvent) {
            val data = event.values
            if (data.isEmpty() || data.any { !it.isFinite() }) return
            if ((sensor.type == Sensor.TYPE_ACCELEROMETER || sensor.type == Sensor.TYPE_MAGNETIC_FIELD) &&
                data.size < 3) return
            val continuous = sensor.reportingMode == Sensor.REPORTING_MODE_CONTINUOUS
            if (!continuous) {
                lastChange = data.copyOf()
                stamp = event.timestamp
            }
            for (client in recipients) {
                if (continuous && client.period != period && client.last != 0L &&
                    event.timestamp - client.last < client.period * 1000L) continue
                client.last = event.timestamp
                client.listener.onSensor(sensor.type, data, event.timestamp)
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
            if (sensor != null) recipients.forEach { it.listener.onAccuracy(sensor.type, accuracy) }
        }
    }

    companion object {
        private val streams = mutableMapOf<Int, Stream>()
        internal val activeTypes get() = streams.keys.toSet()
        internal fun subscribers(type: Int) = streams[type]?.clients?.size ?: 0
    }
}
