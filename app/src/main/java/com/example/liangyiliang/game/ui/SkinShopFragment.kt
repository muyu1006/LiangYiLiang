package com.example.liangyiliang.game.ui

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.R
import com.example.liangyiliang.game.skin.BallSkin
import com.example.liangyiliang.game.skin.BallSkins
import kotlinx.coroutines.launch

/** 皮肤商店：金币购买、装备小球皮肤。 */
class SkinShopFragment : Fragment() {

    private var listContainer: LinearLayout? = null
    private var balanceValue: TextView? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val (root, content) = GameUi.page(this, getString(R.string.game_shop))
        val context = requireContext()

        // 余额面板
        val balancePanel = LinearLayout(context).apply {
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
            addView(GameUi.label(context, "我的金币", 13f))
            addView(
                GameUi.label(context, "对局与成就均可获得金币", 12f, R.color.text_tertiary).apply {
                    setPadding(0, GameUi.dp(context, 4), 0, 0)
                }
            )
        }
        val value = TextView(context).apply {
            textSize = 24f
            setTextColor(ContextCompat.getColor(context, R.color.amber))
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        }
        balanceValue = value
        balancePanel.addView(labelCol)
        balancePanel.addView(value)
        content.addView(balancePanel)

        content.addView(GameUi.label(context, "选择外观", 13f).apply {
            setPadding(0, GameUi.dp(context, 20), 0, GameUi.dp(context, 8))
        })

        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        listContainer = list
        content.addView(list)

        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                LiangApp.instance.profile.balance.collect { coins ->
                    balanceValue?.text = getString(R.string.game_stat_value, coins)
                    renderSkins()
                }
            }
        }
    }

    private fun renderSkins() {
        val box = listContainer ?: return
        val context = requireContext()
        val profile = LiangApp.instance.profile
        box.removeAllViews()

        BallSkins.all.forEach { skin ->
            val owned = profile.ownsSkin(skin.id)
            val selected = profile.selectedSkinId == skin.id

            val card = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(
                    if (selected) R.drawable.bg_chip_selected else R.drawable.bg_card
                )
                setPadding(
                    GameUi.dp(context, 14), GameUi.dp(context, 12),
                    GameUi.dp(context, 14), GameUi.dp(context, 12)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = GameUi.dp(context, 10) }
            }

            val preview = SkinPreviewView(context).apply {
                this.skin = skin
                layoutParams = LinearLayout.LayoutParams(
                    GameUi.dp(context, 50), GameUi.dp(context, 50)
                )
            }

            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply {
                        marginStart = GameUi.dp(context, 12)
                        marginEnd = GameUi.dp(context, 8)
                    }
            }
            val name = TextView(context).apply {
                text = skin.name
                textSize = 15f
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            }
            val desc = TextView(context).apply {
                text = getString(if (owned) R.string.skin_ready else R.string.skin_buy, skin.description)
                textSize = 12f
                setTextColor(ContextCompat.getColor(context, R.color.text_tertiary))
                setPadding(0, GameUi.dp(context, 5), 0, 0)
            }
            textCol.addView(name)
            textCol.addView(desc)

            val action = when {
                selected -> GameUi.button(context, "使用中", false).apply {
                    alpha = 0.65f
                    isClickable = false
                }
                owned -> GameUi.button(context, "装备", false)
                else -> GameUi.button(context, "${skin.price} 金币", true)
            }
            if (!selected) action.setOnClickListener { onAction(skin) }

            card.addView(preview)
            card.addView(textCol)
            card.addView(action)
            box.addView(card)
        }
    }

    private fun onAction(skin: BallSkin) {
        val profile = LiangApp.instance.profile
        when {
            profile.selectedSkinId == skin.id -> Unit
            profile.ownsSkin(skin.id) -> {
                profile.selectSkin(skin.id)
                Toast.makeText(requireContext(), "已装备「${skin.name}」", Toast.LENGTH_SHORT).show()
                renderSkins()
            }
            else -> {
                val ok = profile.buySkin(skin.id, skin.price)
                if (ok) {
                    Toast.makeText(
                        requireContext(),
                        "购买成功，已装备「${skin.name}」",
                        Toast.LENGTH_SHORT
                    ).show()
                    renderSkins()
                } else {
                    Toast.makeText(
                        requireContext(),
                        "金币不足，再玩几局或完成成就攒金币吧",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        listContainer = null
        balanceValue = null
    }
}
