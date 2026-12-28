package com.example.liangyiliang

import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.liangyiliang.audio.AudioEngine
import com.example.liangyiliang.game.AiDifficulty
import com.example.liangyiliang.game.BalanceBallView
import com.example.liangyiliang.game.GameFragment
import com.example.liangyiliang.game.GameMode
import com.example.liangyiliang.sensor.SensorHub
import com.example.liangyiliang.ui.decibel.DecibelViewModel
import com.example.liangyiliang.ui.env.EnvCheckViewModel
import com.example.liangyiliang.ui.home.HomeFragment
import com.example.liangyiliang.ui.home.ModuleType
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LifecycleTest {
    @Test fun referencePagesKeepTopicsAndReturnToSettings() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.openSettings() }
            for (row in listOf(R.id.rowGuide, R.id.rowPrivacy)) {
                scenario.onActivity { host ->
                    assertTrue(host.findViewById<View>(row).performClick())
                    host.supportFragmentManager.executePendingTransactions()
                    val topics = host.findViewById<android.widget.LinearLayout>(R.id.topics)
                    assertEquals(6, topics.childCount)
                    val topic = topics.getChildAt(1)
                    assertEquals(View.GONE, topic.findViewById<View>(R.id.answer).visibility)
                    topic.findViewById<View>(R.id.question).performClick()
                }
                scenario.recreate()
                scenario.onActivity { host ->
                    val topics = host.findViewById<android.widget.LinearLayout>(R.id.topics)
                    assertEquals(View.VISIBLE, topics.getChildAt(1).findViewById<View>(R.id.answer).visibility)
                    val fm = host.supportFragmentManager
                    if (row == R.id.rowGuide) {
                        host.findViewById<View>(R.id.manage).performClick()
                        fm.executePendingTransactions()
                        assertTrue(fm.findFragmentById(R.id.container) is
                            com.example.liangyiliang.ui.records.MaintenanceFragment)
                        assertTrue(fm.popBackStackImmediate())
                    }
                    assertTrue(fm.popBackStackImmediate())
                    assertTrue(host.findViewById<View>(row).isShown)
                }
            }
        }
    }

    @Test fun seededWalletDoesNotReplayHistoricalEarnings() {
        val wallet = LiangApp.instance.profile
        assertTrue(wallet.walletSeeded)
        val before = wallet.balance.value
        wallet.seedIfFirst(Int.MAX_VALUE)
        assertEquals(before, wallet.balance.value)
    }

    @Test fun launchAndSwitchMeasurementScreens() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val fm = activity.supportFragmentManager
                assertTrue(fm.findFragmentById(R.id.container) is HomeFragment)
                for (module in listOf(ModuleType.LEVEL, ModuleType.COMPASS, ModuleType.LIGHT,
                    ModuleType.ALTITUDE, ModuleType.SENSOR_LAB, ModuleType.LEVEL)) {
                    activity.openModule(module)
                    fm.executePendingTransactions()
                    assertEquals(1, fm.backStackEntryCount)
                    assertTrue(fm.popBackStackImmediate())
                }
                assertTrue(fm.findFragmentById(R.id.container) is HomeFragment)
            }
        }
    }

    @Test fun activityCanBackgroundAndResumeWithActiveSensors() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity {
                it.openModule(ModuleType.LEVEL)
                it.supportFragmentManager.executePendingTransactions()
            }
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity {
                assertTrue(it.supportFragmentManager.findFragmentById(R.id.container)!!.isResumed)
                assertTrue(it.supportFragmentManager.popBackStackImmediate())
            }
        }
    }

    @Test fun missingSensorCanBeStoppedRepeatedly() {
        val hub = SensorHub(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val listener = object : SensorHub.Listener {
            override fun onSensor(type: Int, values: FloatArray, timestampNanos: Long) = fail("Unexpected event")
        }
        hub.start(listener, intArrayOf(Int.MAX_VALUE))
        assertFalse(hub.isRegistered())
        hub.stop()
        hub.stop()
    }

    @Test fun audioInitializationFailureDoesNotStartCapture() {
        val engine = AudioEngine(sampleRate = -1, listener = object : AudioEngine.Listener {
            override fun onFrame(dbfs: Float, rms: Float, samples: ShortArray, count: Int) = fail("Unexpected PCM")
            override fun onFailure() = fail("No session should have started")
        })
        try {
            assertFalse(engine.start())
            assertFalse(engine.start())
        } finally {
            engine.stop()
        }
    }

    @Test fun environmentWithoutMicUsesOnlyLightOrReportsNoData() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[EnvCheckViewModel::class.java]
                vm.start(audioAllowed = false)
                val state = vm.state.value
                assertFalse(state.audioOn)
                assertNull(state.curDb)
                assertEquals(if (state.lightOn) EnvCheckViewModel.Phase.RUNNING else EnvCheckViewModel.Phase.EMPTY, state.phase)
                vm.abort()
                assertEquals(EnvCheckViewModel.Phase.IDLE, vm.state.value.phase)
                assertNull(vm.buildEntity(""))
            }
        }
    }

    @Test fun emptyDecibelSessionCannotBeSaved() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = androidx.lifecycle.ViewModelProvider(activity)[DecibelViewModel::class.java]
                assertNull(vm.snapshot())
                vm.pause()
                vm.reset()
                assertFalse(vm.state.value.hasSample)
                assertFalse(vm.state.value.running)
                assertNull(vm.snapshot())
            }
        }
    }

    @Test fun gameCanRestartAfterCountdownIsInterruptedAndPauseDuringPlay() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val fm = activity.supportFragmentManager
                val game = GameFragment.newInstance(0, GameMode.SOLO, AiDifficulty.NORMAL)
                activity.open(game)
                fm.executePendingTransactions()
                // 同一主线程内驱动 Fragment 生命周期，避免持续绘制时等待消息队列空闲。
                fun pauseAndResume() {
                    fm.beginTransaction().setMaxLifecycle(game, Lifecycle.State.STARTED).commitNow()
                    fm.beginTransaction().setMaxLifecycle(game, Lifecycle.State.RESUMED).commitNow()
                }
                pauseAndResume()
                val countdown = activity.findViewById<android.widget.TextView>(R.id.tvCountdown)
                assertEquals(View.VISIBLE, countdown.visibility)
                assertEquals(activity.getString(R.string.game_paused), countdown.text.toString())
                assertTrue(countdown.performClick())
                assertEquals("3", countdown.text.toString())
                val ball = activity.findViewById<BalanceBallView>(R.id.ballView)
                assertEquals(BalanceBallView.Phase.READY, ball.currentPhase())
                ball.startPlay()
                pauseAndResume()
                assertEquals(BalanceBallView.Phase.PAUSED, ball.currentPhase())
                activity.findViewById<View>(R.id.tvCountdown).performClick()
                assertEquals(BalanceBallView.Phase.PLAYING, ball.currentPhase())
                assertTrue(activity.supportFragmentManager.popBackStackImmediate())
                activity.supportFragmentManager.executePendingTransactions()
                assertNotEquals(BalanceBallView.Phase.PLAYING, ball.currentPhase())
            }
        }
    }
}
