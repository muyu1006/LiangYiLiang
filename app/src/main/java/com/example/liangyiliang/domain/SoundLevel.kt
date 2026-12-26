package com.example.liangyiliang.domain

/**
 * 声压级换算：以满量程为基准的相对分贝，再叠加用户校准偏移。
 * 手机麦克风没有绝对声压校准，因此界面标注为相对测量。
 */
object SoundLevel {

    const val DISPLAY_MIN = 20f
    const val DISPLAY_MAX = 110f

    enum class Grade(val label: String, val level: Int) {
        VERY_QUIET("极安静", 0),
        QUIET("安静", 1),
        NORMAL("一般", 2),
        LOUD("嘈杂", 3),
        VERY_LOUD("很吵", 4)
    }

    fun relativeDb(dbfs: Float, offset: Int): Float = dbfs + offset

    fun grade(db: Float): Grade = when {
        db < 35f -> Grade.VERY_QUIET
        db < 50f -> Grade.QUIET
        db < 65f -> Grade.NORMAL
        db < 80f -> Grade.LOUD
        else -> Grade.VERY_LOUD
    }

    /** 波形纵轴映射：20 至 110 分贝映射到 0 至 1 */
    fun normalize(db: Float): Float = ((db - DISPLAY_MIN) / (DISPLAY_MAX - DISPLAY_MIN)).coerceIn(0f, 1f)
}
