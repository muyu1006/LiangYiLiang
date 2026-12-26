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
import com.example.liangyiliang.ui.calibration.CalibrationFragment
import com.example.liangyiliang.ui.home.HomeFragment
import com.example.liangyiliang.ui.home.ModuleType
import com.example.liangyiliang.ui.lab.SensorLabFragment
import com.example.liangyiliang.ui.level.LevelFragment
import com.example.liangyiliang.ui.records.RecordAdapter
import com.example.liangyiliang.ui.records.RecordRow
import com.example.liangyiliang.ui.records.RecordsFragment
import com.example.liangyiliang.ui.settings.SettingsFragment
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
