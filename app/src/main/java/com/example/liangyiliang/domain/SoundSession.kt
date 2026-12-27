package com.example.liangyiliang.domain

import kotlin.math.log10
import kotlin.math.pow

/** 用有效 PCM 样本数计时。暂停、等待权限和启动延迟不参与时长或能量平均。 */
internal class SoundSession(
    val durationSec: Int = 0,
    val threshold: Int = 70,
    private val rate: Int = 44100
) {
    init {
        require(durationSec in 0..3600 && threshold in 20..110 && rate > 0)
    }

    val stats = DecibelStats()
    private val limit = if (durationSec == 0) Long.MAX_VALUE else durationSec.toLong() * rate
    private var samples = 0L
    private var over = 0L
    private var energy = 0.0
    val elapsed get() = samples.toDouble() / rate
    val overSec get() = over.toDouble() / rate
    val leq get() = if (samples > 0) 10.0 * log10(energy / samples) else null
    val complete get() = samples >= limit

    // 初始每秒一个能量均值。达到上限后成对合并等长区间，保留整段测量。
    private val bins = ArrayList<Double>(120)
    private var width = rate.toLong()
    private var inBin = 0L
    private var binEnergy = 0.0
    var curve: List<Double> = emptyList()
        private set

    fun add(db: Float, count: Int, nowMs: Long): Boolean {
        if (complete || count <= 0 || !db.isFinite()) return false
        val power = 10.0.pow(db / 10.0)
        if (!power.isFinite() || power <= 0.0) return false
        stats.add(db, nowMs)
        var accepted = minOf(count.toLong(), limit - samples)
        samples += accepted
        if (db > threshold) over += accepted
        energy += power * accepted
        while (accepted > 0) {
            val used = minOf(accepted, width - inBin)
            binEnergy += used * power
            accepted -= used
            inBin += used
            if (inBin == width) {
                bins.add(binEnergy / width)
                if (bins.size == 120) {
                    repeat(60) { bins[it] = (bins[2 * it] + bins[2 * it + 1]) / 2 }
                    bins.subList(60, 120).clear()
                    width *= 2
                }
                curve = bins.map { 10.0 * log10(it) }
                inBin = 0L
                binEnergy = 0.0
            }
        }
        return true
    }

    fun finalCurve() = if (inBin > 0L) curve + 10.0 * log10(binEnergy / inBin) else curve
}
