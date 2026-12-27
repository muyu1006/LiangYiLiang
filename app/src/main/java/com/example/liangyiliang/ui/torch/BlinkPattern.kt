package com.example.liangyiliang.ui.torch

internal data class Flash(val onMs: Long, val offMs: Long)

internal object BlinkPattern {
    fun custom(tenthsHz: Int): List<Flash> {
        require(tenthsHz in 5..20)
        val period = (10000 + tenthsHz / 2) / tenthsHz.toLong()
        return listOf(Flash(period / 2, period - period / 2))
    }

    // 点、划分别占 1、3 个单位。符号间隔 1，字母间隔 3，整组间隔 7。
    private const val UNIT_MS = 170L
    val sos = "...---...".mapIndexed { index, symbol ->
        val gap = when (index) {
            2, 5 -> 3
            8 -> 7
            else -> 1
        }
        Flash(if (symbol == '.') UNIT_MS else 3 * UNIT_MS, gap * UNIT_MS)
    }
}
