package com.example.liangyiliang.domain

import com.example.liangyiliang.audio.Fft
import kotlin.math.abs
import kotlin.math.log10

/**
 * 频谱分析：1024 点加汉宁窗做 FFT，把频点合并为 32 个显示频段。
 * 采样率 44100 时频率分辨率约 43 赫兹。
 */
class SpectrumAnalyzer(
    private val sampleRate: Int = 44100,
    private val fftSize: Int = 1024,
    val bandCount: Int = 32
) {

    class Frame(
        val bands: FloatArray,
        val dominantHz: Float,
        val peaks: List<Float>
    )

    private val window = Fft.hannWindow(fftSize)
    private val re = FloatArray(fftSize)
    private val im = FloatArray(fftSize)
    private val magnitude = FloatArray(fftSize / 2)
    private val ring = ShortArray(fftSize)
    private var writePos = 0
    private val smoothed = FloatArray(bandCount)
    private val rawDb = FloatArray(bandCount)
    private var floorDb = -85f
    private val linearEdges = FloatArray(bandCount + 1) { i -> MAX_HZ * i / bandCount }
    private val logEdges = FloatArray(bandCount + 1) { i ->
        (MIN_HZ.toDouble() * Math.pow((MAX_HZ / MIN_HZ).toDouble(), i.toDouble() / bandCount)).toFloat()
    }

    val resolutionHz: Float get() = sampleRate.toFloat() / fftSize

    fun push(samples: ShortArray, count: Int) {
        var pos = writePos
        for (i in 0 until count) {
            ring[pos] = samples[i]
            pos = (pos + 1) % fftSize
        }
        writePos = pos
    }

    fun analyze(logScale: Boolean): Frame {
        // 环形缓冲按时间顺序展开，并加窗
        var pos = writePos
        for (i in 0 until fftSize) {
            re[i] = ring[pos] / 32768f * window[i]
            im[i] = 0f
            pos = (pos + 1) % fftSize
        }

        Fft.transform(re, im)
        Fft.magnitudes(re, im, magnitude)

        val edges = if (logScale) logEdges else linearEdges
        var quietest = 0f
        for (band in 0 until bandCount) {
            var lo = hzToBin(edges[band])
            var hi = hzToBin(edges[band + 1])
            if (hi <= lo) hi = lo + 1
            lo = lo.coerceIn(0, magnitude.size - 1)
            hi = hi.coerceIn(lo + 1, magnitude.size)
            var maxValue = 0f
            for (bin in lo until hi) {
                if (magnitude[bin] > maxValue) maxValue = magnitude[bin]
            }
            rawDb[band] = 20f * log10(maxValue + 1e-7f)
            if (band == 0 || rawDb[band] < quietest) quietest = rawDb[band]
        }

        // 自适应本底：跟随环境噪声抬升或下降，保证不同机型都看得见波形起伏
        floorDb = if (quietest < floorDb) quietest else floorDb + 0.18f

        for (band in 0 until bandCount) {
            val normalized = ((rawDb[band] - floorDb) / 46f).coerceIn(0f, 1f)
            // 快起慢落，读数稳定不抖动
            smoothed[band] = if (normalized > smoothed[band]) normalized else smoothed[band] * 0.82f
        }

        val dominantBin = dominantBin()
        val dominantHz = dominantBin * resolutionHz
        return Frame(smoothed, dominantHz, topPeaks(dominantBin))
    }

    fun reset() {
        floorDb = -85f
        java.util.Arrays.fill(rawDb, 0f)
        java.util.Arrays.fill(smoothed, 0f)
        java.util.Arrays.fill(ring, 0)
        writePos = 0
    }

    private fun hzToBin(hz: Float): Int = (hz * fftSize / sampleRate).toInt()

    private fun dominantBin(): Int {
        var best = -1
        var bestValue = 0f
        val from = hzToBin(MIN_HZ).coerceAtLeast(1)
        val to = hzToBin(MAX_DETECT_HZ).coerceAtMost(magnitude.size - 1)
        for (bin in from..to) {
            if (magnitude[bin] > bestValue) {
                bestValue = magnitude[bin]
                best = bin
            }
        }
        val peakDb = 20f * log10(bestValue + 1e-7f)
        return if (best < 0 || peakDb < floorDb + 9f) 0 else best
    }

    private fun topPeaks(dominant: Int): List<Float> {
        if (dominant <= 0) return emptyList()
        val peaks = ArrayList<Float>(3)
        peaks.add(dominant * resolutionHz)
        for (order in 1..2) {
            var best = -1
            var bestValue = 0f
            val from = hzToBin(MIN_HZ).coerceAtLeast(1)
            val to = hzToBin(MAX_DETECT_HZ).coerceAtMost(magnitude.size - 1)
            for (bin in from..to) {
                if (peaks.any { abs(it - bin * resolutionHz) < 90f }) continue
                if (magnitude[bin] > bestValue) {
                    bestValue = magnitude[bin]
                    best = bin
                }
            }
            if (best > 0) peaks.add(best * resolutionHz) else break
        }
        return peaks
    }

    companion object {
        const val MIN_HZ = 40f
        const val MAX_HZ = 16000f
        private const val MAX_DETECT_HZ = 8000f
    }
}
