package com.example.liangyiliang

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.fragment.app.commitNow
import com.example.liangyiliang.databinding.ActivityMainBinding
import com.example.liangyiliang.game.GameHomeFragment
import com.example.liangyiliang.ui.altitude.AltitudeFragment
import com.example.liangyiliang.ui.calibration.CalibrationFragment
import com.example.liangyiliang.ui.compass.CompassFragment
import com.example.liangyiliang.ui.decibel.DecibelFragment
import com.example.liangyiliang.ui.env.EnvCheckFragment
import com.example.liangyiliang.ui.home.HomeFragment
import com.example.liangyiliang.ui.home.ModuleType
import com.example.liangyiliang.ui.lab.SensorLabFragment
import com.example.liangyiliang.ui.level.LevelFragment
import com.example.liangyiliang.ui.light.LightFragment
import com.example.liangyiliang.ui.records.RecordsFragment
import com.example.liangyiliang.ui.settings.SettingsFragment
import com.example.liangyiliang.ui.spectrum.SpectrumFragment
import com.example.liangyiliang.ui.torch.TorchFragment
import com.example.liangyiliang.util.CrashReporter

class MainActivity : AppCompatActivity() {

    private enum class Tab(val create: () -> Fragment) {
        MEASURE(::HomeFragment),
        EXPLORE(::GameHomeFragment),
        RECORDS(::RecordsFragment),
        PROFILE(::SettingsFragment)
    }

    private lateinit var binding: ActivityMainBinding
    private lateinit var tabs: Map<Tab, View>
    private var currentTab = Tab.MEASURE
    private var openingDetail = false
    private val backToHome = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = selectTab(Tab.MEASURE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_LiangYiLiang)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBars()
        tabs = mapOf(
            Tab.MEASURE to binding.navMeasure,
            Tab.EXPLORE to binding.navExplore,
            Tab.RECORDS to binding.navRecords,
            Tab.PROFILE to binding.navProfile
        )
        tabs.forEach { (tab, item) -> item.setOnClickListener { selectTab(tab) } }
        onBackPressedDispatcher.addCallback(this, backToHome)
        currentTab = Tab.entries.firstOrNull { it.name == savedInstanceState?.getString(KEY_TAB) }
            ?: Tab.MEASURE
        supportFragmentManager.addOnBackStackChangedListener {
            openingDetail = false
            syncChrome()
        }
        if (savedInstanceState == null) {
            supportFragmentManager.commitNow {
                add(R.id.container, currentTab.create(), currentTab.name)
            }
            showLastCrashDialog()
        }
        syncChrome()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(KEY_TAB, currentTab.name)
        super.onSaveInstanceState(outState)
    }

    // 根页不入栈。detach 保留 Fragment 和视图状态，销毁视图并取消其生命周期内的订阅。
    private fun selectTab(tab: Tab) {
        val fm = supportFragmentManager
        if (fm.isStateSaved || openingDetail || fm.backStackEntryCount != 0 || currentTab == tab) return
        val previous = fm.findFragmentById(R.id.container) ?: return
        val next = fm.findFragmentByTag(tab.name)
        fm.commitNow {
            setReorderingAllowed(true)
            // 同一帧内连续切换时，中间页尚未绘制，无需为其延迟销毁视图。
            if (motionEnabled()) {
                val exit = if (previous.view?.isLaidOut == true) R.anim.fade_out else 0
                setCustomAnimations(R.anim.fade_in, exit)
            }
            detach(previous)
            if (next == null) add(R.id.container, tab.create(), tab.name) else attach(next)
        }
        currentTab = tab
        syncChrome()
    }

    private fun syncChrome() {
        val atRoot = supportFragmentManager.backStackEntryCount == 0
        backToHome.isEnabled = atRoot && currentTab != Tab.MEASURE
        tabs.forEach { (tab, item) -> item.isSelected = currentTab == tab }
        binding.bottomNav.isVisible = atRoot
        ViewCompat.requestApplyInsets(binding.root)
    }

    // 详情使用 BottomSheet，保留列表高度，关闭后不改变原滚动位置。
    fun showRecordDetail(showing: Boolean) {
        if (currentTab == Tab.RECORDS && supportFragmentManager.backStackEntryCount == 0) {
            binding.bottomNav.visibility = if (showing) View.INVISIBLE else View.VISIBLE
        }
    }

    private fun showLastCrashDialog() {
        lifecycleScope.launch {
            val report = withContext(Dispatchers.IO) { CrashReporter.lastCrash(applicationContext) }
            if (report != null && !isFinishing) displayCrash(report)
        }
    }

    private var crashDialog: androidx.appcompat.app.AlertDialog? = null

    override fun onDestroy() {
        crashDialog?.dismiss()
        crashDialog = null
        super.onDestroy()
    }

    private fun displayCrash(report: String) {
        val density = resources.displayMetrics.density
        val scrollView = ScrollView(this).apply {
            val pad = (20 * density).toInt()
            setPadding(pad, pad / 2, pad, 0)
        }
        val textView = TextView(this).apply {
            text = report
            textSize = 13f
            setTextIsSelectable(true)
        }
        scrollView.addView(textView)

        crashDialog = MaterialAlertDialogBuilder(this)
            .setTitle("检测到上次闪退")
            .setView(scrollView)
            .setCancelable(false)
            .setPositiveButton("复制日志") { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("crash log", report))
                Toast.makeText(this, "日志已复制，分享前请检查内容", Toast.LENGTH_LONG).show()
                lifecycleScope.launch(Dispatchers.IO) { CrashReporter.clear(applicationContext) }
            }
            .setNegativeButton("关闭") { _, _ -> lifecycleScope.launch(Dispatchers.IO) { CrashReporter.clear(applicationContext) } }
            .show()
    }

    private fun applySystemBars() {
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }
        // API 24–25 的系统导航按钮只能显示为白色。
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            window.navigationBarColor = getColor(android.R.color.black)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { root, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            // 底部只分配一次，根页的导航背景延伸到手势区。
            root.setPadding(safe.left, safe.top, safe.right, if (binding.bottomNav.isGone) safe.bottom else 0)
            binding.bottomNav.updatePadding(bottom = safe.bottom)
            insets
        }
    }

    fun open(fragment: Fragment) {
        when (fragment) {
            is HomeFragment -> return selectTab(Tab.MEASURE)
            is GameHomeFragment -> return selectTab(Tab.EXPLORE)
            is RecordsFragment -> return openRecords()
            is SettingsFragment -> return openSettings()
        }
        val fm = supportFragmentManager
        if (fm.isStateSaved || openingDetail) return
        // 同一帧重复点击时，等待上一次异步 replace 入栈后再接受新操作。
        openingDetail = true
        fm.commit {
            setReorderingAllowed(true)
            if (motionEnabled()) setCustomAnimations(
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

    private fun motionEnabled() = android.provider.Settings.Global.getFloat(
        contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
    ) > 0f && android.provider.Settings.Global.getFloat(
        contentResolver, android.provider.Settings.Global.TRANSITION_ANIMATION_SCALE, 1f
    ) > 0f

    fun showHistoryFromTool(type: com.example.liangyiliang.data.RecordType = com.example.liangyiliang.data.RecordType.LUX) {
        val fm = supportFragmentManager
        if (!fm.isStateSaved && !openingDetail && fm.popBackStackImmediate()) {
            openRecords()
            (fm.findFragmentById(R.id.container) as? RecordsFragment)?.showType(type)
        }
    }

    fun openMeasure() = selectTab(Tab.MEASURE)

    fun openRecords() = selectTab(Tab.RECORDS)

    fun openSettings() = selectTab(Tab.PROFILE)

    fun openCalibration() = open(CalibrationFragment())

    private companion object {
        const val KEY_TAB = "main_tab"
    }
}
