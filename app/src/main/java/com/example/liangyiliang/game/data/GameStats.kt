package com.example.liangyiliang.game.data

/**
 * 成就 / 个人中心所需的聚合统计，由 game_scores 一次性聚合得到。
 * 所有数值均为非空（SQL 内使用 COALESCE）。
 */
data class GameStats(
    val plays: Int = 0,
    val wins: Int = 0,
    val stars: Int = 0,
    val earnedCoins: Int = 0,
    val threeStars: Int = 0,
    val perfectRuns: Int = 0,
    val aiWins: Int = 0,
    val versusWins: Int = 0,
    val levelsCleared: Int = 0
)

data class LevelSummary(
    val levelIndex: Int, val runs: Int, val wins: Int, val hits: Long,
    val totalMs: Long, val bestMs: Long, val triples: Int
)
