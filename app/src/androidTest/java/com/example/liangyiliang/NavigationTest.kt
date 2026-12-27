package com.example.liangyiliang

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.game.GameCenterFragment
import com.example.liangyiliang.game.GameFragment
import com.example.liangyiliang.game.GameHomeFragment
import com.example.liangyiliang.game.GameMode
import com.example.liangyiliang.game.GameRecordsFragment
import com.example.liangyiliang.game.profile.Achievements
import com.example.liangyiliang.game.skin.BallSkins
import com.example.liangyiliang.game.ui.AchievementsFragment
import com.example.liangyiliang.game.ui.SkinShopFragment
import com.example.liangyiliang.ui.altitude.AltitudeFragment
import com.example.liangyiliang.ui.calibration.CalibrationFragment
import com.example.liangyiliang.ui.compass.CompassFragment
import com.example.liangyiliang.ui.decibel.DecibelFragment
import com.example.liangyiliang.ui.env.EnvCheckFragment
import com.example.liangyiliang.ui.home.FavoriteTools
import com.example.liangyiliang.ui.home.FavoritesFragment
import com.example.liangyiliang.ui.home.HomeFragment
import com.example.liangyiliang.ui.home.ModuleCatalog
import com.example.liangyiliang.ui.home.ModuleType
import com.example.liangyiliang.ui.lab.LessonDialog
import com.example.liangyiliang.ui.lab.SensorLabFragment
import com.example.liangyiliang.ui.level.LevelFragment
import com.example.liangyiliang.ui.light.LightFragment
import com.example.liangyiliang.ui.records.Category
import com.example.liangyiliang.ui.records.MaintenanceFragment
import com.example.liangyiliang.ui.records.RecordAdapter
import com.example.liangyiliang.ui.records.RecordRow
import com.example.liangyiliang.ui.records.RecordsFragment
import com.example.liangyiliang.ui.settings.DeviceInfo
import com.example.liangyiliang.ui.settings.SettingsFragment
import com.example.liangyiliang.ui.spectrum.SpectrumFragment
import com.example.liangyiliang.ui.torch.TorchFragment
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationTest {
    private val roots = mapOf(
        R.id.navMeasure to HomeFragment::class.java,
        R.id.navExplore to GameHomeFragment::class.java,
        R.id.navRecords to RecordsFragment::class.java,
        R.id.navProfile to SettingsFragment::class.java
    )

    private fun launch() = ActivityScenario.launch(MainActivity::class.java)

    private fun ActivityScenario<MainActivity>.onMain(block: MainActivity.() -> Unit) {
        onActivity { it.block() }
    }

    private fun MainActivity.tap(id: Int) {
        assertTrue(findViewById<View>(id).performClick())
        supportFragmentManager.executePendingTransactions()
    }

    private fun MainActivity.back() {
        onBackPressedDispatcher.onBackPressed()
        supportFragmentManager.executePendingTransactions()
    }

    private fun MainActivity.checkPage(type: Class<out Fragment>, depth: Int) {
        val fm = supportFragmentManager
        assertEquals(depth, fm.backStackEntryCount)
        assertEquals(type, fm.findFragmentById(R.id.container)!!.javaClass)
        assertEquals(1, fm.fragments.count { it.isResumed })
        assertEquals(if (depth == 0) View.VISIBLE else View.GONE, findViewById<View>(R.id.bottomNav).visibility)
    }

    private fun MainActivity.checkTab(id: Int) {
        checkPage(roots.getValue(id), 0)
        assertNull(supportFragmentManager.findFragmentById(R.id.container)!!.view!!.findViewById<View>(R.id.btnBack))
        for (item in roots.keys) {
            val label = findViewById<TextView>(item)
            assertEquals(item == id, label.isSelected)
            assertEquals(getColor(if (item == id) R.color.accent else R.color.navigation_unselected), label.currentTextColor)
        }
    }

    @Test fun launchSwitchAndReselect() {
        launch().use { scenario ->
            scenario.onMain {
                checkTab(R.id.navMeasure)
                for (id in roots.keys) {
                    tap(id)
                    checkTab(id)
                    val page = supportFragmentManager.findFragmentById(R.id.container)
                    tap(id)
                    assertSame(page, supportFragmentManager.findFragmentById(R.id.container))
                    checkTab(id)
                }
            }
        }
    }

    @Test fun rapidSwitchReusesRootsAndStopsInactiveViews() {
        launch().use { scenario ->
            scenario.onMain {
                val pages = mutableMapOf<Int, Fragment>()
                repeat(5) {
                    for (id in roots.keys) {
                        tap(id)
                        val current = supportFragmentManager.findFragmentById(R.id.container)!!
                        assertSame(pages.getOrPut(id) { current }, current)
                        checkTab(id)
                    }
                }
                for ((id, page) in pages) if (id != R.id.navProfile) {
                    assertNull(page.view)
                    assertEquals(Lifecycle.State.CREATED, page.lifecycle.currentState)
                }
                assertEquals(1, findViewById<ViewGroup>(R.id.container).childCount)
            }
        }
    }

    @Test fun shortcutsAndSystemBackNeverStackRoots() {
        launch().use { scenario ->
            scenario.onMain {
                openRecords()
                checkTab(R.id.navRecords)
                back()
                checkTab(R.id.navMeasure)
                for ((shortcut, tab) in listOf(R.id.navRecords to R.id.navRecords,
                    R.id.btnSettings to R.id.navProfile, R.id.navExplore to R.id.navExplore)) {
                    tap(shortcut)
                    checkTab(tab)
                    back()
                    checkTab(R.id.navMeasure)
                }
            }
        }
    }

    @Test fun simultaneousToolClicksPushOnlyOnce() {
        launch().use { scenario ->
            scenario.onMain {
                repeat(3) { openModule(ModuleType.LEVEL) }
                supportFragmentManager.executePendingTransactions()
                checkPage(LevelFragment::class.java, 1)
                tap(R.id.btnBack)
                checkTab(R.id.navMeasure)
            }
        }
    }

    @Test fun exploreOpensLabThenGameCenter() {
        launch().use { scenario ->
            scenario.onMain {
                tap(R.id.navExplore)
                tap(R.id.openLab)
                checkPage(SensorLabFragment::class.java, 1)
                back()
                checkTab(R.id.navExplore)
                tap(R.id.startGame)
                checkPage(GameCenterFragment::class.java, 1)
            }
            scenario.await { it.findViewById<ViewGroup>(R.id.levelContainer).childCount > 0 }
            scenario.onMain {
                assertTrue(findViewById<ViewGroup>(R.id.levelContainer).getChildAt(0).performClick())
                supportFragmentManager.executePendingTransactions()
                checkPage(GameFragment::class.java, 2)
                back()
                checkPage(GameCenterFragment::class.java, 1)
                back()
                checkTab(R.id.navExplore)
            }
        }
    }

    @Test fun categoryCardsRouteToAvailableTools() {
        launch().use { scenario ->
            // 在 onResume 前验证目标页面，避免设备权限对话框打断导航测试。
            scenario.moveToState(Lifecycle.State.STARTED)
            scenario.onMain {
                val available = ModuleCatalog.build(this).associate { it.type to it.available }
                fun verify(card: View, type: ModuleType, target: Class<out Fragment>) {
                    assertTrue(card.performClick())
                    val fm = supportFragmentManager
                    fm.executePendingTransactions()
                    if (available.getValue(type)) {
                        assertEquals(target, fm.findFragmentById(R.id.container)!!.javaClass)
                        assertTrue(fm.popBackStackImmediate())
                    }
                    assertEquals(0, fm.backStackEntryCount)
                    assertTrue(fm.findFragmentById(R.id.container) is HomeFragment)
                }
                fun card(row: Int, index: Int) = findViewById<ViewGroup>(row).getChildAt(index)
                verify(findViewById(R.id.environmentCard), ModuleType.ENV_CHECK, EnvCheckFragment::class.java)
                verify(card(R.id.soundRow, 0), ModuleType.DECIBEL, DecibelFragment::class.java)
                verify(card(R.id.soundRow, 1), ModuleType.SPECTRUM, SpectrumFragment::class.java)
                verify(card(R.id.spaceRow, 0), ModuleType.LEVEL, LevelFragment::class.java)
                verify(card(R.id.spaceRow, 1), ModuleType.COMPASS, CompassFragment::class.java)
                verify(card(R.id.spaceRow, 2), ModuleType.ALTITUDE, AltitudeFragment::class.java)
                verify(card(R.id.assistRow, 0), ModuleType.LIGHT, LightFragment::class.java)
                verify(card(R.id.assistRow, 1), ModuleType.TORCH, TorchFragment::class.java)
            }
        }
    }

    @Test fun exploreShortcutsModesAndLessonsReturnToSamePage() {
        launch().use { scenario ->
            scenario.onMain {
                tap(R.id.navExplore)
                for ((id, target) in listOf(R.id.shop to SkinShopFragment::class.java,
                    R.id.achievements to AchievementsFragment::class.java,
                    R.id.history to GameRecordsFragment::class.java,
                    R.id.allBadges to AchievementsFragment::class.java)) {
                    tap(id)
                    checkPage(target, 1)
                    back()
                    checkTab(R.id.navExplore)
                }
                tap(R.id.startGame)
                checkPage(GameCenterFragment::class.java, 1)
                val modes = findViewById<ViewGroup>(R.id.modeGroup)
                for ((index, mode) in GameMode.entries.withIndex()) {
                    assertTrue(modes.getChildAt(index).performClick())
                    assertTrue(modes.getChildAt(index).isSelected)
                    assertEquals(mode == GameMode.VS_AI, findViewById<View>(R.id.diffRow).visibility == View.VISIBLE)
                }
                back()
                checkTab(R.id.navExplore)
                val child = supportFragmentManager.findFragmentById(R.id.container)!!.childFragmentManager
                val lessons = findViewById<ViewGroup>(R.id.lessons)
                assertEquals(3, lessons.childCount)
                repeat(6) { index ->
                    val row = lessons.getChildAt(index / 2) as ViewGroup
                    assertTrue(row.getChildAt(index % 2).performClick())
                    child.executePendingTransactions()
                    val dialog = child.findFragmentByTag("lesson") as LessonDialog
                    assertTrue(dialog.requireDialog().isShowing)
                    dialog.dismissNow()
                    assertNull(child.findFragmentByTag("lesson"))
                }
            }
        }
    }

    @Test fun exploreReadsCurrentAssetsAndBadgesOnReturn() {
        val app = LiangApp.instance
        launch().use { scenario ->
            val stats = runBlocking { app.gameScores.statsOnce() }
            scenario.onMain {
                tap(R.id.navExplore)
                tap(R.id.shop)
                back()
            }
            scenario.await { it.findViewById<TextView>(R.id.stars).text.isNotEmpty() }
            scenario.onMain {
                fun checkStat(id: Int, value: Int) =
                    assertEquals(getString(R.string.game_stat_value, value), findViewById<TextView>(id).text.toString())
                checkStat(R.id.stars, stats.stars)
                checkStat(R.id.balance, app.profile.balance.value)
                checkStat(R.id.skinCount, BallSkins.all.count { app.profile.ownsSkin(it.id) })
                val badges = findViewById<ViewGroup>(R.id.badges)
                Achievements.featured(stats).forEachIndexed { index, badge ->
                    val card = badges.getChildAt(index)
                    assertEquals(badge.title, card.findViewById<TextView>(R.id.title).text.toString())
                    val label = if (badge.isUnlocked(stats)) R.string.badge_earned else R.string.badge_pending
                    assertEquals(getString(label), card.findViewById<TextView>(R.id.status).text.toString())
                }
                assertTrue(badges.getChildAt(0).performClick())
                supportFragmentManager.executePendingTransactions()
                checkPage(AchievementsFragment::class.java, 1)
            }
        }
    }

    @Test fun favoritesCancelSaveRelaunchAndReset() {
        val prefs = LiangApp.instance.prefs
        val before = runBlocking { prefs.favoriteTools.first() }
        fun ActivityScenario<MainActivity>.openEditor() {
            await { it.findViewById<View>(R.id.editFavorites).isEnabled }
            onMain { tap(R.id.editFavorites) }
            await { it.findViewById<RecyclerView>(R.id.editorList).findViewHolderForAdapterPosition(2) != null }
        }
        try {
            runBlocking { prefs.setFavoriteTools("level") }
            launch().use { scenario ->
                scenario.openEditor()
                scenario.onMain {
                    tap(R.id.reset)
                    tap(R.id.cancel)
                }
                assertEquals("level", runBlocking { prefs.favoriteTools.first() })
                scenario.openEditor()
                scenario.onMain {
                    val list = findViewById<RecyclerView>(R.id.editorList)
                    list.findViewHolderForAdapterPosition(1)!!.itemView.performClick()
                    tap(R.id.save)
                }
                scenario.await { it.findViewById<View>(R.id.favorites) != null }
                assertEquals("", runBlocking { prefs.favoriteTools.first() })
            }
            launch().use { scenario ->
                scenario.openEditor()
                scenario.onMain {
                    findViewById<RecyclerView>(R.id.editorList).findViewHolderForAdapterPosition(2)!!.itemView.performClick()
                    tap(R.id.save)
                }
                scenario.await { it.findViewById<View>(R.id.favorites) != null }
                assertEquals("decibel", runBlocking { prefs.favoriteTools.first() })
            }
            launch().use { scenario ->
                scenario.await {
                    val box = it.findViewById<ViewGroup>(R.id.favorites)
                    it.findViewById<View>(R.id.editFavorites).isEnabled && box.height > 0
                }
                scenario.onMain {
                    val row = findViewById<ViewGroup>(R.id.favorites).getChildAt(0) as ViewGroup
                    assertTrue(row.height >= resources.getDimensionPixelSize(R.dimen.touch_target))
                    assertEquals(getString(R.string.module_decibel),
                        row.getChildAt(0).findViewById<TextView>(R.id.title).text.toString())
                }
                scenario.openEditor()
                scenario.onMain {
                    tap(R.id.reset)
                    tap(R.id.save)
                }
                scenario.await { it.findViewById<View>(R.id.favorites) != null }
                assertEquals(FavoriteTools.encode(FavoriteTools.defaults), runBlocking { prefs.favoriteTools.first() })
            }
        } finally {
            runBlocking { prefs.setFavoriteTools(before) }
        }
    }

    @Test fun recreationInCalibrationPreservesParent() {
        launch().use { scenario ->
            scenario.onActivity {
                it.tap(R.id.navProfile)
                it.tap(R.id.rowCalibration)
                it.checkPage(CalibrationFragment::class.java, 1)
            }
            scenario.recreate()
            scenario.onActivity {
                it.checkPage(CalibrationFragment::class.java, 1)
                it.back()
                it.checkTab(R.id.navProfile)
                it.back()
                it.checkTab(R.id.navMeasure)
            }
        }
    }

    @Test fun filterSurvivesTabSwitchAndRecreation() {
        launch().use { scenario ->
            val index = RecordType.LUX.ordinal + 1
            scenario.onActivity {
                it.tap(R.id.navRecords)
                assertTrue(it.findViewById<ViewGroup>(R.id.filterRow).getChildAt(index).performClick())
                it.tap(R.id.navProfile)
                it.tap(R.id.navRecords)
                assertTrue(it.findViewById<ViewGroup>(R.id.filterRow).getChildAt(index).isSelected)
            }
            scenario.recreate()
            scenario.onActivity {
                it.checkTab(R.id.navRecords)
                assertTrue(it.findViewById<ViewGroup>(R.id.filterRow).getChildAt(index).isSelected)
            }
        }
    }

    @Test fun recreationRestoresFilterOfDetachedPage() {
        launch().use { scenario ->
            val index = RecordType.TILT.ordinal + 1
            scenario.onActivity {
                it.tap(R.id.navRecords)
                assertTrue(it.findViewById<ViewGroup>(R.id.filterRow).getChildAt(index).performClick())
                it.tap(R.id.navExplore)
            }
            scenario.recreate()
            scenario.onActivity {
                it.checkTab(R.id.navExplore)
                it.tap(R.id.navRecords)
                it.checkTab(R.id.navRecords)
                assertTrue(it.findViewById<ViewGroup>(R.id.filterRow).getChildAt(index).isSelected)
            }
        }
    }

    @Test fun backExitsSelectionBeforeLeavingHistory() {
        val repo = LiangApp.instance.records
        val id = runBlocking { repo.insert(RecordEntity(type = "LUX", value = 24.0, unit = "lx")) }
        try {
            launch().use { scenario ->
                scenario.onMain { tap(R.id.navRecords) }
                scenario.recreate()
                scenario.await {
                    val rows = (it.findViewById<RecyclerView>(R.id.list).adapter as RecordAdapter).currentList
                    rows.any { row -> row is RecordRow.Item && row.entity.id == id }
                }
                scenario.onMain {
                    tap(R.id.multiple)
                    assertFalse(findViewById<View>(R.id.batchDelete).isEnabled)
                    tap(R.id.selectAll)
                    assertTrue(findViewById<View>(R.id.batchCsv).isEnabled)
                    back()
                    checkTab(R.id.navRecords)
                    assertEquals(View.GONE, findViewById<View>(R.id.batch).visibility)
                    tap(R.id.manage)
                    checkPage(MaintenanceFragment::class.java, 1)
                    back()
                    checkTab(R.id.navRecords)
                }
            }
        } finally {
            runBlocking { repo.deleteById(id) }
        }
    }

    @Test fun environmentSubfilterRestoresAndShowsOnlyLight() {
        val repo = LiangApp.instance.records
        val id = runBlocking { repo.insert(RecordEntity(type = "LUX", value = 73.0, unit = "lx")) }
        try {
            launch().use { scenario ->
                scenario.onMain {
                    tap(R.id.navRecords)
                    findViewById<ViewGroup>(R.id.categories).getChildAt(Category.ENVIRONMENT.ordinal).performClick()
                    findViewById<ViewGroup>(R.id.filterRow).getChildAt(1).performClick()
                    tap(R.id.navProfile)
                    tap(R.id.navRecords)
                }
                scenario.recreate()
                scenario.await {
                    val rows = (it.findViewById<RecyclerView>(R.id.list).adapter as RecordAdapter).currentList
                    val entries = rows.filterIsInstance<RecordRow.Item>()
                    entries.any { item -> item.entity.id == id } && entries.all { item -> item.entity.type == "LUX" }
                }
                scenario.onMain {
                    assertTrue(findViewById<ViewGroup>(R.id.categories).getChildAt(Category.ENVIRONMENT.ordinal).isSelected)
                    assertTrue(findViewById<ViewGroup>(R.id.filterRow).getChildAt(1).isSelected)
                }
            }
        } finally {
            runBlocking { repo.deleteById(id) }
        }
    }

    @Test fun profileUsesCurrentBuildAndSharedFavorites() {
        val prefs = LiangApp.instance.prefs
        val previous = runBlocking { prefs.favoriteTools.first() }
        try {
            runBlocking { prefs.setFavoriteTools("level,compass") }
            launch().use { scenario ->
                scenario.onMain {
                    tap(R.id.navProfile)
                    val device = DeviceInfo(this)
                    assertEquals(6, device.hardware.size)
                    assertEquals(ModuleCatalog.build(this).count { it.available }, device.supported.size)
                    assertTrue(findViewById<TextView>(R.id.deviceName).text.contains(android.os.Build.MODEL))
                    val about = findViewById<View>(R.id.rowAbout)
                    assertTrue(about.findViewById<TextView>(R.id.value).text.contains(BuildConfig.VERSION_NAME))
                }
                scenario.await { it.findViewById<View>(R.id.rowFavorites).hasOnClickListeners() }
                scenario.onMain {
                    tap(R.id.rowFavorites)
                    checkPage(FavoritesFragment::class.java, 1)
                    tap(R.id.reset)
                    tap(R.id.save)
                }
                scenario.await { it.findViewById<View>(R.id.rowFavorites) != null }
                scenario.onMain { tap(R.id.navMeasure) }
                scenario.await {
                    val row = it.findViewById<ViewGroup>(R.id.favorites).getChildAt(0) as? ViewGroup
                    row?.getChildAt(0)?.findViewById<TextView>(R.id.title)?.text == it.getString(R.string.module_decibel)
                }
                assertEquals(FavoriteTools.defaults, FavoriteTools.decode(runBlocking { prefs.favoriteTools.first() }))
            }
        } finally {
            runBlocking { prefs.setFavoriteTools(previous) }
        }
    }

    @Test fun historyShowsUnknownRecordFromRepository() {
        launch().use { scenario ->
            val records = LiangApp.instance.records
            val id = runBlocking { records.insert(RecordEntity(type = "TEST_UNKNOWN", value = 1.25, unit = "test")) }
            try {
                scenario.onActivity { it.tap(R.id.navRecords) }
                scenario.await {
                    val adapter = it.findViewById<RecyclerView>(R.id.list).adapter as RecordAdapter
                    (0 until adapter.itemCount).any { pos -> (adapter.rowAt(pos) as? RecordRow.Item)?.entity?.id == id }
                }
                scenario.onActivity {
                    it.checkTab(R.id.navRecords)
                    assertEquals(View.VISIBLE, it.findViewById<View>(R.id.list).visibility)
                }
            } finally {
                runBlocking { records.deleteById(id) }
            }
        }
    }

    @Test fun lightHistoryShortcutSelectsLightWithoutStackingRoots() {
        launch().use { scenario ->
            scenario.onMain {
                openModule(ModuleType.LIGHT)
                supportFragmentManager.executePendingTransactions()
                tap(R.id.btnHistory)
                checkTab(R.id.navRecords)
                assertTrue(findViewById<ViewGroup>(R.id.categories).getChildAt(Category.ENVIRONMENT.ordinal).isSelected)
                assertTrue(findViewById<ViewGroup>(R.id.filterRow).getChildAt(1).isSelected)
                back()
                checkTab(R.id.navMeasure)
            }
        }
    }

    @Test fun gameModeAndDifficultySurviveRecreation() {
        launch().use { scenario ->
            scenario.onMain {
                tap(R.id.navExplore)
                tap(R.id.startGame)
                findViewById<ViewGroup>(R.id.modeGroup).getChildAt(1).performClick()
                findViewById<ViewGroup>(R.id.diffGroup).getChildAt(2).performClick()
            }
            scenario.recreate()
            scenario.onMain {
                checkPage(GameCenterFragment::class.java, 1)
                assertTrue(findViewById<ViewGroup>(R.id.modeGroup).getChildAt(1).isSelected)
                assertTrue(findViewById<ViewGroup>(R.id.diffGroup).getChildAt(2).isSelected)
                back()
                checkTab(R.id.navExplore)
            }
        }
    }

    @Test fun directionKeysAndPauseAreAccessibleInEveryMode() {
        launch().use { scenario ->
            scenario.onMain {
                for (mode in GameMode.entries) {
                    open(GameFragment.newInstance(0, mode, com.example.liangyiliang.game.AiDifficulty.NORMAL))
                    supportFragmentManager.executePendingTransactions()
                    val board = findViewById<com.example.liangyiliang.game.BalanceBallView>(R.id.ballView)
                    board.startPlay()
                    for (key in listOf(R.id.btnUp, R.id.btnDown, R.id.btnLeft, R.id.btnRight)) {
                        val button = findViewById<View>(key)
                        assertFalse(button.contentDescription.isNullOrEmpty())
                        assertTrue(button.performClick())
                        assertTrue(button.isSelected)
                    }
                    tap(R.id.tvMode)
                    assertEquals(com.example.liangyiliang.game.BalanceBallView.Phase.PAUSED, board.currentPhase())
                    tap(R.id.tvMode)
                    assertEquals(com.example.liangyiliang.game.BalanceBallView.Phase.PLAYING, board.currentPhase())
                    back()
                    checkTab(R.id.navMeasure)
                }
            }
        }
    }

    // Room 异步加载，不能在 UI 线程等待。
    private fun ActivityScenario<MainActivity>.await(ready: (MainActivity) -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 10000
        while (SystemClock.elapsedRealtime() < end) {
            var loaded = false
            onActivity { loaded = ready(it) }
            if (loaded) return
            SystemClock.sleep(50)
        }
        fail("Timed out waiting for data")
    }
}
