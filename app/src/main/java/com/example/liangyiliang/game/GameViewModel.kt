package com.example.liangyiliang.game

import android.app.Application
import android.hardware.Sensor
import android.os.SystemClock
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.domain.Attitude
import com.example.liangyiliang.game.data.GameScoreEntity
import com.example.liangyiliang.game.profile.AchievementEngine
import com.example.liangyiliang.sensor.SensorHub
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class Action { NEXT, RETRY, HAND_OVER, REMATCH, LEAVE }
internal data class Outcome(
    val title: String, val body: String, val primary: Action, val secondary: Action? = null
)

class GameViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("maze_controls", 0)
    var sensitivity = prefs.getInt("sensitivity", 100)
        private set
    var keysOnly = prefs.getBoolean("keysOnly", false)
        private set
    val needsGuide get() = !prefs.getBoolean("guided", false)
    fun guided() = prefs.edit { putBoolean("guided", true) }

    fun configure(percent: Int, keys: Boolean) {
        sensitivity = percent
        keysOnly = keys
        prefs.edit { putInt("sensitivity", percent).putBoolean("keysOnly", keys) }
    }

    internal var level: Int? = null
    internal var board: BalanceBallView.Snapshot? = null
    internal var playerOne: GameScoreEntity? = null
    internal var bonus = 0
    internal val outcome = MutableStateFlow<Outcome?>(null)
    internal var calibrated = false
        private set
    private var collecting = false
    private val control = TiltControl()
    private val hub = SensorHub(application)
    val supportsTilt get() = hub.has(Sensor.TYPE_ACCELEROMETER)
    data class Tilt(val x: Float = 0f, val y: Float = 0f)
    private val motion = MutableStateFlow(Tilt())
    val tilt = motion.asStateFlow()
    private var smoothX = 0f
    private var smoothY = 0f

    private val listener = object : SensorHub.Listener {
        override fun onSensor(type: Int, values: FloatArray, timestampNanos: Long) {
            val angle = Attitude.tiltDegrees(values)
            if (collecting) {
                val gravity = values[0] * values[0] + values[1] * values[1] + values[2] * values[2]
                if (gravity in 70f..125f && values[2] > 0f) control.sample(angle[0], angle[1], timestampNanos)
                else control.reset()
            } else if (calibrated) {
                // 左倾时传感器 X 为正，画布 X 向右。
                smoothX += (control.originX - angle[0] - smoothX) * 0.34f
                smoothY += (angle[1] - control.originY - smoothY) * 0.34f
                motion.value = Tilt(control.response(smoothX, sensitivity), control.response(smoothY, sensitivity))
            }
        }
    }

    fun startSensors(calibrate: Boolean): Boolean {
        stopSensors()
        collecting = calibrate
        if (calibrate) {
            control.reset()
            calibrated = false
        }
        if (!keysOnly && (collecting || calibrated)) hub.start(listener, intArrayOf(Sensor.TYPE_ACCELEROMETER))
        return hub.isRegistered()
    }

    fun finishCalibration() {
        collecting = false
        calibrated = hub.isRegistered() && control.calibrate(SystemClock.elapsedRealtimeNanos())
        if (!calibrated) stopSensors()
    }

    fun stopSensors() {
        hub.stop()
        smoothX = 0f
        smoothY = 0f
        motion.value = Tilt()
    }

    // 只由终局事件调用。切页不取消已经开始的结算，重建时只重绘结果。
    internal fun settle(scores: List<GameScoreEntity>, result: Outcome) {
        val app = getApplication<LiangApp>()
        viewModelScope.launch {
            withContext(NonCancellable) {
                try {
                    app.gameScores.saveAll(scores)
                    app.profile.addCoins(scores.sumOf { it.coins })
                } catch (e: Exception) {
                    android.util.Log.e("Maze", "成绩写入失败", e)
                    outcome.value = Outcome("成绩未保存", "请检查存储空间后再试。", Action.RETRY, Action.LEAVE)
                    return@withContext
                }
                val grants = runCatching {
                    AchievementEngine.evaluate(app.profile, app.gameScores.statsOnce())
                }.getOrDefault(emptyList())
                val note = if (grants.isEmpty()) "" else
                    "\n解锁 ${grants.joinToString("、") { it.title }}（+${grants.sumOf { it.reward }} 金币）"
                outcome.value = result.copy(body = result.body + note)
            }
        }
    }

    override fun onCleared() {
        hub.stop()
        super.onCleared()
    }
}
