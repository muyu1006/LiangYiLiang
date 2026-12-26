package com.example.liangyiliang.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.Process
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * 音频采集：AudioRecord 取原始 PCM，采集线程按块回调。
 * 采样率 44100 赫兹、单声道、16 位；缓冲区取最小值的两倍，兼顾丢帧与延迟。
 */
class AudioEngine(
    private val sampleRate: Int = SAMPLE_RATE,
    private val blockSize: Int = BLOCK_SIZE,
    private val listener: Listener
) {

    interface Listener {
        /**
         * @param dbfs 未叠加校准偏移的相对电平，0 为满量程
         * @param rms  本块均方根
         * @param samples 复用的 PCM 缓冲区，回调返回后内容即失效，需要时请自行复制
         */
        fun onFrame(dbfs: Float, rms: Float, samples: ShortArray, count: Int)

        /** 非主动停止的采集中断，在主线程通知当前会话。 */
        fun onFailure()
    }

    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var active: AudioRecord? = null
    private var worker: Thread? = null
    private var generation = 0L

    // 三个页面均在主线程串行启动与停止。录音真正启动成功后才返回 true。
    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (synchronized(lock) { active != null }) return true
        val recorder = try {
            val minBuffer = AudioRecord.getMinBufferSize(
                sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuffer <= 0) return false
            AudioRecord(
                MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, minBuffer * 2
            )
        } catch (_: Exception) {
            return false
        }
        return try {
            check(recorder.state == AudioRecord.STATE_INITIALIZED)
            recorder.startRecording()
            check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            val session = ++generation
            synchronized(lock) { active = recorder }
            worker = Thread({ capture(recorder, session) }, "audio-capture").apply { start() }
            true
        } catch (_: Exception) {
            synchronized(lock) { active = null }
            close(recorder)
            false
        }
    }

    private fun capture(recorder: AudioRecord, session: Long) {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val buffer = ShortArray(blockSize)
            while (synchronized(lock) { active === recorder }) {
                val read = recorder.read(buffer, 0, blockSize)
                if (read <= 0) break
                val rms = rmsOf(buffer, read)
                synchronized(lock) {
                    if (active !== recorder) return
                    listener.onFrame(dbfsOf(rms), rms, buffer, read)
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("AudioEngine", "采集中断", e)
        } finally {
            val interrupted = synchronized(lock) {
                (active === recorder).also { if (it) active = null }
            }
            close(recorder)
            if (interrupted) main.post {
                if (generation == session) listener.onFailure()
            }
        }
    }

    private fun close(recorder: AudioRecord) {
        runCatching { recorder.stop() }
        recorder.release()
    }

    fun stop() {
        generation++
        // 先阻止后续回调，再解除阻塞读取。只有采集线程负责释放已移交的实例。
        synchronized(lock) {
            val recorder = active
            active = null
            runCatching { recorder?.stop() }
        }
        try {
            worker?.join(400)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        worker = null
    }

    companion object {
        const val SAMPLE_RATE = 44100
        const val BLOCK_SIZE = 1470 // 约 33 毫秒，三十帧每秒
        private const val FULL_SCALE = 32768.0

        fun rmsOf(samples: ShortArray, count: Int): Float {
            if (count <= 0) return 0f
            var sum = 0.0
            for (i in 0 until count) {
                val v = samples[i].toDouble()
                sum += v * v
            }
            return sqrt(sum / count).toFloat()
        }

        /** 均方根换算为相对满量程的分贝：20 * log10(rms / 满量程) */
        fun dbfsOf(rms: Float): Float {
            val value = max(rms.toDouble(), 1e-7)
            return (20.0 * log10(value / FULL_SCALE)).toFloat()
        }
    }
}
