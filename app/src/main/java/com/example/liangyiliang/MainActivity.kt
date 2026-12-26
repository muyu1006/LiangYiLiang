package com.example.liangyiliang

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.commit
import androidx.fragment.app.commitNow
import com.example.liangyiliang.databinding.ActivityMainBinding
import com.example.liangyiliang.ui.altitude.AltitudeFragment
import com.example.liangyiliang.ui.calibration.CalibrationFragment
import com.example.liangyiliang.ui.compass.CompassFragment
import com.example.liangyiliang.ui.decibel.DecibelFragment
import com.example.liangyiliang.ui.env.EnvCheckFragment
import com.example.liangyiliang.game.GameCenterFragment
import com.example.liangyiliang.game.GameHomeFragment
import com.example.liangyiliang.ui.home.HomeFragment
import com.example.liangyiliang.ui.lab.SensorLabFragment
import com.example.liangyiliang.ui.home.ModuleType
import com.example.liangyiliang.ui.level.LevelFragment
import com.example.liangyiliang.ui.light.LightFragment
import com.example.liangyiliang.ui.records.RecordsFragment
import com.example.liangyiliang.ui.settings.SettingsFragment
import com.example.liangyiliang.ui.spectrum.SpectrumFragment
import com.example.liangyiliang.ui.torch.TorchFragment
import com.example.liangyiliang.util.CrashReporter

/**
 * 单 Activity 多 Fragment：底部导航承载“量一量”和“体感乐园”两个顶层页，
 * 各模块继续沿用原有的二级页面与返回栈。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var currentTab = Tab.MEASURE

    private enum class Tab { MEASURE, GAME }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBars()
        currentTab = savedInstanceState?.getString(KEY_TAB)
            ?.let { saved -> Tab.entries.firstOrNull { it.name == saved } }
            ?: Tab.MEASURE

        if (savedInstanceState == null) {
            // 同步挂载首屏，确保随后同步底部导航时已经能找到顶层 Fragment。
            supportFragmentManager.commitNow {
                replace(R.id.container, rootFragment(currentTab))
            }
            showLastCrashDialog()
        }

        binding.navMeasure.setOnClickListener { selectTab(Tab.MEASURE) }
        binding.navGame.setOnClickListener { selectTab(Tab.GAME) }
        supportFragmentManager.addOnBackStackChangedListener { syncChrome() }
        syncChrome()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(KEY_TAB, currentTab.name)
        super.onSaveInstanceState(outState)
    }

    private fun rootFragment(tab: Tab): Fragment = when (tab) {
        Tab.MEASURE -> HomeFragment()
        Tab.GAME -> GameHomeFragment()
    }

    /** 底部导航只切换两个顶层页；切换时清空旧页面的子页面栈。 */
    private fun selectTab(tab: Tab) {
        if (tab == currentTab && supportFragmentManager.backStackEntryCount == 0) return
        currentTab = tab
        supportFragmentManager.popBackStackImmediate(
            null,
            FragmentManager.POP_BACK_STACK_INCLUSIVE
        )
        supportFragmentManager.beginTransaction()
            .setCustomAnimations(R.anim.fade_in, R.anim.fade_out)
            .replace(R.id.container, rootFragment(tab))
            .commitNow()
        syncChrome()
    }

    /** 只有两个顶层页显示底部导航，进入测量或游戏子页时让出完整内容区。 */
    private fun syncChrome() {
        val current = supportFragmentManager.findFragmentById(R.id.container)
        val atRoot = current is HomeFragment || current is GameHomeFragment
        binding.bottomNav.visibility = if (atRoot) View.VISIBLE else View.GONE
        if (current is HomeFragment) currentTab = Tab.MEASURE
        if (current is GameHomeFragment) currentTab = Tab.GAME

        styleTab(
            binding.ivNavMeasure, binding.tvNavMeasure,
            selected = currentTab == Tab.MEASURE
        )
        styleTab(
            binding.ivNavGame, binding.tvNavGame,
            selected = currentTab == Tab.GAME
        )
    }

    private fun styleTab(icon: ImageView, label: TextView, selected: Boolean) {
        val color = ContextCompat.getColor(
            this,
            if (selected) R.color.accent else R.color.text_tertiary
        )
        icon.setColorFilter(color)
        label.setTextColor(color)
        label.typeface = Typeface.create(
            "sans-serif-medium",
            if (selected) Typeface.BOLD else Typeface.NORMAL
        )
    }

    private fun showLastCrashDialog() {
        val report = CrashReporter.lastCrash(this) ?: return
        val density = resources.displayMetrics.density
        val scrollView = ScrollView(this).apply {
            val pad = (20 * density).toInt()
            setPadding(pad, pad / 2, pad, 0)
        }
        val textView = TextView(this).apply {
            text = report
            textSize = 11f
            setTextIsSelectable(true)
        }
        scrollView.addView(textView)

        AlertDialog.Builder(this)
            .setTitle("检测到上次闪退")
            .setView(scrollView)
            .setCancelable(false)
            .setPositiveButton("复制日志") { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("crash log", report))
                Toast.makeText(this, "日志已复制，发给开发者即可", Toast.LENGTH_LONG).show()
                CrashReporter.clear(this)
            }
            .setNegativeButton("关闭") { _, _ -> CrashReporter.clear(this) }
            .show()
    }

    private fun applySystemBars() {
        val night = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }
    }

    fun open(fragment: Fragment) {
        supportFragmentManager.commit {
            setCustomAnimations(
                R.anim.slide_in_right,
                R.anim.fade_out,
                R.anim.fade_in,
                R.anim.slide_out_right
            )
            replace(R.id.container, fragment)
            addToBackStack(null)
        }
    }

    fun openModule(type: ModuleType) {
        val fragment: Fragment = when (type) {
            ModuleType.DECIBEL -> DecibelFragment()
            ModuleType.ENV_CHECK -> EnvCheckFragment()
            ModuleType.LEVEL -> LevelFragment()
            ModuleType.COMPASS -> CompassFragment()
            ModuleType.SPECTRUM -> SpectrumFragment()
            ModuleType.LIGHT -> LightFragment()
            ModuleType.ALTITUDE -> AltitudeFragment()
            ModuleType.TORCH -> TorchFragment()
            ModuleType.SENSOR_LAB -> SensorLabFragment()
        }
        open(fragment)
    }

    fun openRecords() = open(RecordsFragment())

    fun openSettings() = open(SettingsFragment())

    fun openCalibration() = open(CalibrationFragment())

    private companion object {
        const val KEY_TAB = "main_tab"
    }
}
