package com.example.liangyiliang.game

import kotlin.math.abs
import kotlin.math.sign

/** 倒计时期间只使用最后一段稳定的样本，避免把拿起手机的动作当成零点。 */
internal class TiltControl {
    var originX = 0f
        private set
    var originY = 0f
        private set
    private var since = 0L
    private var last = 0L
    private var count = 0
    private var meanX = 0f
    private var meanY = 0f

    fun reset() {
        count = 0
        last = 0L
    }

    fun sample(x: Float, y: Float, nanos: Long) {
        if (!x.isFinite() || !y.isFinite() || abs(x) > 60f || abs(y) > 60f) {
            reset()
            return
        }
        if (count == 0 || nanos - last > 250_000_000L || abs(x - meanX) > 2f || abs(y - meanY) > 2f) {
            since = nanos
            count = 0
        }
        count++
        last = nanos
        meanX += (x - meanX) / count
        meanY += (y - meanY) / count
    }

    fun calibrate(now: Long): Boolean {
        if (count < 4 || last - since < 300_000_000L || now - last > 300_000_000L) return false
        originX = meanX
        originY = meanY
        return true
    }

    fun response(delta: Float, sensitivity: Int): Float =
        (delta.sign * (abs(delta) - 1.2f).coerceAtLeast(0f) * sensitivity / 100f).coerceIn(-42f, 42f)
}
