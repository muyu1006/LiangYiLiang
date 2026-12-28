package com.example.liangyiliang.domain

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class Scene(val label: String, val quiet: Int, val low: Int, val high: Int,
                 val weights: List<Int>) {
    STUDY("自习", 35, 300, 500, listOf(42, 38, 20)),
    SLEEP("睡眠", 30, 0, 5, listOf(45, 25, 30)),
    OFFICE("办公", 45, 300, 750, listOf(35, 45, 20)),
    CUSTOM("自定义", 35, 300, 500, listOf(40, 40, 20));

    val change get() = if (this == SLEEP) "突变" else "稳定性"
    val target get() = "噪声 ≤ $quiet dB　照度 $low–$high lx"
    val rule get() = "噪声每超 1 dB 扣 2.4 分。照度低于下限按比例计分，高于上限每 lx 扣 " +
        (if (this == SLEEP) "2 分。" else "0.05 分。") +
        (if (this == SLEEP) "相邻读数最大跳变超过 6 dB 或 8 lx，每超一单位扣 6 或 2 分。"
        else "标准差超过 4 dB 或 40 lx，每超一单位扣 12 或 0.12 分。") +
        "各项从 100 分起，最低 0 分。${change}取有效通道均分，缺项移除后按剩余权重加权。"
}

data class ScenePlan(val scene: Scene = Scene.STUDY, val seconds: Int = 30,
                     val weights: List<Int> = scene.weights) {
    init {
        require(seconds in 5..3600 && weights.size == 3 && weights.all { it in 0..100 })
        require(weights[0] + weights[1] > 0)
    }
    val audio get() = weights[0] > 0
    val light get() = weights[1] > 0

    fun evaluate(noise: Samples?, lightData: Samples?): Rating? {
        val db = noise?.takeIf { audio && it.count > 0 }
        val lux = lightData?.takeIf { light && it.count > 0 }
        if (db == null && lux == null) return null
        val sleep = scene == Scene.SLEEP
        fun points(excess: Double, factor: Double) = (100 - excess.coerceAtLeast(0.0) * factor).coerceIn(0.0, 100.0)
        val sound = db?.let { points(it.mean - scene.quiet, 2.4) }
        val illumination = lux?.let {
            if (it.mean < scene.low) 100 * it.mean / scene.low
            else points(it.mean - scene.high, if (sleep) 2.0 else 0.05)
        }
        val stability = listOfNotNull(
            db?.takeIf { it.count > 1 }?.let {
                if (sleep) points(it.jump - 6, 6.0) else points(it.spread - 4, 12.0)
            },
            lux?.takeIf { it.count > 1 }?.let {
                if (sleep) points(it.jump - 8, 2.0) else points(it.spread - 40, 0.12)
            }
        ).takeIf { it.isNotEmpty() && weights[2] > 0 }?.average()
        val scores = listOf(sound, illumination, stability)
        val effective = weights.mapIndexed { i, weight -> if (scores[i] == null) 0 else weight }
        val score = scores.indices.sumOf { (scores[it] ?: 0.0) * effective[it] } / effective.sum()
        val tips = buildList {
            if (sound != null && sound < 95) add("远离持续声源，关窗后在相同位置复测。")
            if (lux != null && lux.mean < scene.low) add("增加局部照明，避免手部遮挡光线。")
            if (lux != null && lux.mean > scene.high)
                add(if (sleep) "遮挡窗外光线，调暗指示灯。" else "调整灯具方向或拉上遮阳帘，减少直射光。")
            if (stability != null && stability < 85) add("留意间歇声响和光线变化，固定手机后延长检测。")
            if (isEmpty()) add("本次读数接近目标，可换一个时段再次比较。")
        }
        return Rating(score.roundToInt(), scores, effective, tips.joinToString("\n"))
    }
}

data class Rating(val score: Int, val parts: List<Double?>, val effective: List<Int>, val advice: String)

/** 在线方差与最大相邻跳变。趋势按成对抽取限制内存，统计仍使用全部样本。 */
class Samples {
    var count = 0
        private set
    var mean = 0.0
        private set
    private var sumSquares = 0.0
    val spread get() = if (count == 0) 0.0 else sqrt((sumSquares / count).coerceAtLeast(0.0))
    var jump = 0.0
        private set
    var last: Double? = null
        private set
    private var step = 1
    private val history = ArrayList<Double>(120)
    fun add(value: Double) {
        if (!value.isFinite()) return
        last?.let { jump = maxOf(jump, abs(value - it)) }
        last = value
        val diff = value - mean
        mean += diff / ++count
        sumSquares += diff * (value - mean)
        if ((count - 1) % step == 0) {
            if (history.size == 120) {
                for (i in 0 until 60) history[i] = history[2 * i]
                history.subList(60, 120).clear()
                step *= 2
            }
            history.add(value)
        }
    }

    fun curve(): List<Double> = history.toMutableList().apply {
        if (count > 0 && (count - 1) % step != 0) {
            if (size == 120) removeAt(lastIndex)
            add(requireNotNull(last))
        }
    }
}
