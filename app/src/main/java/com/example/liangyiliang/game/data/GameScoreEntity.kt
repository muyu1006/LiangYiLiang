package com.example.liangyiliang.game.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 游戏对局成绩：与测量记录分表存放，避免污染原有记录列表。
 * 双人轮流模式一局会产生两条记录（[playerSlot] = 1/2）。
 */
@Entity(tableName = "game_scores")
data class GameScoreEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val levelIndex: Int,
    val mode: String,
    val playerSlot: Int = 0,
    val timeMs: Long,
    val stars: Int,
    val collisions: Int,
    val won: Boolean = false,
    val coins: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

/** 每个关卡的最佳星级与最快用时（DAO 聚合投影）。 */
data class LevelBest(
    val levelIndex: Int,
    val bestStars: Int,
    val bestTimeMs: Long?
)
