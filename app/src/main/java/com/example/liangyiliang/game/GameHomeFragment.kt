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
import com.example.liangyiliang.MainActivity
import com.example.liangyiliang.R
import com.example.liangyiliang.game.ui.AchievementsFragment
import com.example.liangyiliang.game.ui.GameUi
import com.example.liangyiliang.game.ui.SkinShopFragment
import com.example.liangyiliang.ui.home.ModuleIconView
import com.example.liangyiliang.ui.home.ModuleType
import kotlinx.coroutines.launch

/** 探索仅提供实验室和游戏入口，采集与游戏循环由各自子页管理。 */
class GameHomeFragment : Fragment() {

    private var starsValue: TextView? = null
    private var coinsValue: TextView? = null
    private var winsValue: TextView? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val (root, content) = GameUi.page(this, getString(R.string.nav_explore), showBack = false)
        val context = requireContext()

        val lab = inflater.inflate(R.layout.item_lab_entry, content, false)
        lab.findViewById<ModuleIconView>(R.id.labIcon).type = ModuleType.SENSOR_LAB
        lab.setOnClickListener { (activity as? MainActivity)?.openModule(ModuleType.SENSOR_LAB) }
        content.addView(lab)

        val banner = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_explore)
            val inset = resources.getDimensionPixelSize(R.dimen.space_16)
            setPadding(inset, inset, inset, inset)
        }
        banner.addView(TextView(context).apply {
            setTextAppearance(R.style.Text_Section)
            setText(R.string.explore_game_title)
        })
        banner.addView(TextView(context).apply {
            setTextAppearance(R.style.Text_Tag)
            setText(R.string.explore_game_desc)
            setPadding(0, GameUi.dp(context, 8), 0, 0)
        })
        content.addView(banner)

        // 统计面板
        val stats = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_panel)
            setPadding(0, GameUi.dp(context, 16), 0, GameUi.dp(context, 16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = GameUi.dp(context, 12) }
        }
        starsValue = addStatColumn(stats, getString(R.string.game_stars), "0")
        addDivider(stats)
        coinsValue = addStatColumn(stats, getString(R.string.game_coins), "0")
        addDivider(stats)
        winsValue = addStatColumn(stats, getString(R.string.game_wins), "0")
        content.addView(stats)

        // 主 CTA
        val start = (inflater.inflate(R.layout.button_primary, content, false) as TextView).apply {
            id = R.id.startGame
            setText(R.string.explore_start)
            textSize = 16f
            setPadding(0, GameUi.dp(context, 15), 0, GameUi.dp(context, 15))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = GameUi.dp(context, 16) }
            setOnClickListener {
                (activity as? MainActivity)?.open(GameCenterFragment())
            }
        }
        content.addView(start)

        // 收藏系统三入口
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = GameUi.dp(context, 10) }
        }
        row.addView(menuSmallButton(row, getString(R.string.game_shop)) { SkinShopFragment() })
        row.addView(menuSmallButton(row, getString(R.string.game_achievements)) { AchievementsFragment() })
        row.addView(menuSmallButton(row, getString(R.string.game_records)) { GameRecordsFragment() })
        content.addView(row)

        // 玩法说明
        val guide = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_card)
            setPadding(
                GameUi.dp(context, 16), GameUi.dp(context, 14),
                GameUi.dp(context, 16), GameUi.dp(context, 14)
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = GameUi.dp(context, 16) }
        }
        guide.addView(GameUi.label(context, getString(R.string.explore_tips), 14f, R.color.text_primary).apply {
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        })
        guide.addView(GameUi.label(
            context,
            getString(R.string.explore_guide),
            12f,
            R.color.text_secondary
        ).apply {
            setLineSpacing(GameUi.dp(context, 4).toFloat(), 1f)
            setPadding(0, GameUi.dp(context, 8), 0, 0)
        })
        content.addView(guide)

        return root
    }

    private fun addStatColumn(parent: LinearLayout, label: String, value: String): TextView {
        val context = parent.context
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        col.addView(GameUi.label(context, label, 12f).apply { gravity = Gravity.CENTER })
        val tv = TextView(context).apply {
            text = value
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            setPadding(0, GameUi.dp(context, 6), 0, 0)
        }
        col.addView(tv)
        parent.addView(col)
        return tv
    }

    private fun addDivider(parent: LinearLayout) {
        val context = parent.context
        val view = View(context).apply {
            setBackgroundColor(ContextCompat.getColor(context, R.color.divider))
            layoutParams = LinearLayout.LayoutParams(
                GameUi.dp(context, 1),
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        parent.addView(view)
    }

    private fun menuSmallButton(parent: ViewGroup, text: String, target: () -> Fragment): TextView {
        val context = requireContext()
        return (layoutInflater.inflate(R.layout.button_secondary, parent, false) as TextView).apply {
            this.text = text
            textSize = 13f
            setPadding(0, GameUi.dp(context, 12), 0, GameUi.dp(context, 12))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply {
                    marginStart = GameUi.dp(context, 4)
                    marginEnd = GameUi.dp(context, 4)
                }
            setOnClickListener { (activity as? MainActivity)?.open(target()) }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = LiangApp.instance

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.profile.balance.collect { coinsValue?.text = getString(R.string.game_stat_value, it) }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.gameScores.observeBest().collect { best ->
                    starsValue?.text = getString(R.string.game_stat_value, best.sumOf { it.bestStars })
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.gameScores.observeWins().collect { winsValue?.text = getString(R.string.game_stat_value, it) }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        starsValue = null
        coinsValue = null
        winsValue = null
    }
}
