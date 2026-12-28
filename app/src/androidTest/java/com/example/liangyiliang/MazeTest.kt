package com.example.liangyiliang

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.liangyiliang.game.*
import com.example.liangyiliang.game.data.GameStats
import com.example.liangyiliang.game.profile.AchievementEngine
import com.example.liangyiliang.game.profile.GameProfile
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MazeTest {
    @Test fun rewardsAndPurchasesSurviveReopenWithoutDoubleCredit() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val prefs = app.getSharedPreferences("maze_test_private", 0)
        val isolated = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int) = prefs
        }
        prefs.edit().clear().apply()
        try {
            val old = GameProfile(isolated)
            old.seedIfFirst(900)
            val stats = GameStats(plays = 1, levelsCleared = 1)
            val awards = AchievementEngine.evaluate(old, stats)
            assertEquals(2, awards.size)
            assertTrue(old.buySkin("neon_pink", 200))
            val profile = GameProfile(isolated)
            profile.seedIfFirst(5000)
            assertTrue(AchievementEngine.evaluate(profile, stats).isEmpty())
            assertTrue(profile.buySkin("neon_pink", 200))
            assertEquals(700 + awards.sumOf { it.reward }, profile.balance.value)
            assertEquals("neon_pink", profile.selectedSkinId)
            assertEquals(setOf("classic", "neon_pink"), profile.ownedSkins())
            assertFalse(profile.buySkin("lava", 10000))
        } finally {
            prefs.edit().clear().apply()
        }
    }

    @Test fun pausesResizeAndRecreationKeepTimeBallAndPickups() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val board = BalanceBallView(activity)
                board.layout(0, 0, 800, 1100)
                board.loadLevel(GameLevels.of(0).copy(rewards = listOf(Reward(.5f, .92f))))
                var pickups = 0
                board.listener = object : BalanceBallView.Listener {
                    override fun onWin(timeMs: Long, collisions: Int) = fail()
                    override fun onPickup(amount: Int) { pickups++ }
                }
                board.startPlay()
                board.setTilt(20f, 0f)
                repeat(12) { board.advance(8_333_333L) }
                board.pausePlay()
                val state = board.snapshot()!!
                assertEquals(99_999_996L, state.elapsed)
                board.advance(200_000_000L)
                assertEquals(state, board.snapshot())
                board.layout(0, 0, 400, 550)
                assertEquals(state, board.snapshot())
                board.restore(state)
                board.resumePlay()
                board.advance(40_000_000L)
                assertEquals(1, pickups)
                assertTrue(board.snapshot()!!.x > state.x)
            }
        }
    }

    @Test fun allSixBoardsCanFinishAndSettleOnlyOnce() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val board = BalanceBallView(activity)
                board.layout(0, 0, 800, 1100)
                for (level in GameLevels.levels) {
                    board.loadLevel(level)
                    var wins = 0
                    board.listener = object : BalanceBallView.Listener {
                        override fun onWin(timeMs: Long, collisions: Int) { wins++ }
                        override fun onDeath(cause: DeathCause) = fail("${level.name} $cause")
                    }
                    board.startPlay()
                    // 按路径反馈施加倾角，最大力度不超过方向键。不改位置或机关状态。
                    fun go(x: Float, y: Float) {
                        repeat(300) {
                            if (board.currentPhase() == BalanceBallView.Phase.FINISHED) return
                            val s = board.snapshot()!!
                            if (level.index == 5 && y > .8f && s.y < .3f) return
                            val dx = x - s.x
                            val dy = (y - s.y) * board.height / board.width
                            if (kotlin.math.hypot(dx, dy) < .012f &&
                                kotlin.math.hypot(s.speedX, s.speedY) < .06f) return
                            val ax = dx * 490f - s.speedX * 106f
                            val ay = dy * 490f - s.speedY * 106f * board.height / board.width
                            val scale = maxOf(1f, kotlin.math.hypot(ax, ay) / 28f)
                            board.setTilt(ax / scale, ay / scale)
                            board.advance(16_666_667L)
                        }
                        fail("${level.name} → $x $y ${board.snapshot()}")
                    }
                    when (level.index) {
                        0 -> {
                            go(.76f, .90f)
                            go(.76f, .65f)
                            go(.24f, .65f)
                            go(.24f, .42f)
                            go(.76f, .42f)
                            go(.76f, .10f)
                        }
                        1 -> {
                            go(.16f, .71f)
                            go(.69f, .71f)
                            go(.69f, .50f)
                            go(.20f, .50f)
                            go(.20f, .31f)
                            go(.82f, .31f)
                        }
                        2 -> {
                            go(.62f, .93f)
                            go(.62f, .71f)
                            go(.34f, .71f)
                            go(.34f, .56f)
                            go(.66f, .56f)
                            go(.66f, .42f)
                            go(.30f, .42f)
                            go(.30f, .28f)
                            go(.70f, .28f)
                            go(.70f, .10f)
                        }
                        3 -> {
                            go(.69f, .92f)
                            go(.69f, .59f)
                            go(.31f, .59f)
                            go(.31f, .40f)
                            go(.69f, .40f)
                            go(.69f, .10f)
                        }
                        4 -> for (f in level.flames.reversed()) {
                            board.setTilt(0f, 0f)
                            while (board.currentPhase() == BalanceBallView.Phase.PLAYING && (board.snapshot()!!.elapsed / 1_000_000 + f.phaseMs) % f.periodMs !in f.onMs..f.onMs+30L) {
                                board.advance(16_666_667L)
                            }
                            go(.50f, f.y - .082f)
                        }
                        5 -> go(.86f, .88f)
                    }
                    go(level.hole.cx, level.hole.cy)
                    board.advance(100_000_000L)
                    assertEquals(level.name, 1, wins)
                }
            }
        }
    }
}
