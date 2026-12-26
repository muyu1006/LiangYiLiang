package com.example.liangyiliang.game.profile

import com.example.liangyiliang.game.data.GameStats

/**
 * 成就定义。进度全部由 [GameStats] 聚合得到，无需额外建表；
 * 是否已经发奖记录在 [GameProfile.claimedAchievements]，保证每个成就只发一次。
 */
data class Achievement(
    val id: String,
    val emoji: String,
    val title: String,
    val description: String,
    val target: Int,
    val reward: Int,
    private val metric: (GameStats) -> Int
) {
    fun progress(stats: GameStats): Int = metric(stats).coerceIn(0, target)
    fun isUnlocked(stats: GameStats): Boolean = metric(stats) >= target
}

object Achievements {

    val all: List<Achievement> = listOf(
        Achievement("first_play", "🎮", "初出茅庐", "完成第 1 局游戏", 1, 50) { it.plays },
        Achievement("plays_10", "🕹️", "小有所成", "累计完成 10 局", 10, 100) { it.plays },
        Achievement("plays_50", "🔥", "身经百战", "累计完成 50 局", 50, 300) { it.plays },
        Achievement("clear_1", "🏁", "闯关新手", "通过第 1 关", 1, 60) { it.levelsCleared },
        Achievement("clear_all", "👑", "迷宫大师", "通关 3 个不同关卡", 3, 300) { it.levelsCleared },
        Achievement("stars_9", "🌟", "满天星斗", "累计获得 9 颗星", 9, 200) { it.stars },
        Achievement("three_star", "✨", "完美一击", "任意关卡获得三星", 1, 120) { it.threeStars },
        Achievement("perfect", "🛡️", "丝滑零碰撞", "零碰撞通关一次", 1, 150) { it.perfectRuns },
        Achievement("ai_win", "🤖", "AI 挑战者", "战胜一次人机对手", 1, 120) { it.aiWins },
        Achievement("versus_win", "⚔️", "对战赢家", "双人轮流对战获胜一次", 1, 120) { it.versusWins },
        Achievement("wins_20", "🏆", "常胜将军", "累计获胜 20 局", 20, 300) { it.wins },
        Achievement("coins_1000", "💰", "金币大亨", "累计获得 1000 金币", 1000, 200) { it.earnedCoins }
    )

    // 旧数据没有达成时间。稳定排序使相同状态下的展示顺序不随刷新变化。
    private val featuredOrder = listOf("first_play", "clear_all", "three_star")
    fun featured(stats: GameStats): List<Achievement> = all.sortedWith(
        compareByDescending<Achievement> { it.isUnlocked(stats) }
            .thenBy { featuredOrder.indexOf(it.id).takeIf { rank -> rank >= 0 } ?: Int.MAX_VALUE }
    ).take(3)

    fun byId(id: String): Achievement? = all.firstOrNull { it.id == id }
}

/** 成就发奖引擎：找出新达成且未发奖的成就，写入领取记录并发放金币。 */
object AchievementEngine {

    fun evaluate(profile: GameProfile, stats: GameStats): List<Achievement> {
        val claimed = profile.claimedAchievements()
        val newly = Achievements.all.filter { it.isUnlocked(stats) && it.id !in claimed }
        if (newly.isEmpty()) return emptyList()

        profile.markAchievements(newly.map { it.id })
        newly.forEach { profile.addCoins(it.reward) }
        return newly
    }
}
