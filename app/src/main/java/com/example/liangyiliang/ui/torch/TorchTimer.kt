package com.example.liangyiliang.ui.torch

internal class TorchTimer {
    var seconds = 0
        private set
    private var deadline: Long? = null

    fun configure(duration: Int, now: Long, active: Boolean) {
        require(duration in 0..3600)
        seconds = duration
        clear()
        if (active) start(now)
    }

    fun start(now: Long) {
        if (seconds > 0 && deadline == null) deadline = now + seconds * 1000L
    }

    fun remainingMs(now: Long) = deadline?.let { (it - now).coerceAtLeast(0L) }
    fun clear() { deadline = null }
}
