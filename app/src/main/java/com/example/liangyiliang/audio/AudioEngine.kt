package com.example.liangyiliang.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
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
    }

    @Volatile
    private var running = false
    private var thread: Thread? = null
    private var record: AudioRecord? = null

    val sampleRateHz: Int get() = sampleRate

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running) return true
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) return false

        val bufferBytes = minBuffer * 2
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferBytes
            )
        } catch (e: Exception) {
            return false
        }
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return false
        }

        record = recorder
        running = true
        thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val buffer = ShortArray(blockSize)
            try {
                recorder.startRecording()
                while (running) {
                    val read = recorder.read(buffer, 0, blockSize)
                    if (read <= 0) {
                        if (!running) break
                        continue
                    }
                    val rms = rmsOf(buffer, read)
                    listener.onFrame(dbfsOf(rms), rms, buffer, read)
                }
            } catch (e: Exception) {
                // 采集中断：交由界面提示，不在此处崩溃
            } finally {
                runCatching { recorder.stop() }
                recorder.release()
                if (record === recorder) record = null
            }
        }, "audio-capture").apply { start() }
        return true
    }

    fun stop() {
        running = false
        runCatching { record?.stop() }
        thread?.let { runCatching { it.join(400) } }
        thread = null
        record = null
    }

    fun isRunning(): Boolean = running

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
