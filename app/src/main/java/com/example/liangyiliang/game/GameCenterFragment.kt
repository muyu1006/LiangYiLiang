package com.example.liangyiliang.game

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isNotEmpty
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.MainActivity
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentGameCenterBinding
import com.example.liangyiliang.game.data.LevelBest
import com.example.liangyiliang.game.profile.AchievementEngine
import com.example.liangyiliang.game.ui.AchievementsFragment
import com.example.liangyiliang.game.ui.SkinShopFragment
import kotlinx.coroutines.launch

class GameCenterFragment : Fragment() {

    private var _binding: FragmentGameCenterBinding? = null
    private val binding get() = _binding!!

    private var selectedMode = GameMode.SOLO
    private var selectedDiff = AiDifficulty.NORMAL
    private var bestMap: Map<Int, LevelBest> = emptyMap()

    private val dp: Float get() = resources.displayMetrics.density

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentGameCenterBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }
        binding.btnRecords.setOnClickListener {
            (activity as? MainActivity)?.open(GameRecordsFragment())
        }
        binding.btnShop.setOnClickListener {
            (activity as? MainActivity)?.open(SkinShopFragment())
        }
        binding.btnAchievements.setOnClickListener {
            (activity as? MainActivity)?.open(AchievementsFragment())
        }

        if (savedInstanceState != null) {
            selectedMode = GameMode.of(savedInstanceState.getString("mode"))
            selectedDiff = AiDifficulty.of(savedInstanceState.getString("difficulty"))
        }
        buildModeChips()
        buildDiffChips()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                LiangApp.instance.gameScores.observeBest().collect { list ->
                    bestMap = list.associateBy { it.levelIndex }
                    renderLevels()
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                LiangApp.instance.profile.balance.collect {
                    binding.tvCoins.text = getString(R.string.game_stat_value, it)
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                LiangApp.instance.gameScores.observeStats().collect { stats ->
                    binding.tvStars.text = getString(R.string.game_stat_value, stats.stars)
                    binding.tvWins.text = getString(R.string.game_stat_value, stats.wins)
                }
            }
        }

        // 进入大厅时，为历史成绩补发此前未领取的成就奖励（幂等）。
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching {
                val stats = LiangApp.instance.gameScores.statsOnce()
                val newly = AchievementEngine.evaluate(LiangApp.instance.profile, stats)
                if (newly.isNotEmpty()) {
                    Toast.makeText(
                        requireContext(),
                        "解锁 ${newly.size} 个成就，金币已到账",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        renderLevels()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("mode", selectedMode.key)
        outState.putString("difficulty", selectedDiff.key)
        super.onSaveInstanceState(outState)
    }

    private fun buildModeChips() {
        binding.modeGroup.removeAllViews()
        GameMode.values().forEach { mode ->
            val chip = makeChip(mode.label, mode == selectedMode)
            chip.setOnClickListener {
                selectedMode = mode
                buildModeChips()
                binding.diffRow.visibility =
                    if (mode == GameMode.VS_AI) View.VISIBLE else View.GONE
            }
            val params = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            ).apply { if (binding.modeGroup.isNotEmpty()) marginStart = (6 * dp).toInt() }
            binding.modeGroup.addView(chip, params)
        }
        binding.diffRow.visibility =
            if (selectedMode == GameMode.VS_AI) View.VISIBLE else View.GONE
    }

    private fun buildDiffChips() {
        binding.diffGroup.removeAllViews()
        AiDifficulty.values().forEach { diff ->
            val chip = makeChip(diff.label, diff == selectedDiff)
            chip.setOnClickListener {
                selectedDiff = diff
                buildDiffChips()
            }
            val params = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            ).apply { if (binding.diffGroup.isNotEmpty()) marginStart = (6 * dp).toInt() }
            binding.diffGroup.addView(chip, params)
        }
    }

    private fun makeChip(text: String, selected: Boolean): TextView {
        return TextView(requireContext(), null, 0, R.style.Segment).apply {
            this.text = text
            isSelected = selected
            textSize = 14f
        }
    }

    private fun renderLevels() {
        val container = binding.levelContainer
        container.removeAllViews()
        GameLevels.levels.forEach { level ->
            val best = bestMap[level.index]
            val unlocked = level.index == 0 || bestMap.containsKey(level.index - 1)

            val card = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_card)
                setPadding((16 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt(), (14 * dp).toInt())
                isClickable = true
                foreground = androidx.appcompat.content.res.AppCompatResources.getDrawable(context, R.drawable.feedback)
                isFocusable = true
            }

            val textCol = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val name = TextView(requireContext()).apply {
                text = level.name
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                textSize = 15f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            }
            val sub = TextView(requireContext()).apply {
                text = when {
                    !unlocked -> "通过上一关后解锁"
                    best == null -> "标准 ${level.parSec}s · 尚未通关"
                    else -> "最佳 ${GameScoring.formatTime(best.bestTimeMs ?: 0L)}"
                }
                setTextColor(ContextCompat.getColor(context, R.color.text_tertiary))
                textSize = 12f
                setPadding(0, (5 * dp).toInt(), 0, 0)
            }
            textCol.addView(name)
            textCol.addView(sub)

            val stars = TextView(requireContext()).apply {
                text = if (best != null) starsText(best.bestStars) else "☆☆☆"
                setTextColor(ContextCompat.getColor(context, R.color.amber))
                textSize = 16f
            }

            val number = TextView(requireContext()).apply {
                setTextAppearance(R.style.Text_Section)
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_profile_icon)
                setTextColor(context.getColor(if (unlocked) R.color.accent else R.color.text_secondary))
                if (unlocked) text = getString(R.string.game_level_no, level.index + 1)
                else setCompoundDrawablesWithIntrinsicBounds(0, R.drawable.ic_lock, 0, 0)
            }
            card.addView(number, LinearLayout.LayoutParams((40 * dp).toInt(), (40 * dp).toInt()).apply {
                marginEnd = (10 * dp).toInt()
            })
            card.addView(textCol)
            card.addView(stars)

            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * dp).toInt() }

            card.setOnClickListener {
                if (!unlocked) {
                    Toast.makeText(requireContext(), "先通过上一关解锁", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                (activity as? MainActivity)?.open(
                    GameFragment.newInstance(level.index, selectedMode, selectedDiff)
                )
            }
            container.addView(card, params)
        }
    }

    private fun starsText(stars: Int): String =
        "★".repeat(stars.coerceIn(0, 3)) + "☆".repeat(3 - stars.coerceIn(0, 3))

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
