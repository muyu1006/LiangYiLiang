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
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GameRecordsFragment : Fragment() {

    private var _binding: FragmentGameRecordsBinding? = null
    private val binding get() = _binding!!

    private val dp: Float get() = resources.displayMetrics.density
    private val dateFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

    private var allScores: List<GameScoreEntity> = emptyList()
    private var filterMode: GameMode? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentGameRecordsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnBack.setOnClickListener { parentFragmentManager.popBackStack() }

        buildFilters()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                LiangApp.instance.gameScores.observeRecent().collect { scores ->
                    allScores = scores
                    render()
                }
            }
        }
    }

    private fun buildFilters() {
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
                setBackgroundResource(
                    if (selected) R.drawable.bg_chip_selected else R.drawable.bg_pill
                )
                setTextColor(
                    ContextCompat.getColor(
                        context,
                        if (selected) R.color.accent else R.color.text_secondary
                    )
                )
                setOnClickListener {
                    filterMode = mode
                    buildFilters()
                    render()
                }
            }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (8 * dp).toInt() }
            group.addView(chip, params)
        }
    }

    private fun render() {
        val container = binding.listContainer
        container.removeAllViews()

        val scores = allScores.filter { filterMode == null || it.mode == filterMode?.key }

        if (scores.isEmpty()) {
            val emptyText = if (allScores.isEmpty()) {
                "还没有对局记录，去玩一局吧"
            } else {
                "该模式下暂无记录"
            }
            val empty = TextView(requireContext()).apply {
                text = emptyText
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(context, R.color.text_tertiary))
                textSize = 13f
                setPadding(0, (80 * dp).toInt(), 0, 0)
            }
            container.addView(empty)
            return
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
                textSize = 10f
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
