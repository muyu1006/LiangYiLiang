package com.example.liangyiliang.game

import com.example.liangyiliang.game.data.GameScoreDao
import com.example.liangyiliang.game.data.GameScoreEntity
import com.example.liangyiliang.game.data.GameStats
import com.example.liangyiliang.game.data.LevelBest
import kotlinx.coroutines.flow.Flow

class GameRepository(private val dao: GameScoreDao) {

    fun observeRecent(mode: String? = null): Flow<List<GameScoreEntity>> = dao.observeRecent(mode)

    fun observeSummary(mode: String?) = dao.observeSummary(mode)

    fun observeBest(): Flow<List<LevelBest>> = dao.observeBestPerLevel()

    fun observeCoins(): Flow<Int> = dao.observeTotalCoins()

    fun observeWins(): Flow<Int> = dao.observeWinCount()

    fun observePlays(): Flow<Int> = dao.observePlayCount()

    fun observeStats(): Flow<GameStats> = dao.observeStats()

    suspend fun statsOnce(): GameStats = dao.statsOnce()

    suspend fun totalCoinsOnce(): Int = dao.totalCoinsOnce()

    suspend fun save(score: GameScoreEntity) {
        dao.insert(score)
    }

    suspend fun saveAll(scores: List<GameScoreEntity>) {
        dao.insertAll(scores)
    }
}
