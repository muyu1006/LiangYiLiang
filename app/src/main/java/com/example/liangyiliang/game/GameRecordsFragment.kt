package com.example.liangyiliang.game

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentGameRecordsBinding
import com.example.liangyiliang.game.data.GameScoreEntity
import com.example.liangyiliang.game.data.LevelSummary
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GameRecordsFragment : Fragment() {

    private var _binding: FragmentGameRecordsBinding? = null
    private val binding get() = _binding!!

    private val dp: Float get() = resources.displayMetrics.density
    private val dateFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

    private var observation: Job? = null
    private var filterMode: GameMode? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentGameRecordsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }

        filterMode = savedInstanceState?.getString("filter")?.let { GameMode.of(it) } ?: filterMode
        buildFilters()
    }

    private fun observeFilter() {
        observation?.cancel()
        val repo = LiangApp.instance.gameScores
        val key = filterMode?.key
        observation = viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(repo.observeRecent(key), repo.observeSummary(key)) { scores, levels -> scores to levels }
                    .collect { (scores, levels) -> render(scores, levels) }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("filter", filterMode?.key)
        super.onSaveInstanceState(outState)
    }

    private fun buildFilters() {
        observeFilter()
        val group = binding.filterGroup
        group.removeAllViews()

        val options: List<Pair<GameMode?, String>> = buildList {
            add(null to "全部")
            GameMode.values().forEach { add(it to it.label) }
        }

        options.forEach { (mode, label) ->
            val selected = filterMode == mode
            val chip = TextView(requireContext()).apply {
                text = label
                textSize = 13f
                setPadding((16 * dp).toInt(), (8 * dp).toInt(), (16 * dp).toInt(), (8 * dp).toInt())
                isSelected = selected
                gravity = Gravity.CENTER
                minHeight = resources.getDimensionPixelSize(R.dimen.touch_target)
                setBackgroundResource(R.drawable.bg_filter)
                setTextColor(context.getColorStateList(R.color.label_tint))
                foreground = androidx.appcompat.content.res.AppCompatResources.getDrawable(context, R.drawable.feedback)
                setOnClickListener {
                    filterMode = mode
                    buildFilters()
                }
            }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (8 * dp).toInt() }
            group.addView(chip, params)
        }
    }

    private fun render(scores: List<GameScoreEntity>, levels: List<LevelSummary>) {
        val container = binding.listContainer
        container.removeAllViews()


        if (scores.isEmpty()) {
            val empty = com.example.liangyiliang.databinding.PanelStatusBinding.inflate(layoutInflater, container, false)
            val none = filterMode == null
            empty.stateTitle.setText(if (none) R.string.game_play_empty else R.string.game_filter_empty)
            empty.stateIcon.setImageResource(R.drawable.ic_history)
            empty.stateHint.setText(if (none) R.string.game_play_hint else R.string.game_filter_hint)
            empty.stateButton.setText(if (none) R.string.game_back else R.string.game_change_filter)
            empty.stateButton.setOnClickListener {
                if (none) parentFragmentManager.popBackStack() else {
                    filterMode = null
                    buildFilters()
                }
            }
            container.addView(empty.root, LinearLayout.LayoutParams(-1, -2))
            return
        }

        val runs = levels.sumOf { it.runs }
        if (runs > 0) {
            val hits = "%.1f".format(levels.sumOf { it.hits }.toDouble() / runs)
            val average = GameScoring.formatTime(levels.sumOf { it.totalMs } / runs)
            val best = levels.joinToString("    ") { "第${it.levelIndex + 1}关  ${GameScoring.formatTime(it.bestMs)}" }
            container.addView(TextView(requireContext()).apply {
                setBackgroundResource(R.drawable.bg_lab)
                setTextAppearance(R.style.Text_Card)
                val pad = (16 * dp).toInt()
                setPadding(pad, pad, pad, pad)
                setLineSpacing(5 * dp, 1f)
                text = getString(R.string.maze_stats, runs, levels.sumOf { it.triples },
                    levels.sumOf { it.wins }, average, hits, best)
            }, LinearLayout.LayoutParams(-1, -2))
            container.addView(TextView(requireContext()).apply {
                setTextAppearance(R.style.Text_Section)
                text = getString(R.string.maze_recent, scores.size)
                setPadding(0, (16 * dp).toInt(), 0, (8 * dp).toInt())
            })
        }
        scores.forEach { score ->
            val card = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_card)
                setPadding((16 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt(), (14 * dp).toInt())
            }

            val mode = GameMode.of(score.mode)
            val modeText = if (mode == GameMode.HOTSEAT) {
                "${mode.label} · 玩家${score.playerSlot}"
            } else {
                mode.label
            }
            val resultText = when (mode) {
                GameMode.SOLO -> "通关"
                else -> if (score.won) "获胜" else "未获胜"
            }
            val resultColor = if (score.won || mode == GameMode.SOLO) {
                R.color.accent
            } else {
                R.color.text_tertiary
            }

            val title = TextView(requireContext()).apply {
                text = getString(R.string.game_record_title, GameLevels.of(score.levelIndex).name, modeText)
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                textSize = 14f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            }

            val detail = TextView(requireContext()).apply {
                text = getString(
                    R.string.game_record_detail, GameScoring.formatTime(score.timeMs),
                    "★".repeat(score.stars), score.collisions, score.coins
                )
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                textSize = 12f
                setPadding(0, (7 * dp).toInt(), 0, 0)
            }

            val time = TextView(requireContext()).apply {
                text = dateFormat.format(Date(score.createdAt))
                setTextColor(ContextCompat.getColor(context, R.color.text_tertiary))
                textSize = 12f
                setPadding(0, (7 * dp).toInt(), 0, 0)
            }

            val result = TextView(requireContext()).apply {
                text = resultText
                setTextColor(ContextCompat.getColor(context, resultColor))
                textSize = 12f
            }

            val topRow = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val titleWrap = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                addView(title)
                addView(detail)
                addView(time)
            }
            topRow.addView(titleWrap)
            topRow.addView(result)

            card.addView(topRow)

            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * dp).toInt() }
            container.addView(card, params)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
