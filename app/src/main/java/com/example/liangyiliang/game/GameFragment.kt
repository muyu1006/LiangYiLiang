package com.example.liangyiliang.game

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentGameBinding
import com.example.liangyiliang.game.data.GameScoreEntity
import com.example.liangyiliang.game.profile.Achievement
import com.example.liangyiliang.game.profile.AchievementEngine
import com.example.liangyiliang.ui.BaseScreenFragment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class GameFragment : BaseScreenFragment() {

    private var _binding: FragmentGameBinding? = null
    private val binding get() = _binding!!

    private val viewModel: GameViewModel by viewModels()

    private var levelIndex = 0
    private lateinit var mode: GameMode
    private lateinit var difficulty: AiDifficulty

    private var currentSlot = 1
    private val hotseatTimes = longArrayOf(-1L, -1L)
    private val hotseatCollisions = IntArray(2)
    private val hotseatBonus = IntArray(2)
    private var bonusCoins = 0
    private var roundActive = false
    private var countdownJob: Job? = null

    // 虚拟方向键叠加倾角
    private var virtualX = 0f
    private var virtualY = 0f

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentGameBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        wireHeader()
        setTitle(getString(R.string.game_title))

        levelIndex = requireArguments().getInt(ARG_LEVEL, 0)
        mode = GameMode.of(requireArguments().getString(ARG_MODE))
        difficulty = AiDifficulty.of(requireArguments().getString(ARG_DIFF))

        binding.ballView.setSkin(LiangApp.instance.profile.selectedSkinId)

        binding.ballView.listener = object : BalanceBallView.Listener {
            override fun onTick(timeMs: Long, collisions: Int) {
                binding.tvTime.text = GameScoring.formatTime(timeMs)
                binding.tvCollisions.text = getString(R.string.game_stat_value, collisions)
            }

            override fun onWin(timeMs: Long, collisions: Int) {
                handleWin(timeMs, collisions)
            }

            override fun onImpact(strength: Float) {
                vibrate()
            }

            override fun onPickup(amount: Int) {
                bonusCoins += amount
                _binding?.tvBonus?.text = getString(R.string.game_stat_value, bonusCoins)
                vibrate()
            }

            override fun onDeath(cause: DeathCause) {
                handleDeath(cause)
            }
        }

        // 暂停后点击画布继续
        val resumeClick = View.OnClickListener {
            if (!isResumed) return@OnClickListener
            when (binding.ballView.currentPhase()) {
                BalanceBallView.Phase.PAUSED -> {
                    binding.tvCountdown.visibility = View.GONE
                    viewModel.startSensors()
                    binding.ballView.resumePlay()
                    updateHud()
                }
                BalanceBallView.Phase.READY -> if (!roundActive && countdownJob?.isActive != true) startRound()
                else -> Unit
            }
        }
        binding.ballView.setOnClickListener(resumeClick)
        binding.tvCountdown.setOnClickListener(resumeClick)
        binding.tvMode.apply {
            isFocusable = true
            minHeight = resources.getDimensionPixelSize(R.dimen.touch_target)
            gravity = android.view.Gravity.CENTER
            foreground = androidx.appcompat.content.res.AppCompatResources.getDrawable(context, R.drawable.feedback)
            setOnClickListener {
                when (binding.ballView.currentPhase()) {
                    BalanceBallView.Phase.PLAYING -> pauseRound()
                    BalanceBallView.Phase.PAUSED, BalanceBallView.Phase.READY -> resumeClick.onClick(this)
                    else -> Unit
                }
            }
        }

        setupDirectionPad()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.tilt.collect { updateTilt() }
            }
        }

        countdownJob = null
    }

    private fun updateTilt() {
        val tilt = viewModel.tilt.value
        // 左倾时传感器 x 为正，方向键使用画布坐标。无传感器时也响应按键。
        binding.ballView.setTilt(-tilt.x + virtualX, tilt.y + virtualY)
    }

    override fun onResume() {
        super.onResume()
        if (countdownJob == null) startRound()
    }

    override fun onPause() {
        pauseRound()
        super.onPause()
    }

    private fun pauseRound() {
        virtualX = 0f
        virtualY = 0f
        viewModel.stopSensors()
        countdownJob?.cancel()
        _binding?.let { b ->
            if (b.ballView.currentPhase() != BalanceBallView.Phase.FINISHED) {
                b.ballView.pausePlay()
                b.tvMode.setCompoundDrawables(null, null, null, null)
                b.tvMode.setText(R.string.game_continue)
                b.tvMode.contentDescription = getString(R.string.game_continue)
                b.tvCountdown.apply {
                    visibility = View.VISIBLE
                    setText(R.string.game_paused)
                }
            }
        }
    }

    private fun setupDirectionPad() {
        fun bind(buttonId: Int, axis: Char, value: Float) {
            val button = binding.root.findViewById<DirectionKey>(buttonId)
            button.move = { down ->
                val amount = if (down) value else 0f
                if (axis == 'X') virtualX = amount else virtualY = amount
                if (_binding != null && isResumed) updateTilt()
            }

        }
        bind(R.id.btnLeft, 'X', -28f)
        bind(R.id.btnRight, 'X', 28f)
        bind(R.id.btnUp, 'Y', -28f)
        bind(R.id.btnDown, 'Y', 28f)
    }

    private fun startRound() {
        if (!isResumed) return
        viewModel.startSensors()
        countdownJob?.cancel()
        roundActive = false
        virtualX = 0f
        virtualY = 0f

        val level = GameLevels.of(levelIndex)
        binding.ballView.loadLevel(level)
        updateTilt()
        binding.tvTime.text = GameScoring.formatTime(0L)
        binding.tvCollisions.setText(R.string.reading_zero)
        bonusCoins = 0
        binding.tvBonus.setText(R.string.reading_zero)
        binding.tvHint.text = level.tip.ifBlank {
            getString(R.string.game_hint)
        }
        binding.resultOverlay.visibility = View.GONE
        updateHud()

        countdownJob = viewLifecycleOwner.lifecycleScope.launch {
            val labels = listOf("3", "2", "1")
            labels.forEach { label ->
                binding.tvCountdown.apply {
                    visibility = View.VISIBLE
                    text = label
                }
                delay(650L)
            }
            binding.tvCountdown.apply {
                setText(R.string.game_go)
            }
            delay(320L)
            binding.tvCountdown.visibility = View.GONE
            binding.ballView.startPlay()
            roundActive = true
        }
    }

    private fun updateHud() {
        val level = GameLevels.of(levelIndex)
        binding.tvMode.text = when (mode) {
            GameMode.SOLO -> mode.label
            GameMode.VS_AI -> "${mode.label} · ${difficulty.label}"
            GameMode.HOTSEAT -> "玩家 $currentSlot · ${mode.label}"
        }
        binding.tvMode.contentDescription = getString(R.string.mode_pause, binding.tvMode.text)
        binding.tvMode.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_pause, 0)
        binding.tvTarget.text = when (mode) {
            GameMode.SOLO -> "标准 ${level.parSec}s"
            GameMode.VS_AI -> "AI ${GameScoring.formatTime(GameScoring.aiTargetMs(level, difficulty))}"
            GameMode.HOTSEAT -> "第 $currentSlot 回合"
        }
    }

    private fun handleWin(timeMs: Long, collisions: Int) {
        if (!roundActive) return
        viewModel.stopSensors()
        roundActive = false
        val level = GameLevels.of(levelIndex)
        val stars = GameScoring.starsOf(level, timeMs, collisions)
        val starText = starsText(stars)

        when (mode) {
            GameMode.SOLO -> {
                val coins = GameScoring.coinsOf(stars, won = true) + bonusCoins
                val entity = GameScoreEntity(
                    levelIndex = levelIndex,
                    mode = mode.key,
                    playerSlot = 1,
                    timeMs = timeMs,
                    stars = stars,
                    collisions = collisions,
                    won = true,
                    coins = coins
                )
                commitResults(listOf(entity), listOf(coins)) { grants ->
                    val starNote = if (bonusCoins > 0) "（含隐藏金星 +$bonusCoins）" else ""
                    showResult(
                        title = "通关！$starText",
                        body = "用时 ${GameScoring.formatTime(timeMs)}　碰撞 $collisions 次\n" +
                            "获得 $coins 金币$starNote" + achievementSuffix(grants),
                        primary = if (levelIndex < GameLevels.levels.lastIndex) "下一关" else "再玩一次",
                        primaryAction = {
                            if (levelIndex < GameLevels.levels.lastIndex) levelIndex++
                            startRound()
                        },
                        secondary = "重玩本关",
                        secondaryAction = { startRound() }
                    )
                }
            }

            GameMode.VS_AI -> {
                val target = GameScoring.aiTargetMs(level, difficulty)
                val won = timeMs <= target
                val coins = GameScoring.coinsOf(stars, won, winnerBonus = 80) + bonusCoins
                val entity = GameScoreEntity(
                    levelIndex = levelIndex,
                    mode = mode.key,
                    playerSlot = 1,
                    timeMs = timeMs,
                    stars = stars,
                    collisions = collisions,
                    won = won,
                    coins = coins
                )
                commitResults(listOf(entity), listOf(coins)) { grants ->
                    val verdict = if (won) "战胜 AI！$starText" else "惜败，再试一次 $starText"
                    val body = "你的用时 ${GameScoring.formatTime(timeMs)}\n" +
                        "AI 目标 ${GameScoring.formatTime(target)}（${difficulty.label}）\n" +
                        (if (won) "获胜奖励 +80，共获得 $coins 金币"
                        else "获得 $coins 金币，挑战成功也有参与奖励") +
                        (if (bonusCoins > 0) "\n隐藏金星 +$bonusCoins 金币" else "") +
                        achievementSuffix(grants)
                    showResult(
                        title = verdict,
                        body = body,
                        primary = if (levelIndex < GameLevels.levels.lastIndex) "下一关" else "再来一局",
                        primaryAction = {
                            if (levelIndex < GameLevels.levels.lastIndex) levelIndex++
                            startRound()
                        },
                        secondary = "重玩本关",
                        secondaryAction = { startRound() }
                    )
                }
            }

            GameMode.HOTSEAT -> {
                hotseatTimes[currentSlot - 1] = timeMs
                hotseatCollisions[currentSlot - 1] = collisions
                if (currentSlot == 1) {
                    hotseatBonus[0] = bonusCoins
                    val bonusNote = if (bonusCoins > 0) "\n拾取金星 +$bonusCoins 金币" else ""
                    showResult(
                        title = "玩家 1 完成 $starText",
                        body = "用时 ${GameScoring.formatTime(timeMs)}　碰撞 $collisions 次$bonusNote\n请把手机交给玩家 2",
                        primary = "玩家 2 开始",
                        primaryAction = {
                            currentSlot = 2
                            startRound()
                        },
                        secondary = null,
                        secondaryAction = null
                    )
                } else {
                    val t1 = hotseatTimes[0]
                    val t2 = timeMs
                    val p1Collisions = hotseatCollisions[0]
                    val p1Stars = GameScoring.starsOf(level, t1, p1Collisions)
                    val p2Stars = stars
                    val p1Won = t1 < t2
                    val p2Won = t2 < t1
                    val draw = t1 == t2

                    val c1 = GameScoring.coinsOf(p1Stars, p1Won, winnerBonus = 60) + hotseatBonus[0]
                    val c2 = GameScoring.coinsOf(p2Stars, p2Won, winnerBonus = 60) + bonusCoins
                    val e1 = GameScoreEntity(
                        levelIndex = levelIndex, mode = mode.key, playerSlot = 1,
                        timeMs = t1, stars = p1Stars, collisions = p1Collisions,
                        won = p1Won, coins = c1
                    )
                    val e2 = GameScoreEntity(
                        levelIndex = levelIndex, mode = mode.key, playerSlot = 2,
                        timeMs = t2, stars = p2Stars, collisions = collisions,
                        won = p2Won, coins = c2
                    )

                    commitResults(listOf(e1, e2), listOf(c1, c2)) { grants ->
                        val title = when {
                            draw -> "平局！"
                            p1Won -> "玩家 1 获胜！"
                            else -> "玩家 2 获胜！"
                        }
                        val bonusLine = if (hotseatBonus[0] > 0 || bonusCoins > 0) {
                            "\n金星奖励 +${hotseatBonus[0]} / +$bonusCoins"
                        } else ""
                        showResult(
                            title = title,
                            body = "玩家 1：${GameScoring.formatTime(t1)} ${"★".repeat(p1Stars)}\n" +
                                "玩家 2：${GameScoring.formatTime(t2)} ${"★".repeat(p2Stars)}\n" +
                                "金币 +$c1 / +$c2$bonusLine" + achievementSuffix(grants),
                            primary = "再来一轮",
                            primaryAction = {
                                currentSlot = 1
                                hotseatTimes[0] = -1L
                                hotseatTimes[1] = -1L
                                hotseatCollisions[0] = 0
                                hotseatCollisions[1] = 0
                                hotseatBonus[0] = 0
                                hotseatBonus[1] = 0
                                startRound()
                            },
                            secondary = "返回大厅",
                            secondaryAction = { parentFragmentManager.popBackStack() }
                        )
                    }
                }
            }
        }
    }

    private fun handleDeath(cause: DeathCause) {
        if (!roundActive) return
        viewModel.stopSensors()
        roundActive = false
        vibrate(180L)
        val reason = when (cause) {
            DeathCause.BLACK_HOLE -> "被黑洞吞噬了"
            DeathCause.FIRE -> "被火焰烧到了"
        }
        showResult(
            title = "挑战失败",
            body = "$reason\n观察机关节奏，再试一次吧",
            primary = "重新开始",
            primaryAction = { startRound() },
            secondary = "返回选关",
            secondaryAction = { parentFragmentManager.popBackStack() }
        )
    }

    /** 落库成绩、把金币加入钱包，并评估新成就；完成后在主线程回调展示结算。 */
    private fun commitResults(
        scores: List<GameScoreEntity>,
        coins: List<Int>,
        after: (List<Achievement>) -> Unit
    ) {
        viewLifecycleOwner.lifecycleScope.launch {
            val grants = try {
                LiangApp.instance.gameScores.saveAll(scores)
                coins.forEach { amount -> LiangApp.instance.profile.addCoins(amount) }
                val stats = LiangApp.instance.gameScores.statsOnce()
                AchievementEngine.evaluate(LiangApp.instance.profile, stats)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.e("GameFragment", "保存成绩失败", error)
                emptyList()
            }
            after(grants)
        }
    }

    private fun achievementSuffix(grants: List<Achievement>): String {
        if (grants.isEmpty()) return ""
        val names = grants.take(3).joinToString("、") { "${it.emoji}${it.title}" }
        val more = if (grants.size > 3) " 等" else ""
        val reward = grants.sumOf { it.reward }
        return "\n🏆 成就解锁：$names$more（+$reward 金币）"
    }

    private fun showResult(
        title: String,
        body: String,
        primary: String,
        primaryAction: () -> Unit,
        secondary: String?,
        secondaryAction: (() -> Unit)?
    ) {
        binding.tvMode.setCompoundDrawables(null, null, null, null)
        binding.tvMode.contentDescription = binding.tvMode.text
        binding.tvResultTitle.text = title
        binding.tvResultBody.text = body
        binding.btnPrimary.text = primary
        binding.btnPrimary.setOnClickListener { primaryAction() }
        if (secondary == null) {
            binding.btnSecondary.visibility = View.GONE
        } else {
            binding.btnSecondary.visibility = View.VISIBLE
            binding.btnSecondary.text = secondary
            binding.btnSecondary.setOnClickListener { secondaryAction?.invoke() }
        }
        binding.resultOverlay.scrollTo(0, 0)
        binding.resultOverlay.visibility = View.VISIBLE
    }

    private fun starsText(stars: Int): String =
        "★".repeat(stars) + "☆".repeat(3 - stars)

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
        countdownJob?.cancel()
        countdownJob = null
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
