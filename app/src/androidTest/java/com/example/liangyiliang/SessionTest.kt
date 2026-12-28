package com.example.liangyiliang

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.Sensor
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.liangyiliang.audio.AudioEngine
import com.example.liangyiliang.domain.Scene
import com.example.liangyiliang.domain.ScenePlan
import com.example.liangyiliang.sensor.MeasurementSession
import com.example.liangyiliang.sensor.SensorHub
import com.example.liangyiliang.ui.env.EnvCheckViewModel
import com.example.liangyiliang.ui.monitor.*
import com.example.liangyiliang.ui.records.Reading
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SessionTest {
    private val app get() = LiangApp.instance
    private fun ActivityScenario<MainActivity>.await(timeout: Long = 6000, ready: () -> Boolean) {
        val until = android.os.SystemClock.elapsedRealtime() + timeout
        do {
            var ok = false
            onActivity { ok = ready() }
            if (ok) return
            Thread.sleep(80)
        } while (android.os.SystemClock.elapsedRealtime() < until)
        fail("未收到期望的会话状态")
    }

    @Test fun twoAudioSubscribersReadTheSameBlockAndDetachIndependently() {
        assumeTrue(app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        val pair = CountDownLatch(1)
        val single = CountDownLatch(1)
        val detached = AtomicBoolean(false)
        var frame: ShortArray? = null
        var length = 0
        val first = MeasurementSession(app, object : AudioEngine.Listener {
            override fun onFrame(dbfs: Float, rms: Float, samples: ShortArray, count: Int) {
                frame = samples
                length = count
            }
            override fun onFailure() = Unit
        })
        val second = MeasurementSession(app, object : AudioEngine.Listener {
            override fun onFrame(dbfs: Float, rms: Float, samples: ShortArray, count: Int) {
                if (detached.get()) single.countDown()
                else if (samples === frame && count == length && count > 0) pair.countDown()
            }
            override fun onFailure() = Unit
        })
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            try {
                scenario.onActivity {
                    assertTrue(first.start())
                    assertTrue(second.start())
                    assertEquals(2, MeasurementSession.SharedAudio.count)
                }
                assertTrue(pair.await(5, TimeUnit.SECONDS))
                scenario.onActivity {
                    first.stop()
                    first.stop()
                    detached.set(true)
                    assertEquals(1, MeasurementSession.SharedAudio.count)
                }
                assertTrue(single.await(5, TimeUnit.SECONDS))
            } finally {
                scenario.onActivity {
                    first.stop()
                    second.stop()
                    assertEquals(0, MeasurementSession.SharedAudio.count)
                }
            }
        }
    }

    @Test fun sensorSubscribersSurviveOtherOwnersStopping() {
        val a = SensorHub(app)
        val b = SensorHub(app)
        val type = Sensor.TYPE_ACCELEROMETER
        assumeTrue(a.has(type))
        val first = CountDownLatch(1)
        val second = CountDownLatch(1)
        val afterDetach = CountDownLatch(1)
        val detached = AtomicBoolean(false)
        fun consumer(primary: Boolean) = object : SensorHub.Listener {
            override fun onSensor(type: Int, values: FloatArray, timestampNanos: Long) {
                if (primary && detached.get()) afterDetach.countDown()
                if (primary) first.countDown() else second.countDown()
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            try {
                scenario.onActivity {
                    a.start(consumer(true), intArrayOf(type, type), 100_000)
                    b.start(consumer(false), intArrayOf(type), 20_000)
                    assertEquals(setOf(type), SensorHub.activeTypes)
                    assertEquals(2, SensorHub.subscribers(type))
                }
                assertTrue(first.await(5, TimeUnit.SECONDS))
                assertTrue(second.await(5, TimeUnit.SECONDS))
                scenario.onActivity {
                    b.stop()
                    detached.set(true)
                    assertEquals(1, SensorHub.subscribers(type))
                }
                assertTrue(afterDetach.await(5, TimeUnit.SECONDS))
            } finally {
                scenario.onActivity {
                    a.stop()
                    b.stop()
                    assertTrue(SensorHub.activeTypes.isEmpty())
                }
            }
        }
    }

    @Test fun singleSourceReportKeepsSettingsAndCurves() {
        assumeTrue(SensorHub(app).has(Sensor.TYPE_LIGHT))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: EnvCheckViewModel
            scenario.onActivity {
                vm = ViewModelProvider(it)[EnvCheckViewModel::class.java]
                vm.start(false, ScenePlan(Scene.SLEEP, 5))
            }
            scenario.await(9000) { vm.state.value.phase == EnvCheckViewModel.Phase.DONE }
            scenario.onActivity {
                val row = requireNotNull(vm.buildEntity("房间"))
                val fields = JSONObject(row.extra)
                assertFalse(fields.has("avgDb"))
                assertEquals("睡眠", fields.getString("scene"))
                assertEquals(0, fields.getJSONArray("effectiveWeights").getInt(0))
                assertEquals(1, Reading(row).plots().size)
                assertTrue(Reading(row).details().contains("评分依据"))
                assertTrue(SensorHub.activeTypes.isEmpty())
            }
        }
    }

    @Test fun fourMetersPauseResumeAndProduceOneHistoryRow() {
        val group = listOf(Meter.LIGHT, Meter.LEVEL, Meter.COMPASS, Meter.ALTITUDE)
        assumeTrue(group.all { meter -> meter.sensors.all { SensorHub(app).has(it) } })
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: MonitorViewModel
            scenario.onActivity {
                vm = ViewModelProvider(it)[MonitorViewModel::class.java]
                vm.arrange(group)
            }
            scenario.await {
                if (vm.state.value.mode == Mode.READY) vm.start(false)
                vm.state.value.readings.values.count { it.curve.size >= 2 } == 4
            }
            var elapsed = 0L
            scenario.onActivity {
                assertEquals(1, SensorHub.subscribers(Sensor.TYPE_ACCELEROMETER))
                vm.pause()
                elapsed = vm.state.value.elapsed
                assertTrue(SensorHub.activeTypes.isEmpty())
            }
            Thread.sleep(300)
            scenario.onActivity {
                assertEquals(elapsed, vm.state.value.elapsed)
                vm.start(false)
            }
            scenario.await { vm.state.value.readings.values.count { it.value != null } == 4 }
            scenario.onActivity {
                vm.finish()
                assertTrue(vm.state.value.elapsed > elapsed)
                assertTrue(SensorHub.activeTypes.isEmpty())
                val row = requireNotNull(vm.buildResult())
                assertEquals("MONITOR", row.type)
                assertEquals(4, Reading(row).plots().size)
                assertEquals(group, Meter.decode(group.joinToString(",") { it.name }))
                assertNull(Meter.decode("SOUND,SOUND"))
                assertNull(Meter.decode("LIGHT,INVALID"))
            }
        }
    }
}
