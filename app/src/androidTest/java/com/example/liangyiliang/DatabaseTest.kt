package com.example.liangyiliang

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.liangyiliang.data.AppDatabase
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordRepository
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.game.GameRepository
import com.example.liangyiliang.game.data.GameDatabase
import com.example.liangyiliang.game.data.GameScoreEntity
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
