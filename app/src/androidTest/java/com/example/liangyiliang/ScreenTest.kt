package com.example.liangyiliang

import android.graphics.Bitmap
import com.example.liangyiliang.ui.settings.ReferenceFragment
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.liangyiliang.game.*
import com.example.liangyiliang.game.ui.AchievementsFragment
import com.example.liangyiliang.game.ui.SkinShopFragment
import com.example.liangyiliang.ui.calibration.CalibrationFragment
import com.example.liangyiliang.ui.home.FavoriteTools
import com.example.liangyiliang.ui.home.FavoritesFragment
import com.example.liangyiliang.ui.home.ModuleType
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScreenTest {
    // 默认只检查视图与返回栈。仅独立模拟器验收时传入 capture 参数生成截图。
    private val capture = InstrumentationRegistry.getArguments().getString("capture")
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun image(name: String, delay: Long = 650) {
        val prefix = capture ?: return
        require(prefix.matches(Regex("[a-z0-9]+")))
        SystemClock.sleep(delay)
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "screens")
            directory.mkdirs()
            File(directory, "$prefix-$name.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun typeNeedsWarmup(name: String) = name == "decibel" || name == "spectrum"

    @Test fun secondaryPagesKeepNavigationAndHeader() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun page(name: String, open: MainActivity.() -> Unit) {
                scenario.onActivity { host ->
                    host.open()
                    host.supportFragmentManager.executePendingTransactions()
                    assertEquals(View.GONE, host.findViewById<View>(R.id.bottomNav).visibility)
                }
                image(name, if (typeNeedsWarmup(name)) 1800 else 950)
                scenario.onActivity { host ->
                    val root = host.supportFragmentManager.findFragmentById(R.id.container)!!.requireView()
                    val back = root.findViewById<View>(R.id.btnBack) ?: root.findViewById(R.id.cancel)
                    assertTrue(back.hasOnClickListeners())
                    assertFalse(back.contentDescription.isNullOrBlank())
                    root.findViewById<TextView>(R.id.tvTitle)?.let { assertTrue(it.text.isNotBlank()) }
                    if (capture != null) assertTrue(back.isShown && back.height > 0)
                    assertTrue(host.supportFragmentManager.popBackStackImmediate())
                    assertTrue(host.findViewById<View>(R.id.bottomNav).isShown)
                }
            }
            image("home", 1200)
            ModuleType.entries.forEach { type -> page(type.key) { openModule(type) } }
            page("favorites") { open(FavoritesFragment.newInstance(FavoriteTools.defaults)) }
            page("calibration") { open(CalibrationFragment()) }
            for ((id, name) in listOf(R.id.navRecords to "history", R.id.navProfile to "profile", R.id.navExplore to "explore")) {
                scenario.onActivity { it.findViewById<View>(id).performClick() }
                image(name)
            }
            page("guide") { open(ReferenceFragment()) }
            page("privacy") { open(ReferenceFragment.privacy()) }
            page("modes") { open(GameCenterFragment()) }
            page("skins") { open(SkinShopFragment()) }
            page("badges") { open(AchievementsFragment()) }
            page("scores") { open(GameRecordsFragment()) }
            page("play") { open(GameFragment.newInstance(0, GameMode.SOLO, AiDifficulty.NORMAL)) }
        }
    }
}
