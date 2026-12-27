package com.example.liangyiliang.domain

import kotlin.math.abs
import kotlin.math.exp

internal object Bearing {
    fun normalize(angle: Float) = (angle % 360f + 360f) % 360f
    fun turn(from: Float, to: Float) = normalize(to - from + 180f) - 180f

    // 小幅抖动减速，大角度转动跟手。按最短弧插值，避免相反方向的向量相消。
    fun follow(previous: Float, heading: Float, elapsedMs: Long): Float {
        if (!previous.isFinite() || elapsedMs > 500) return normalize(heading)
        val delta = turn(previous, heading)
        val tau = if (abs(delta) > 15f) 75f else 210f
        return normalize(previous + delta * (1f - exp(-elapsedMs.coerceAtLeast(0) / tau)))
    }
}

internal class MagneticQuality {
    enum class Issue { WEAK, STRONG, LOW_ACCURACY, UNSTABLE }
    private var last: Issue? = null

    fun assess(field: Float, lowAccuracy: Boolean, valid: Boolean): Issue? {
        last = when {
            field < 20f || (last == Issue.WEAK && field < 23f) -> Issue.WEAK
            field > 85f || (last == Issue.STRONG && field > 80f) -> Issue.STRONG
            !valid -> Issue.UNSTABLE
            lowAccuracy -> Issue.LOW_ACCURACY
            else -> null
        }
        return last
    }
}
