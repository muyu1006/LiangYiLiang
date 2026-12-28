package com.example.liangyiliang.game

import kotlin.math.sqrt

/** 游戏模式：单人闯关 / 人机对战 / 双人同屏轮流。 */
enum class GameMode(val key: String, val label: String) {
    SOLO("solo", "单人闯关"),
    VS_AI("ai", "人机对战"),
    HOTSEAT("hotseat", "双人轮流");

    companion object {
        fun of(key: String?): GameMode =
            values().firstOrNull { it.key == key } ?: SOLO
    }
}

/** 人机难度：AI 的目标用时 = 关卡标准时间 × 系数。 */
enum class AiDifficulty(val key: String, val label: String, val factor: Float) {
    EASY("easy", "简单", 1.5f),
    NORMAL("normal", "普通", 1.0f),
    HARD("hard", "困难", 0.78f);

    companion object {
        fun of(key: String?): AiDifficulty =
            values().firstOrNull { it.key == key } ?: NORMAL
    }
}

/** 归一化矩形墙，坐标均为相对游戏区宽高的 0..1 比例。 */
data class Wall(val x: Float, val y: Float, val w: Float, val h: Float)

/** 终点洞。[rFactor] 为相对游戏区短边的半径比例。 */
data class Hole(val cx: Float, val cy: Float, val rFactor: Float = 0.052f)

/** 出生点（归一化）。 */
data class BallStart(val x: Float, val y: Float)

/** 致命陷阱黑洞：强吸附，球心进入捕获半径即失败。 */
data class BlackHole(
    val cx: Float,
    val cy: Float,
    val rFactor: Float = 0.062f,
    val pull: Float = 4.4f
)

/**
 * 周期性火焰喷射区（归一化矩形）。
 * 每个周期 [periodMs] 内前 [onMs] 毫秒处于喷火状态，[phaseMs] 为相位偏移。
 */
data class Flame(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val periodMs: Long = 2400L,
    val onMs: Long = 950L,
    val phaseMs: Long = 0L
)

/** 隐藏奖励金星：非必经，碰到即拾取并折算额外金币。 */
data class Reward(
    val cx: Float,
    val cy: Float,
    val rFactor: Float = 0.034f,
    val amount: Int = 40
)

/** 成对传送门：进入 A 从 B 出来（或反向），带短暂冷却防止来回弹跳。 */
data class Portal(
    val ax: Float,
    val ay: Float,
    val bx: Float,
    val by: Float,
    val rFactor: Float = 0.052f
)

data class GameLevel(
    val index: Int,
    val name: String,
    val parSec: Int,
    val parCollisions: Int,
    val start: BallStart,
    val hole: Hole,
    val walls: List<Wall>,
    val blackHoles: List<BlackHole> = emptyList(),
    val flames: List<Flame> = emptyList(),
    val rewards: List<Reward> = emptyList(),
    val portals: List<Portal> = emptyList(),
    val tip: String = ""
)

object GameLevels {

    val levels: List<GameLevel> = listOf(
        GameLevel(
            index = 0,
            name = "第一关 · 绕桩入门",
            parSec = 25,
            parCollisions = 8,
            start = BallStart(0.5f, 0.92f),
            hole = Hole(0.5f, 0.08f),
            walls = listOf(
                Wall(0.00f, 0.30f, 0.64f, 0.028f),
                Wall(0.36f, 0.52f, 0.64f, 0.028f),
                Wall(0.00f, 0.74f, 0.64f, 0.028f)
            ),
            rewards = listOf(Reward(0.86f, 0.41f, amount = 30)),
            tip = "先向右绕过墙，再向左折返，最后滚入发光的洞"
        ),
        GameLevel(
            index = 1,
            name = "第二关 · 折返走廊",
            parSec = 32,
            parCollisions = 12,
            start = BallStart(0.16f, 0.93f),
            hole = Hole(0.82f, 0.08f),
            walls = listOf(
                Wall(0.00f, 0.22f, 0.70f, 0.028f),
                Wall(0.30f, 0.40f, 0.70f, 0.028f),
                Wall(0.00f, 0.60f, 0.60f, 0.028f),
                Wall(0.42f, 0.78f, 0.58f, 0.028f),
                Wall(0.78f, 0.50f, 0.028f, 0.18f)
            ),
            rewards = listOf(Reward(0.13f, 0.50f, amount = 40)),
            tip = "连续折返，注意控制速度避免撞墙"
        ),
        GameLevel(
            index = 2,
            name = "第三关 · 迷宫冲刺",
            parSec = 45,
            parCollisions = 16,
            start = BallStart(0.5f, 0.94f),
            hole = Hole(0.5f, 0.07f),
            walls = listOf(
                Wall(0.00f, 0.20f, 0.60f, 0.026f),
                Wall(0.40f, 0.34f, 0.60f, 0.026f),
                Wall(0.00f, 0.48f, 0.56f, 0.026f),
                Wall(0.46f, 0.62f, 0.54f, 0.026f),
                Wall(0.00f, 0.76f, 0.52f, 0.026f),
                Wall(0.74f, 0.70f, 0.026f, 0.20f),
                Wall(0.18f, 0.26f, 0.026f, 0.16f)
            ),
            rewards = listOf(Reward(0.90f, 0.14f, amount = 50)),
            tip = "迷宫尽头的角落里藏着一颗金星"
        ),
        GameLevel(
            index = 3,
            name = "第四关 · 黑洞回廊",
            parSec = 40,
            parCollisions = 12,
            start = BallStart(0.5f, 0.93f),
            hole = Hole(0.5f, 0.08f),
            walls = listOf(
                Wall(0.00f, 0.28f, 0.62f, 0.028f),
                Wall(0.38f, 0.48f, 0.62f, 0.028f),
                Wall(0.00f, 0.68f, 0.62f, 0.028f)
            ),
            blackHoles = listOf(
                BlackHole(0.88f, 0.39f),
                BlackHole(0.12f, 0.58f),
                BlackHole(0.88f, 0.79f)
            ),
            rewards = listOf(Reward(0.52f, 0.58f, amount = 60)),
            tip = "紫黑色黑洞会强力吸扯，被吸进核心就会失败"
        ),
        GameLevel(
            index = 4,
            name = "第五关 · 烈焰通道",
            parSec = 42,
            parCollisions = 14,
            start = BallStart(0.5f, 0.94f),
            hole = Hole(0.5f, 0.08f),
            walls = listOf(
                Wall(0.00f, 0.26f, 0.42f, 0.028f),
                Wall(0.58f, 0.26f, 0.42f, 0.028f),
                Wall(0.00f, 0.50f, 0.42f, 0.028f),
                Wall(0.58f, 0.50f, 0.42f, 0.028f),
                Wall(0.00f, 0.74f, 0.42f, 0.028f),
                Wall(0.58f, 0.74f, 0.42f, 0.028f)
            ),
            flames = listOf(
                Flame(0.40f, 0.225f, 0.20f, 0.085f, phaseMs = 0L),
                Flame(0.40f, 0.465f, 0.20f, 0.085f, phaseMs = 800L),
                Flame(0.40f, 0.705f, 0.20f, 0.085f, phaseMs = 1600L)
            ),
            blackHoles = listOf(BlackHole(0.86f, 0.38f, rFactor = 0.055f)),
            rewards = listOf(
                Reward(0.50f, 0.62f, amount = 40),
                Reward(0.50f, 0.14f, amount = 70)
            ),
            tip = "绿灯时穿过火槽，黄灯预告即将喷火"
        ),
        GameLevel(
            index = 5,
            name = "第六关 · 传送迷阵",
            parSec = 52,
            parCollisions = 18,
            start = BallStart(0.15f, 0.93f),
            hole = Hole(0.50f, 0.07f),
            walls = listOf(
                Wall(0.00f, 0.78f, 0.58f, 0.028f),
                Wall(0.42f, 0.58f, 0.58f, 0.028f),
                Wall(0.00f, 0.38f, 0.54f, 0.028f),
                Wall(0.40f, 0.20f, 0.60f, 0.028f)
            ),
            flames = listOf(
                Flame(0.10f, 0.545f, 0.18f, 0.085f, periodMs = 2200L, onMs = 900L, phaseMs = 500L)
            ),
            blackHoles = listOf(BlackHole(0.74f, 0.48f, rFactor = 0.058f)),
            portals = listOf(Portal(0.86f, 0.88f, 0.15f, 0.12f)),
            rewards = listOf(
                Reward(0.90f, 0.68f, amount = 80),
                Reward(0.13f, 0.48f, amount = 60),
                Reward(0.86f, 0.11f, amount = 100)
            ),
            tip = "进入青色传送门可瞬移到粉色门；金星藏在各个角落"
        )
    )

    fun of(index: Int): GameLevel = levels[index.coerceIn(0, levels.lastIndex)]
}

/** 星级与金币规则：通关即 1 星，用时越短、碰撞越少星级越高。 */
object GameScoring {

    fun starsOf(level: GameLevel, timeMs: Long, collisions: Int): Int {
        val sec = timeMs / 1000.0
        return when {
            sec <= level.parSec && collisions <= level.parCollisions -> 3
            sec <= level.parSec * 1.7 -> 2
            else -> 1
        }
    }

    fun aiTargetMs(level: GameLevel, difficulty: AiDifficulty): Long =
        (level.parSec * difficulty.factor * 1000).toLong()

    /** 单局基础金币；获胜（人机/对战）有额外奖励。隐藏奖励由调用方追加。 */
    fun coinsOf(stars: Int, won: Boolean, winnerBonus: Int = 0): Int =
        40 + stars * 30 + if (won) winnerBonus else 0

    fun formatTime(ms: Long): String {
        val totalCs = ms / 10
        val cs = totalCs % 100
        val totalSec = totalCs / 100
        val s = totalSec % 60
        val m = totalSec / 60
        return "%d:%02d.%02d".format(m, s, cs)
    }

    @Suppress("unused")
    fun distance(x1: Float, y1: Float, x2: Float, y2: Float): Float =
        sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1))
}
