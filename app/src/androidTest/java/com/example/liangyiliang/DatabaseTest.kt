package com.example.liangyiliang

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.liangyiliang.data.AppDatabase
import com.example.liangyiliang.data.PrefsRepository
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordRepository
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.game.GameRepository
import com.example.liangyiliang.game.data.GameDatabase
import com.example.liangyiliang.game.data.GameScoreEntity
import com.example.liangyiliang.ui.records.History
import com.example.liangyiliang.ui.records.HistoryFilter
import com.example.liangyiliang.ui.records.Reading
import com.example.liangyiliang.ui.records.extraJson
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    private lateinit var db: AppDatabase
    private lateinit var records: RecordRepository
    private val old = RecordEntity(type = "V0", value = 2.25, unit = "u", extra = "{bad", note = "旧", createdAt = 2)
    private val lux = RecordEntity(type = "LUX", value = 123.0, unit = "lx", createdAt = 1)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
        records = RecordRepository(db.recordDao())
    }

    @After fun close() = db.close()

    @Test fun acousticReportRoundTripKeepsSamplesAndLegacyRows() = runBlocking {
        val report = RecordEntity(type = "DECIBEL", value = 77.03, unit = "dB",
            extra = """{"valueKind":"leq","durationSec":2,"overSec":1,"threshold":70,"leq":77.03,"curveDb":[60,80]}""")
        records.insert(report)
        val reading = Reading(records.loadAll().single())
        assertEquals(listOf(60.0, 80.0), reading.soundCurve())
        assertTrue(reading.details().contains("1.00 秒"))
        assertTrue(reading.details().contains("77.0 dB"))
        assertTrue(Reading(report.copy(extra = """{"curveDb":[50,null]}""")).soundCurve().isEmpty())
        assertTrue(Reading(report.copy(extra = """{"peak":65}""")).soundCurve().isEmpty())
        assertTrue(Reading(lux.copy(extra = report.extra)).soundCurve().isEmpty())
    }

    @Test fun bearingDetailsSeparateLockTargetAndReference() {
        val row = RecordEntity(type = "AZIMUTH", value = 359.0, unit = "°",
            extra = """{"locked":true,"target":1,"turn":2,"northReference":"magnetic"}""")
        val detail = Reading(row).details()
        assertTrue(detail.contains("已锁定方位"))
        assertTrue(detail.contains("1°") && detail.contains("2°"))
        assertTrue(detail.contains("磁北"))
    }

    @Test fun insertQueryAndFilter() = runBlocking {
        val id = records.insert(lux)
        records.insert(old)
        assertEquals(listOf("V0", "LUX"), records.loadAll().map { it.type })
        assertEquals(lux.copy(id = id), records.byType(RecordType.LUX).first().single())
        assertTrue(records.byType(RecordType.DECIBEL).first().isEmpty())
    }

    @Test fun latestReportExcludesOtherToolsAndBreaksTimeTiesById() = runBlocking {
        records.insert(lux.copy(createdAt = 100))
        assertNull(records.latestEnvironment.first())
        val report = RecordEntity(type = RecordType.ENV.key, value = 68.0, unit = "分", createdAt = 50)
        records.insert(report)
        records.insert(report.copy(createdAt = 10, value = 12.0))
        val newest = records.insert(report.copy(value = 83.0))
        assertEquals(newest, records.latestEnvironment.first()?.id)
        records.deleteById(newest)
        assertEquals(68.0, records.latestEnvironment.first()!!.value, 0.0)
    }

    @Test fun unknownRecordsRetainRawFields() = runBlocking {
        records.insert(old)
        records.insert(old.copy(type = "FUTURE", createdAt = 3))
        val rows = records.byType(RecordType.UNKNOWN).first()
        assertEquals(listOf("FUTURE", "V0"), rows.map { it.type })
        assertEquals(old, rows.last().copy(id = 0))
        assertNull(rows.last().extraJson())
    }

    @Test fun deleteAndRestore() = runBlocking {
        val saved = lux.copy(id = records.insert(lux))
        records.delete(saved)
        assertTrue(records.all.first().isEmpty())
        records.restore(listOf(saved))
        assertEquals(saved, records.loadAll().single())
    }

    @Test fun lightSummaryTracksDeleteAndUndo() = runBlocking {
        val saved = lux.copy(id = records.insert(lux))
        records.insert(lux.copy(value = 206.0, createdAt = 2))
        suspend fun history() = History.build(records.all.first(), HistoryFilter(type = RecordType.LUX))
        assertEquals(listOf(123.0, 206.0), history().summary.points)
        records.delete(saved)
        assertEquals(1, history().summary.count)
        assertEquals(1, history().lights.size)
        records.restore(listOf(saved))
        assertEquals(listOf(123.0, 206.0), history().summary.points)
        assertEquals(2, history().lights.size)
    }

    @Test fun typedDetailsKeepNotesAndTolerateMalformedAndUnknownExtras() {
        val unknown = Reading(old)
        assertTrue(unknown.name.contains("V0"))
        assertTrue(unknown.details().contains("旧"))
        assertFalse(unknown.details().contains("{bad"))
        assertFalse(Reading(lux.copy(extra = "{bad")).details().contains("{bad"))
        val tilt = Reading(lux.copy(type = "TILT", unit = "°", extra = """{"tiltX":1.2,"tiltY":-2.3}"""))
        assertTrue(tilt.details().contains("-2.3°"))
        val decibel = Reading(lux.copy(type = "DECIBEL", unit = "dB", extra = """{"max":78,"avg":56}"""))
        assertTrue(decibel.details().contains("78 dB"))
        assertEquals("北", Reading(lux.copy(type = "AZIMUTH", unit = "°", value = 359.0)).status)
        assertTrue(Reading(lux.copy(type = "ALTITUDE", unit = "m", extra = """{"pressureHpa":1012}"""))
            .details().contains("1012 hPa"))
        assertTrue(Reading(lux.copy(type = "ENV", unit = "分", extra = """{"avgLux":440}"""))
            .details().contains("440 lx"))
    }

    @Test fun settingsDistinguishMagneticNorthFromManualZero() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PrefsRepository(context)
        val before = prefs.configuredDeclination.first()
        val theme = prefs.themeOnce()
        val offset = prefs.dbOffsetOnce()
        try {
            prefs.clearDeclination()
            assertNull(prefs.configuredDeclination.first())
            prefs.setDeclination(0f)
            prefs.setTheme(PrefsRepository.THEME_SYSTEM)
            prefs.setDbOffset(92)
            val reopened = PrefsRepository(context)
            assertEquals(0f, reopened.configuredDeclination.first()!!, 0f)
            assertEquals(PrefsRepository.THEME_SYSTEM, reopened.themeOnce())
            assertEquals(92, reopened.dbOffsetOnce())
        } finally {
            if (before == null) prefs.clearDeclination() else prefs.setDeclination(before)
            prefs.setTheme(theme)
            prefs.setDbOffset(offset)
        }
    }

    @Test fun pairedGameScoresAreIndependentOfMeasurements() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val game = Room.inMemoryDatabaseBuilder(context, GameDatabase::class.java).build()
        try {
            val repository = GameRepository(game.gameScoreDao())
            val player = GameScoreEntity(levelIndex = 0, mode = "hotseat", playerSlot = 1,
                timeMs = 18000, stars = 3, collisions = 0, won = true, coins = 190)
            repository.saveAll(listOf(player, player.copy(playerSlot = 2, timeMs = 21000, won = false, coins = 100)))
            val stats = repository.statsOnce()
            assertEquals(2, stats.plays)
            assertEquals(1, stats.versusWins)
            assertEquals(290, stats.earnedCoins)
            assertEquals(6, stats.stars)
            assertEquals(stats, repository.observeStats().first())
            assertTrue(records.loadAll().isEmpty())
        } finally {
            game.close()
        }
    }
}
