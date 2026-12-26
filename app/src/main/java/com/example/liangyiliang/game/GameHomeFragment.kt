package com.example.liangyiliang.game

import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.MainActivity
import com.example.liangyiliang.R
import com.example.liangyiliang.databinding.FragmentExploreBinding
import com.example.liangyiliang.databinding.ItemBadgeBinding
import com.example.liangyiliang.game.profile.Achievements
import com.example.liangyiliang.game.skin.BallSkins
import com.example.liangyiliang.game.ui.AchievementsFragment
import com.example.liangyiliang.game.ui.SkinShopFragment
import com.example.liangyiliang.ui.home.ModuleType
import com.example.liangyiliang.ui.lab.SensorLessons
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class GameHomeFragment : Fragment(R.layout.fragment_explore) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentExploreBinding.bind(view)
        val host = requireActivity() as MainActivity
        val app = LiangApp.instance
        val manager = requireContext().getSystemService(SensorManager::class.java)
        val count = manager?.getSensorList(Sensor.TYPE_ALL)?.size ?: 0
        val config = resources.configuration
        val compact = config.screenWidthDp / config.fontScale < 360
        b.maze.isVisible = !compact
        if (compact) {
            b.openLab.wave.updateLayoutParams { width = resources.getDimensionPixelSize(R.dimen.touch_target) }
            b.skinLabel.setText(R.string.game_owned)
            listOf(b.starsLabel, b.balanceLabel, b.skinLabel, b.shop, b.achievements, b.history).forEach {
                it.setCompoundDrawablesRelative(null, it.compoundDrawablesRelative[0], null, null)
            }
        }
        b.openLab.sensorCount.text = getString(R.string.lab_count, count)
        b.openLab.root.setOnClickListener { host.openModule(ModuleType.SENSOR_LAB) }
        b.gameDescription.text = getString(R.string.explore_game_desc, GameLevels.levels.size,
            GameMode.entries.joinToString(" / ") { it.label })
        b.startGame.setOnClickListener { host.open(GameCenterFragment()) }
        b.shop.setOnClickListener { host.open(SkinShopFragment()) }
        b.history.setOnClickListener { host.open(GameRecordsFragment()) }
        val openBadges = View.OnClickListener { host.open(AchievementsFragment()) }
        b.achievements.setOnClickListener(openBadges)
        b.allBadges.setOnClickListener(openBadges)
        SensorLessons.populate(this, b.lessons)

        val cards = List(3) { index ->
            val card = ItemBadgeBinding.inflate(layoutInflater, b.badges, true)
            if (index > 0) card.root.updateLayoutParams<LinearLayout.LayoutParams> {
                marginStart = resources.getDimensionPixelSize(R.dimen.space_8)
            }
            card.root.setOnClickListener(openBadges)
            card
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // 购买只发生在商店。每次回到探索重新读取持久化的皮肤集合。
                val owned = app.profile.ownedSkins()
                b.skinCount.text = getString(R.string.game_stat_value, BallSkins.all.count { it.id in owned })
                launch {
                    app.profile.balance.collect { b.balance.text = getString(R.string.game_stat_value, it) }
                }
                launch {
                    app.gameScores.observeStats().distinctUntilChanged().collect { stats ->
                        b.stars.text = getString(R.string.game_stat_value, stats.stars)
                        Achievements.featured(stats).forEachIndexed { index, achievement ->
                            val earned = achievement.isUnlocked(stats)
                            val card = cards[index]
                            card.medal.bind(achievement.id, earned)
                            card.title.text = achievement.title
                            card.status.setText(if (earned) R.string.badge_earned else R.string.badge_pending)
                            card.status.setTextColor(host.getColor(if (earned) R.color.success else R.color.text_tertiary))
                        }
                    }
                }
            }
        }
    }
}
