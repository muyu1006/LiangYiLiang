package com.example.liangyiliang.game

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentGameBinding
import com.example.liangyiliang.game.BalanceBallView.Phase
import com.example.liangyiliang.game.data.GameScoreEntity
import com.example.liangyiliang.ui.BaseScreenFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

class GameFragment : BaseScreenFragment() {
    private var _binding: FragmentGameBinding? = null
    private val binding get() = _binding!!
    private val vm: GameViewModel by viewModels()
    private val level get() = GameLevels.of(requireNotNull(vm.level))
    private val mode by lazy { GameMode.of(requireArguments().getString(ARG_MODE)) }
    private val difficulty by lazy { AiDifficulty.of(requireArguments().getString(ARG_DIFF)) }
    private val slot get() = if (vm.playerOne == null) 1 else 2
    private var countdown: Job? = null
    private var settings: AlertDialog? = null
    private var firstResume = true
    private val pressed = mutableSetOf<Int>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentGameBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        wireHeader()
        setTitle(getString(R.string.game_title))
        firstResume = vm.level == null && savedInstanceState == null
        if (vm.level == null) vm.level = requireArguments().getInt(ARG_LEVEL)
        binding.ballView.setSkin(LiangApp.instance.profile.selectedSkinId)
        binding.ballView.listener = object : BalanceBallView.Listener {
            override fun onTick(timeMs: Long, collisions: Int) {
                binding.tvTime.text = GameScoring.formatTime(timeMs)
                binding.tvCollisions.text = getString(R.string.game_stat_value, collisions)
            }
            override fun onWin(timeMs: Long, collisions: Int) {
                vm.stopSensors()
                finish(timeMs, collisions)
            }
            override fun onImpact(strength: Float) = vibrate()
            override fun onPickup(amount: Int) {
                vm.bonus += amount
                binding.tvBonus.text = getString(R.string.game_stat_value, vm.bonus)
                vibrate()
            }
            override fun onDeath(cause: DeathCause) {
                vm.stopSensors()
                vibrate(120L)
                val tip = if (cause == DeathCause.FIRE) "等火槽亮绿灯，再快速通过。" else "绕开紫色光晕，避免被黑洞吸入。"
                vm.outcome.value = Outcome("挑战失败", tip, Action.RETRY, Action.LEAVE)
            }
        }

        binding.ballView.loadLevel(level)
        vm.board?.let { binding.ballView.restore(it) }
        binding.tvBonus.text = getString(R.string.game_stat_value, vm.bonus)
        binding.controls.setOnClickListener { showControls() }
        binding.ballView.setOnClickListener { resumeRound() }
        binding.tvCountdown.setOnClickListener { resumeRound() }
        binding.tvMode.apply {
            isFocusable = true
            minHeight = resources.getDimensionPixelSize(R.dimen.touch_target)
            gravity = android.view.Gravity.CENTER
            foreground = androidx.appcompat.content.res.AppCompatResources.getDrawable(context, R.drawable.feedback)
            setOnClickListener {
                if (countdown?.isActive == true || binding.ballView.currentPhase() == Phase.PLAYING) pauseRound()
                else resumeRound()
            }
        }
        for (key in listOf(binding.btnLeft, binding.btnRight, binding.btnUp, binding.btnDown)) {
            key.move = { down ->
                if (down) pressed.add(key.id) else pressed.remove(key.id)
                if (_binding != null && isResumed) updateTilt()
            }
        }
        updateHud()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { vm.tilt.collect { updateTilt() } }
                launch { vm.outcome.filterNotNull().collect { showResult(it) } }
            }
        }
        if (!firstResume) pauseRound()
    }

    private fun updateTilt() {
        val tilt = vm.tilt.value
        fun key(id: Int) = if (id in pressed) 1 else 0
        val x = key(R.id.btnRight) - key(R.id.btnLeft)
        val y = key(R.id.btnDown) - key(R.id.btnUp)
        val strength = if (x != 0 && y != 0) 20f else 28f
        if (pressed.isEmpty()) binding.ballView.setTilt(tilt.x, tilt.y)
        else binding.ballView.setTilt(x * strength, y * strength)
    }

    override fun onResume() {
        super.onResume()
        if (!firstResume) return
        firstResume = false
        if (vm.needsGuide) {
            pauseRound()
            binding.tvCountdown.apply {
                textSize = 16f
                val input = if (vm.supportsTilt && !vm.keysOnly) "倒计时期间握稳手机完成校准\n轻倾手机或按住方向键"
                    else "按住下方方向键移动"
                text = getString(R.string.maze_guide, input)
            }
            binding.tvMode.text = "开始"
            binding.tvMode.contentDescription = "开始游戏"
        } else startRound()
    }

    override fun onPause() {
        pauseRound()
        super.onPause()
    }

    private fun pauseRound() {
        countdown?.cancel()
        countdown = null
        pressed.clear()
        vm.stopSensors()
        binding.ballView.pausePlay()
        updateTilt()
        if (binding.ballView.currentPhase() == Phase.FINISHED) return
        binding.tvMode.setCompoundDrawables(null, null, null, null)
        binding.tvMode.setText(R.string.game_continue)
        binding.tvMode.contentDescription = binding.tvMode.text
        binding.tvCountdown.apply {
            isVisible = true
            textSize = 22f
            setText(R.string.game_paused)
        }
    }

    private fun resumeRound() {
        if (!isResumed || countdown?.isActive == true) return
        when (binding.ballView.currentPhase()) {
            Phase.READY -> startRound()
            Phase.PAUSED -> {
                val tilt = vm.startSensors(false)
                updateHud()
                showTip(tilt)
                binding.tvCountdown.isVisible = false
                binding.ballView.resumePlay()
            }
            else -> Unit
        }
    }

    private fun startRound() {
        if (!isResumed) return
        vm.outcome.value = null
        vm.board = null
        vm.bonus = 0
        pressed.clear()
        binding.ballView.loadLevel(level)
        binding.tvTime.text = GameScoring.formatTime(0)
        binding.tvCollisions.text = "0"
        binding.tvBonus.text = "0"
        binding.resultOverlay.isVisible = false
        countIn()
    }

    private fun countIn() {
        vm.guided()
        val measuring = vm.startSensors(true)
        updateHud()
        binding.tvHint.text = if (measuring) "校准中 · 屏幕朝上，保持舒适姿势不动" else "按住下方方向键控制小球"
        countdown = viewLifecycleOwner.lifecycleScope.launch {
            binding.tvCountdown.apply {
                isVisible = true
                textSize = 28f
                for (n in 3 downTo 1) {
                    text = getString(R.string.game_stat_value, n)
                    delay(650L)
                }
                vm.finishCalibration()
                showTip(vm.calibrated)
                textSize = 18f
                text = when {
                    vm.calibrated -> "校准完成"
                    measuring -> "未能校准，使用方向键"
                    else -> "方向键模式"
                }
                delay(550L)
                isVisible = false
            }
            binding.ballView.startPlay()
        }
    }

    private fun showTip(tilt: Boolean) {
        val method = if (tilt) "体感 ${vm.sensitivity}%" else "方向键"
        binding.tvHint.text = getString(R.string.maze_tip, method, level.tip)
    }

    private fun updateHud() {
        binding.tvMode.text = when (mode) {
            GameMode.SOLO -> mode.label
            GameMode.VS_AI -> "人机 · ${difficulty.label}"
            GameMode.HOTSEAT -> "玩家 $slot"
        }
        binding.tvMode.contentDescription = getString(R.string.mode_pause, binding.tvMode.text)
        binding.tvMode.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_pause, 0)
        binding.tvTarget.text = when (mode) {
            GameMode.SOLO -> "标准 ${level.parSec}s"
            GameMode.VS_AI -> "AI ${GameScoring.formatTime(GameScoring.aiTargetMs(level, difficulty))}"
            GameMode.HOTSEAT -> "第 $slot 回合"
        }
        binding.tvHint.text = level.tip
    }

    private fun showControls() {
        if (binding.ballView.currentPhase() == Phase.FINISHED) return
        pauseRound()
        val context = requireContext()
        val pad = (24 * resources.displayMetrics.density).toInt()
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        panel.addView(TextView(context).apply {
            setTextAppearance(R.style.Text_Body)
            text = getString(R.string.maze_help, level.parSec, level.parCollisions)
        })
        val choices = RadioGroup(context)
        val options = listOf(65 to "柔和", 100 to "标准", 150 to "灵敏")
        for ((value, label) in options) {
            val radio = RadioButton(context).apply {
                id = View.generateViewId()
                text = getString(R.string.maze_option, label, value)
                minHeight = resources.getDimensionPixelSize(R.dimen.touch_target)
                tag = value
            }
            choices.addView(radio)
            if (vm.sensitivity == value) choices.check(radio.id)
        }
        panel.addView(choices)
        val keys = CheckBox(context).apply {
            text = if (vm.supportsTilt) "只用方向键" else "无加速度计，使用方向键"
            isChecked = vm.keysOnly || !vm.supportsTilt
            isEnabled = vm.supportsTilt
        }
        fun sync() {
            for (i in 0 until choices.childCount) choices.getChildAt(i).isEnabled = !keys.isChecked
        }
        keys.setOnCheckedChangeListener { _, _ -> sync() }
        sync()
        panel.addView(keys)
        settings = MaterialAlertDialogBuilder(context).setTitle(R.string.game_controls)
            .setView(ScrollView(context).apply { addView(panel) })
            .setNegativeButton("保持暂停", null)
            .setPositiveButton("应用并倒计时") { _, _ ->
                if (isResumed) {
                    vm.configure(choices.findViewById<RadioButton>(choices.checkedRadioButtonId).tag as Int, keys.isChecked)
                    countIn()
                }
            }.show()
    }

    private fun finish(time: Long, collisions: Int) {
        val stars = GameScoring.starsOf(level, time, collisions)
        val target = GameScoring.aiTargetMs(level, difficulty)
        val first = vm.playerOne
        val won = when (mode) {
            GameMode.SOLO -> true
            GameMode.VS_AI -> time <= target
            GameMode.HOTSEAT -> first != null && time < first.timeMs
        }
        val extra = when (mode) {
            GameMode.SOLO -> 0
            GameMode.VS_AI -> 80
            GameMode.HOTSEAT -> 60
        }
        val coins = GameScoring.coinsOf(stars, won, extra) + vm.bonus
        val score = GameScoreEntity(levelIndex = level.index, mode = mode.key, playerSlot = slot,
            timeMs = time, stars = stars, collisions = collisions, won = won, coins = coins)
        val rating = "★".repeat(stars) + "☆".repeat(3 - stars)
        val summary = "用时 ${GameScoring.formatTime(time)}　碰撞 $collisions 次"
        val bonus = if (vm.bonus > 0) "（含金星 +${vm.bonus}）" else ""
        if (mode != GameMode.HOTSEAT) {
            val verdict = when {
                mode == GameMode.SOLO -> "通关！"
                won -> "战胜 AI！"
                else -> "惜败"
            }
            val ai = if (mode == GameMode.VS_AI) "\nAI 目标 ${GameScoring.formatTime(target)}（${difficulty.label}）" else ""
            val next = level.index < GameLevels.levels.lastIndex
            vm.settle(listOf(score), Outcome("$verdict $rating", "$summary$ai\n获得 $coins 金币$bonus",
                if (next) Action.NEXT else Action.RETRY, if (next) Action.RETRY else Action.LEAVE))
        } else if (first == null) {
            vm.playerOne = score
            vm.outcome.value = Outcome("玩家 1 完成 $rating", "$summary$bonus\n请交给玩家 2，两人完成后一起结算。", Action.HAND_OVER)
        } else {
            val one = first.copy(won = first.timeMs < time, coins = first.coins + if (first.timeMs < time) extra else 0)
            val verdict = when {
                one.won -> "玩家 1 获胜！"
                won -> "玩家 2 获胜！"
                else -> "平局！"
            }
            val body = listOf(one, score).joinToString("\n") {
                "玩家 ${it.playerSlot}　${GameScoring.formatTime(it.timeMs)}  ${"★".repeat(it.stars)}　+${it.coins} 金币"
            }
            vm.settle(listOf(one, score), Outcome(verdict, body, Action.REMATCH, Action.LEAVE))
        }
    }

    private fun showResult(result: Outcome) {
        binding.tvMode.setCompoundDrawables(null, null, null, null)
        binding.tvMode.contentDescription = binding.tvMode.text
        binding.tvResultTitle.text = result.title
        binding.tvResultBody.text = result.body
        fun bind(button: TextView, action: Action?) {
            button.isVisible = action != null
            button.text = when (action) {
                Action.NEXT -> "下一关"
                Action.RETRY -> "重玩本关"
                Action.HAND_OVER -> "玩家 2 开始"
                Action.REMATCH -> "再来一轮"
                Action.LEAVE -> "返回选关"
                null -> return
            }
            button.setOnClickListener {
                if (!isResumed || vm.outcome.value !== result) return@setOnClickListener
                when (action) {
                    Action.NEXT -> vm.level = level.index + 1
                    Action.REMATCH -> vm.playerOne = null
                    Action.LEAVE -> {
                        parentFragmentManager.popBackStack()
                        return@setOnClickListener
                    }
                    else -> Unit
                }
                startRound()
            }
        }
        bind(binding.btnPrimary, result.primary)
        bind(binding.btnSecondary, result.secondary)
        binding.resultOverlay.scrollTo(0, 0)
        binding.resultOverlay.isVisible = true
    }

    private fun vibrate(durationMs: Long = 22L) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = requireContext().getSystemService(Context.VIBRATOR_MANAGER_SERVICE)
                as? android.os.VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            requireContext().getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(
                    VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(durationMs)
            }
        }
    }

    override fun onDestroyView() {
        settings?.dismiss()
        settings = null
        countdown?.cancel()
        countdown = null
        vm.board = binding.ballView.snapshot()
        binding.ballView.pausePlay()
        binding.ballView.listener = null
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_LEVEL = "arg_level"
        private const val ARG_MODE = "arg_mode"
        private const val ARG_DIFF = "arg_diff"

        fun newInstance(levelIndex: Int, mode: GameMode, difficulty: AiDifficulty): GameFragment =
            GameFragment().apply {
                arguments = Bundle().apply {
                    putInt(ARG_LEVEL, levelIndex)
                    putString(ARG_MODE, mode.key)
                    putString(ARG_DIFF, difficulty.key)
                }
            }
    }
}
