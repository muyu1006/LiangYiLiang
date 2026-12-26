package com.example.liangyiliang.game

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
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
import kotlinx.coroutines.launch

/**
 * 体感乐园独立主菜单：与测量工具箱视觉分离，集中展示进度、开始入口与收藏系统。
 * “开始闯关”后才进入模式 / 难度 / 选关页。
 */
class GameHomeFragment : Fragment() {

    private var starsValue: TextView? = null
    private var coinsValue: TextView? = null
    private var winsValue: TextView? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val (root, content) = GameUi.page(this, getString(R.string.nav_game), showBack = false)
        val context = requireContext()

        // 渐变 Banner
        val banner = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                GameUi.dp(context, 22), GameUi.dp(context, 24),
                GameUi.dp(context, 22), GameUi.dp(context, 24)
            )
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF0E9E8C.toInt(), 0xFF3A6FE0.toInt(), 0xFF8A3FF0.toInt())
            ).apply { cornerRadius = GameUi.dp(context, 20).toFloat() }
        }
        banner.addView(TextView(context).apply {
            text = "平衡球迷宫大冒险"
            textSize = 22f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
        })
        banner.addView(TextView(context).apply {
            text = "6 大关卡 · 黑洞 / 烈焰 / 传送门 / 隐藏金星"
            textSize = 12f
            setTextColor(0xEEFFFFFF.toInt())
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
            ).apply { topMargin = GameUi.dp(context, 14) }
        }
        starsValue = addStatColumn(stats, getString(R.string.game_stars), "0")
        addDivider(stats)
        coinsValue = addStatColumn(stats, getString(R.string.game_coins), "0")
        addDivider(stats)
        winsValue = addStatColumn(stats, getString(R.string.game_wins), "0")
        content.addView(stats)

        // 主 CTA
        val start = GameUi.button(context, "开始闯关", true).apply {
            textSize = 16f
            setPadding(0, GameUi.dp(context, 15), 0, GameUi.dp(context, 15))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = GameUi.dp(context, 18) }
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
        row.addView(menuSmallButton(getString(R.string.game_shop)) { SkinShopFragment() })
        row.addView(menuSmallButton(getString(R.string.game_achievements)) { AchievementsFragment() })
        row.addView(menuSmallButton(getString(R.string.game_records)) { GameRecordsFragment() })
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
            ).apply { topMargin = GameUi.dp(context, 18) }
        }
        guide.addView(GameUi.label(context, "玩法提示", 14f, R.color.text_primary).apply {
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        })
        guide.addView(GameUi.label(
            context,
            "· 倾斜手机或按住方向键控制小球，把球送进发光终点洞\n" +
                "· 紫黑黑洞与周期火焰碰到即失败，注意吸附与喷火节奏\n" +
                "· 金色星星是隐藏奖励，通关时折算额外金币\n" +
                "· 成对的彩色传送门可以瞬移，落点保持速度\n" +
                "· 选关页可切换单人 / 人机 / 双人轮流模式",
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

    private fun menuSmallButton(text: String, target: () -> Fragment): TextView {
        val context = requireContext()
        return GameUi.button(context, text, false).apply {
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
                app.profile.balance.collect { coinsValue?.text = it.toString() }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.gameScores.observeBest().collect { best ->
                    starsValue?.text = best.sumOf { it.bestStars }.toString()
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.gameScores.observeWins().collect { winsValue?.text = it.toString() }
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
