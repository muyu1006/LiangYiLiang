package com.example.liangyiliang.ui.home

import android.hardware.Sensor
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.isEmpty
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.liangyiliang.LiangApp
import com.example.liangyiliang.MainActivity
import com.example.liangyiliang.R
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.databinding.FragmentHomeBinding
import com.example.liangyiliang.databinding.ItemFavoriteBinding
import com.example.liangyiliang.databinding.ItemModuleCardBinding
import com.example.liangyiliang.sensor.DeviceSensors
import com.example.liangyiliang.ui.env.EnvironmentGrade
import com.example.liangyiliang.ui.records.extraJson
import com.example.liangyiliang.util.Format
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class HomeFragment : Fragment(R.layout.fragment_home) {
    private var favorites: List<ModuleType>? = null
    private var lastReportId: Long? = null
    private val gap get() = resources.getDimensionPixelSize(R.dimen.space_8)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentHomeBinding.bind(view)
        val activity = requireActivity() as MainActivity
        val items = ModuleCatalog.build(requireContext()).associateBy { it.type }
        b.btnSettings.setOnClickListener { activity.openSettings() }
        b.editFavorites.isEnabled = favorites != null
        b.editFavorites.setOnClickListener {
            favorites?.let { activity.open(FavoritesFragment.newInstance(it)) }
        }
        buildSensorChips(b.sensorRow)
        val env = items.getValue(ModuleType.ENV_CHECK)
        b.environmentCard.setOnClickListener { open(env) }
        fun populate(row: LinearLayout, vararg types: ModuleType) {
            types.forEach { type ->
                val item = items.getValue(type)
                val card = ItemModuleCardBinding.inflate(layoutInflater, row, false)
                card.title.text = item.title
                card.icon.wide = true
                card.icon.type = type
                card.desc.text = item.reason
                card.desc.isVisible = !item.available
                if (!item.available) {
                    card.icon.alpha = 0.4f
                    card.title.setTextColor(requireContext().getColor(R.color.text_tertiary))
                }
                card.root.setOnClickListener { open(item) }
                addCard(row, card.root)
            }
        }
        populate(b.soundRow, ModuleType.DECIBEL, ModuleType.SPECTRUM)
        populate(b.spaceRow, ModuleType.LEVEL, ModuleType.COMPASS, ModuleType.ALTITUDE)
        populate(b.assistRow, ModuleType.LIGHT, ModuleType.TORCH)
        favorites?.let { showFavorites(b, items, it) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    LiangApp.instance.prefs.favoriteTools.map(FavoriteTools::decode).distinctUntilChanged().collect {
                        if (it != favorites || b.favorites.isEmpty()) showFavorites(b, items, it)
                        favorites = it
                        b.editFavorites.isEnabled = true
                    }
                }
                launch {
                    LiangApp.instance.records.latestEnvironment.distinctUntilChanged().collect {
                        showEnvironment(b, env, it)
                    }
                }
            }
        }
    }

    private fun open(item: ModuleItem) {
        if (item.available) (requireActivity() as MainActivity).openModule(item.type)
        else Toast.makeText(requireContext(), item.reason, Toast.LENGTH_SHORT).show()
    }

    private fun addCard(row: LinearLayout, child: View) {
        row.addView(child)
        if (row.childCount > 1) child.updateLayoutParams<LinearLayout.LayoutParams> { marginStart = gap }
    }

    private fun showFavorites(b: FragmentHomeBinding, items: Map<ModuleType, ModuleItem>, tools: List<ModuleType>) {
        val box = b.favorites
        box.removeAllViews()
        if (tools.isEmpty()) {
            val add = layoutInflater.inflate(R.layout.button_secondary, box, false) as TextView
            add.setText(R.string.favorites_empty)
            add.setOnClickListener { b.editFavorites.performClick() }
            box.addView(add)
            return
        }
        val columns = if (resources.configuration.screenWidthDp < 320) 3 else 4
        tools.chunked(columns).forEachIndexed { index, group ->
            val row = LinearLayout(requireContext()).apply { isBaselineAligned = false }
            box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { if (index > 0) topMargin = gap })
            group.forEach { type ->
                val item = items.getValue(type)
                val card = ItemFavoriteBinding.inflate(layoutInflater, row, false)
                card.icon.type = type
                card.title.text = item.title
                if (!item.available) {
                    card.icon.alpha = 0.4f
                    card.title.setTextColor(requireContext().getColor(R.color.text_tertiary))
                    card.root.contentDescription = listOf(item.title, item.reason).joinToString("，")
                }
                card.root.setOnClickListener { open(item) }
                addCard(row, card.root)
            }
            repeat(columns - group.size) {
                addCard(row, Space(requireContext()).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f) })
            }
        }
    }

    private fun showEnvironment(b: FragmentHomeBinding, item: ModuleItem, record: RecordEntity?) {
        val score = record?.value?.takeIf { it in 0.0..100.0 }?.roundToInt()
        val grade = score?.let(EnvironmentGrade::forScore)
        val color = requireContext().getColor(grade?.color ?: R.color.accent)
        val details = record?.extraJson()
        b.envDescription.setText(when {
            details == null || score == null -> R.string.home_env_desc
            details.optBoolean("hasLight") && !details.optBoolean("hasAudio", true) -> R.string.env_only_light
            details.optBoolean("hasAudio") && !details.optBoolean("hasLight", true) -> R.string.env_only_noise
            else -> R.string.home_env_desc
        })
        b.envTime.isVisible = score != null
        b.envScore.text = score?.toString() ?: getString(R.string.home_env_empty_ring)
        b.envRing.show(score, color, record?.id != lastReportId)
        lastReportId = record?.id
        b.envResult.setTextColor(color)
        if (record != null && score != null && grade != null) {
            b.envResult.text = getString(R.string.home_env_result, score, getString(grade.label))
            b.envTime.text = getString(R.string.home_env_time, Format.time(record.createdAt))
        } else {
            b.envResult.text = item.reason ?: getString(R.string.home_env_none)
        }
        if (!item.available) b.environmentCard.alpha = 0.65f
    }

    private fun buildSensorChips(row: LinearLayout) {
        val context = requireContext()
        val chips = listOf(
            R.string.sensor_mic to DeviceSensors.hasMicrophone(context),
            R.string.lab_name_accel to DeviceSensors.hasAccelerometer(context),
            R.string.lab_name_mag to DeviceSensors.hasMagnetometer(context),
            R.string.lab_name_light to DeviceSensors.hasLight(context),
            R.string.sensor_pressure to DeviceSensors.hasSensor(context, Sensor.TYPE_PRESSURE),
            R.string.sensor_flash to DeviceSensors.hasFlash(context)
        )
        val accents = mapOf(
            R.string.sensor_mic to R.color.accent, R.string.lab_name_accel to R.color.success,
            R.string.lab_name_mag to R.color.secondary, R.string.lab_name_light to R.color.amber,
            R.string.sensor_pressure to R.color.violet, R.string.sensor_flash to R.color.amber
        )
        val small = resources.getDimensionPixelSize(R.dimen.space_4)
        chips.forEach { (label, ok) ->
            val chip = TextView(context).apply {
                setText(label)
                setTextAppearance(R.style.Text_Tag)
                setBackgroundResource(R.drawable.bg_pill)
                if (!ok) setTextColor(context.getColor(R.color.text_tertiary))
                setCompoundDrawablesRelativeWithIntrinsicBounds(if (ok) R.drawable.dot_ok else R.drawable.dot_off, 0, 0, 0)
                if (ok) compoundDrawablesRelative[0].mutate().setTint(context.getColor(accents.getValue(label)))
                compoundDrawablePadding = small
                setPadding(gap, small, gap, small)
                contentDescription = getString(if (ok) R.string.hardware_present else R.string.hardware_absent, text)
                setOnClickListener {
                    Toast.makeText(context, getString(R.string.hardware_detail, contentDescription,
                        getString(R.string.hardware_hint)), Toast.LENGTH_SHORT).show()
                }
            }
            addCard(row, chip)
        }
    }
}
