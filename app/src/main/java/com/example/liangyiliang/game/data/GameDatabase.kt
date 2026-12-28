package com.example.liangyiliang.game.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * 游戏模块独立数据库：与测量库 liangyiliang.db 分离，
 * 新增游戏功能时不需要对原有测量数据做迁移。
 */
@Database(entities = [GameScoreEntity::class], version = 1, exportSchema = true)
abstract class GameDatabase : RoomDatabase() {

    abstract fun gameScoreDao(): GameScoreDao

    companion object {
        const val NAME = "liang_game.db"

        fun build(context: Context): GameDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                GameDatabase::class.java,
                NAME
            ).build()
    }
}
