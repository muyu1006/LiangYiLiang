package com.example.liangyiliang.game.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.R
import com.example.liangyiliang.game.data.GameStats
import com.example.liangyiliang.game.profile.Achievements
import kotlinx.coroutines.launch

/** 成就墙：展示进度、金币奖励与达成状态。达成后由结算 / 大厅自动发奖。 */
class AchievementsFragment : Fragment() {

    private var listContainer: LinearLayout? = null
    private var summaryValue: TextView? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val (root, content) = GameUi.page(this, getString(R.string.game_achievements))
        val context = requireContext()

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_explore)
            setPadding(
                GameUi.dp(context, 18), GameUi.dp(context, 16),
                GameUi.dp(context, 18), GameUi.dp(context, 16)
            )
        }
        val labelCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(GameUi.label(context, "已解锁成就", 13f))
            addView(
                GameUi.label(context, "达成后金币自动到账", 12f, R.color.text_tertiary).apply {
                    setPadding(0, GameUi.dp(context, 4), 0, 0)
                }
            )
        }
        val value = TextView(context).apply {
            textSize = 24f
            setTextColor(ContextCompat.getColor(context, R.color.amber))
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        }
        summaryValue = value
        panel.addView(labelCol)
        panel.addView(value)
        content.addView(panel)

        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        listContainer = list
        content.addView(list)

        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                LiangApp.instance.gameScores.observeStats().collect { stats ->
                    render(stats)
                }
            }
        }
    }

    private fun render(stats: GameStats) {
        val box = listContainer ?: return
        val context = requireContext()
        box.removeAllViews()

        val profile = LiangApp.instance.profile
        com.example.liangyiliang.game.profile.AchievementEngine.evaluate(profile, stats)
        val claimed = profile.claimedAchievements()
        val unlockedCount = Achievements.all.count { it.isUnlocked(stats) }
        val totalReward = Achievements.all
            .filter { it.isUnlocked(stats) }
            .sumOf { it.reward }
        summaryValue?.text = getString(R.string.achievement_total, unlockedCount, Achievements.all.size)

        val groups = Achievements.all.partition { !it.isUnlocked(stats) }
        val ordered = groups.first.sortedByDescending { it.progress(stats).toFloat() / it.target } + groups.second
        ordered.forEachIndexed { index, ach ->
            if (index == 0 || index == groups.first.size) {
                val heading = if (index < groups.first.size) "进行中 · 按完成比例" else "已解锁 · 共 $totalReward 金币"
                box.addView(GameUi.label(context, heading, 15f, R.color.text_primary).apply {
                    setPadding(0, GameUi.dp(context, 16), 0, GameUi.dp(context, 10))
                })
            }
            val unlocked = ach.isUnlocked(stats)
            val current = ach.progress(stats)

            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(
                    if (unlocked) R.drawable.bg_chip_selected else R.drawable.bg_card
                )
                setPadding(
                    GameUi.dp(context, 15), GameUi.dp(context, 13),
                    GameUi.dp(context, 15), GameUi.dp(context, 13)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = GameUi.dp(context, 10) }
            }

            val topRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val medal = AchievementBadgeView(context).apply {
                bind(ach.id, unlocked)
                val size = GameUi.dp(context, 38)
                layoutParams = LinearLayout.LayoutParams(size, size).apply { marginEnd = GameUi.dp(context, 8) }
            }

            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = GameUi.dp(context, 8) }
            }
            textCol.addView(TextView(context).apply {
                text = ach.title
                textSize = 15f
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            })
            textCol.addView(GameUi.label(context, ach.description, 12f, R.color.text_tertiary).apply {
                setPadding(0, GameUi.dp(context, 3), 0, 0)
            })

            val rewardCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
            }
            rewardCol.addView(TextView(context).apply {
                text = getString(R.string.achievement_reward, ach.reward)
                textSize = 14f
                setTextColor(ContextCompat.getColor(context, R.color.amber))
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            })
            rewardCol.addView(TextView(context).apply {
                text = if (ach.id in claimed) "已到账" else if (unlocked) "已达成" else "进行中"
                textSize = 12f
                setTextColor(
                    ContextCompat.getColor(
                        context,
                        if (unlocked) R.color.accent else R.color.text_tertiary
                    )
                )
                setPadding(0, GameUi.dp(context, 3), 0, 0)
            })

            topRow.addView(medal)
            topRow.addView(textCol)
            topRow.addView(rewardCol)
            card.addView(topRow)

            val bar = ProgressBar(
                context, null, android.R.attr.progressBarStyleHorizontal
            ).apply {
                max = ach.target
                progress = current
                progressTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.accent)
                )
                progressBackgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.track)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = GameUi.dp(context, 10) }
            }
            card.addView(bar)

            val progressText = TextView(context).apply {
                text = getString(R.string.achievement_progress, current, ach.target)
                textSize = 12f
                gravity = Gravity.END
                setTextColor(ContextCompat.getColor(context, R.color.text_tertiary))
                setPadding(0, GameUi.dp(context, 4), 0, 0)
            }
            card.addView(progressText)

            box.addView(card)
        }

        // 底部累计奖励说明
        box.addView(GameUi.label(
            context,
            "已达成成就累计奖励 $totalReward 金币",
            12f,
            R.color.text_tertiary
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, GameUi.dp(context, 6), 0, 0)
        })
    }

    override fun onDestroyView() {
        super.onDestroyView()
        listContainer = null
        summaryValue = null
    }
}
