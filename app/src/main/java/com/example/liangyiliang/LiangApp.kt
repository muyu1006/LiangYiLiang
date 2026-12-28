package com.example.liangyiliang

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.example.liangyiliang.data.AppDatabase
import com.example.liangyiliang.data.PrefsRepository
import com.example.liangyiliang.data.RecordRepository
import com.example.liangyiliang.game.GameRepository
import com.example.liangyiliang.game.data.GameDatabase
import com.example.liangyiliang.game.profile.GameProfile
import com.example.liangyiliang.util.CrashReporter
import kotlinx.coroutines.runBlocking

/**
 * 应用入口：集中持有数据库、记录仓库与偏好设置，供各模块共享。
 */
class LiangApp : Application() {

    lateinit var database: AppDatabase
        private set
    lateinit var records: RecordRepository
        private set
    lateinit var prefs: PrefsRepository
        private set
    val gameScores by lazy { GameRepository(GameDatabase.build(this).gameScoreDao()) }
    lateinit var profile: GameProfile
        private set

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        instance = this
        database = AppDatabase.build(this)
        records = RecordRepository(database.recordDao())
        prefs = PrefsRepository(this)
        profile = GameProfile(this)

        // 首次升级：把历史累计金币迁入可消费钱包。
        // 已迁移的用户启动测量工具时不打开游戏库，也不重复扫描成绩表。
        if (!profile.walletSeeded) runCatching {
            val historical = if (getDatabasePath(GameDatabase.NAME).exists()) {
                runBlocking { gameScores.totalCoinsOnce() }
            } else 0
            profile.seedIfFirst(historical)
        }

        // 主题偏好必须在任何界面创建前生效，这里做一次同步读取（数据量极小）。
        val mode = runCatching { runBlocking { prefs.themeOnce() } }.getOrDefault(PrefsRepository.THEME_DARK)
        AppCompatDelegate.setDefaultNightMode(nightModeOf(mode))
    }

    companion object {
        lateinit var instance: LiangApp
            private set

        fun nightModeOf(theme: String): Int = when (theme) {
            PrefsRepository.THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            PrefsRepository.THEME_SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            else -> AppCompatDelegate.MODE_NIGHT_YES
        }
    }
}
