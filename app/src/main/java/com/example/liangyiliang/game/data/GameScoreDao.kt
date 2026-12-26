package com.example.liangyiliang.game.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GameScoreDao {

    @Insert
    suspend fun insert(score: GameScoreEntity): Long

    @Query("SELECT * FROM game_scores ORDER BY createdAt DESC LIMIT 100")
    fun observeRecent(): Flow<List<GameScoreEntity>>

    @Query(
        """
        SELECT levelIndex,
               MAX(stars) AS bestStars,
               MIN(timeMs) AS bestTimeMs
        FROM game_scores
        WHERE stars > 0
        GROUP BY levelIndex
        """
    )
    fun observeBestPerLevel(): Flow<List<LevelBest>>

    @Query("SELECT COALESCE(SUM(coins), 0) FROM game_scores")
    fun observeTotalCoins(): Flow<Int>

    @Query("SELECT COUNT(*) FROM game_scores WHERE won = 1")
    fun observeWinCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM game_scores")
    fun observePlayCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(coins), 0) FROM game_scores")
    suspend fun totalCoinsOnce(): Int

    @Query(
        """
        SELECT
            COUNT(*) AS plays,
            COALESCE(SUM(CASE WHEN won = 1 THEN 1 ELSE 0 END), 0) AS wins,
            COALESCE(SUM(stars), 0) AS stars,
            COALESCE(SUM(coins), 0) AS earnedCoins,
            COALESCE(SUM(CASE WHEN stars >= 3 THEN 1 ELSE 0 END), 0) AS threeStars,
            COALESCE(SUM(CASE WHEN collisions = 0 AND stars > 0 THEN 1 ELSE 0 END), 0) AS perfectRuns,
            COALESCE(SUM(CASE WHEN mode = 'ai' AND won = 1 THEN 1 ELSE 0 END), 0) AS aiWins,
            COALESCE(SUM(CASE WHEN mode = 'hotseat' AND won = 1 THEN 1 ELSE 0 END), 0) AS versusWins,
            COUNT(DISTINCT CASE WHEN stars > 0 THEN levelIndex END) AS levelsCleared
        FROM game_scores
        """
    )
    fun observeStats(): Flow<GameStats>

    @Query(
        """
        SELECT
            COUNT(*) AS plays,
            COALESCE(SUM(CASE WHEN won = 1 THEN 1 ELSE 0 END), 0) AS wins,
            COALESCE(SUM(stars), 0) AS stars,
            COALESCE(SUM(coins), 0) AS earnedCoins,
            COALESCE(SUM(CASE WHEN stars >= 3 THEN 1 ELSE 0 END), 0) AS threeStars,
            COALESCE(SUM(CASE WHEN collisions = 0 AND stars > 0 THEN 1 ELSE 0 END), 0) AS perfectRuns,
            COALESCE(SUM(CASE WHEN mode = 'ai' AND won = 1 THEN 1 ELSE 0 END), 0) AS aiWins,
            COALESCE(SUM(CASE WHEN mode = 'hotseat' AND won = 1 THEN 1 ELSE 0 END), 0) AS versusWins,
            COUNT(DISTINCT CASE WHEN stars > 0 THEN levelIndex END) AS levelsCleared
        FROM game_scores
        """
    )
    suspend fun statsOnce(): GameStats
}
