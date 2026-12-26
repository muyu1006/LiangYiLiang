package com.example.liangyiliang.domain

/** 每个有效 PCM 块计一次。平均值为校准后 dB 的算术平均，不是 Leq。 */
internal class DecibelStats {
    private var sum = 0.0
    private var count = 0L
    private var peakAt = 0L
    val hasSample get() = count > 0
    val average get() = if (hasSample) (sum / count).toFloat() else null
    var min = 0f
        private set
    var max = 0f
        private set
    var peak = 0f
        private set

    fun add(db: Float, nowMs: Long): Boolean {
        if (!db.isFinite()) return false
        if (!hasSample || db < min) min = db
        if (!hasSample || db > max) max = db
        if (!hasSample || db >= peak) {
            peak = db
            peakAt = nowMs
        } else if (nowMs - peakAt > 3000L) {
            peak = maxOf(db, peak - 1.1f)
        }
        sum += db
        count++
        return true
    }
}
