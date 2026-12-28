package com.example.liangyiliang.sensor

import android.content.Context
import android.hardware.SensorManager
import androidx.annotation.MainThread
import com.example.liangyiliang.audio.AudioEngine

/** 每个使用者持有一个会话。控制在主线程执行，PCM 在录音线程同步只读分发。 */
class MeasurementSession(context: Context, private val listener: AudioEngine.Listener? = null) {
    private val hub = SensorHub(context)
    val types get() = hub.registeredTypes

    @MainThread
    fun start(audio: Boolean = true, sensors: SensorHub.Listener? = null,
              requested: IntArray = intArrayOf(), intervalUs: Int = SensorManager.SENSOR_DELAY_UI): Boolean {
        if (sensors != null) hub.start(sensors, requested, intervalUs)
        if (!audio || listener == null) {
            SharedAudio.detach(this)
            return false
        }
        return SharedAudio.attach(this, listener)
    }

    @MainThread
    fun stop() {
        SharedAudio.detach(this)
        hub.stop()
    }

    internal object SharedAudio : AudioEngine.Listener {
        private val engine by lazy { AudioEngine(listener = this) }
        private val consumers = linkedMapOf<MeasurementSession, AudioEngine.Listener>()
        private val gate = Any()
        val count get() = synchronized(gate) { consumers.size }

        fun attach(owner: MeasurementSession, listener: AudioEngine.Listener): Boolean {
            if (count == 0 && !engine.start()) return false
            synchronized(gate) { consumers[owner] = listener }
            return true
        }

        fun detach(owner: MeasurementSession) {
            val last = synchronized(gate) { consumers.remove(owner) != null && consumers.isEmpty() }
            // 不在分发锁中等待采集线程退出。
            if (last) engine.stop()
        }

        override fun onFrame(dbfs: Float, rms: Float, samples: ShortArray, count: Int) {
            synchronized(gate) {
                for (consumer in consumers.values) consumer.onFrame(dbfs, rms, samples, count)
            }
        }

        override fun onFailure() {
            val failed = synchronized(gate) { consumers.values.toList().also { consumers.clear() } }
            failed.forEach { it.onFailure() }
        }
    }
}
