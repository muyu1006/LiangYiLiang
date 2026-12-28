package com.example.liangyiliang

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.liangyiliang.data.*
import com.example.liangyiliang.ui.records.History
import com.example.liangyiliang.ui.records.HistoryFilter
import com.example.liangyiliang.ui.records.comparisonText
import com.example.liangyiliang.ui.records.series
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryUpgradeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val legacy = RecordEntity(42, "CUSTOM", -1.25, "u", "{bad", "中文\n\"旧备注\"", 100)
    private val report = RecordEntity(50, "ENV", 77.0, "分", """{"avgDb":45,"avgLux":230}""", "自习室", 123, true)
    private fun json(rows: List<RecordEntity>) = ByteArrayOutputStream().also {
        MeasurementBackup.write(it, rows)
    }.toString("UTF-8")

    @Test fun migrationKeepsEveryColumnAndAutoIncrement() = runBlocking {
        val name = "migration-${UUID.randomUUID()}.db"
        val samples = RecordType.entries.filter { it != RecordType.UNKNOWN }.mapIndexed { i, kind ->
            RecordEntity(i + 1L, kind.key, 1.25, kind.unit, "{}", "旧数据", 1000L + i)
        } + legacy
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
                db.execSQL("CREATE TABLE records (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "type TEXT NOT NULL, value REAL NOT NULL, unit TEXT NOT NULL, extra TEXT NOT NULL, " +
                    "note TEXT NOT NULL, createdAt INTEGER NOT NULL)")
                samples.forEach {
                    db.execSQL("INSERT INTO records VALUES(?,?,?,?,?,?,?)",
                        arrayOf<Any>(it.id, it.type, it.value, it.unit, it.extra, it.note, it.createdAt))
                }
                db.version = 1
            }
            val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(AppDatabase.MIGRATION_1_2).build()
            try {
                val dao = db.recordDao()
                assertEquals(samples, dao.loadAll().sortedBy { it.id })
                assertTrue(dao.insert(report.copy(id = 0)) > legacy.id)
                dao.updateNote(42, "更新")
                dao.setFavorite(42, true)
                assertEquals(legacy.copy(note = "更新", favorite = true), dao.loadAll().first { it.id == 42L })
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun backupKeepsRawFieldsAndMergeIsIdempotent() = runBlocking {
        val rows = listOf(legacy, report, report.copy(id = 51))
        val loaded = MeasurementBackup.read(json(rows).byteInputStream())
        assertEquals(rows, loaded)
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.recordDao()
            val other = legacy.copy(note = "保留")
            dao.insert(other)
            assertEquals(3, dao.mergeBackup(loaded))
            assertEquals(0, dao.mergeBackup(loaded))
            val snapshot = dao.loadAll()
            assertEquals(4, snapshot.size)
            assertTrue(other in snapshot)
            assertEquals(2, snapshot.count { it.favorite })
            assertEquals(4, dao.deleteAll(snapshot))
            dao.insertAll(snapshot)
            assertEquals(snapshot, dao.loadAll())
            dao.updateNote(42, "已改变")
            assertTrue(runCatching { dao.clearSnapshot(snapshot) }.isFailure)
            assertEquals(4, dao.loadAll().size)
            assertEquals(4, dao.clearSnapshot(dao.loadAll()))
            assertTrue(dao.loadAll().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun invalidBackupNeverProducesImportableRows() {
        val raw = json(listOf(report))
        listOf(raw.dropLast(1), raw + "{}", raw.replace("\"version\":1", "\"version\":2"),
            raw.replace("\"count\":1", "\"count\":2"), raw.replace("\"favorite\":true", "\"favorite\":1"),
            raw.replace("\"type\":\"ENV\"", "\"type\":true"), raw.replace("measurements", "games"),
            json(listOf(legacy, legacy))).forEach {
            assertTrue(runCatching { MeasurementBackup.read(it.byteInputStream()) }.isFailure)
        }
    }

    @Test fun overviewOnlyConnectsComparableReadings() {
        val magnetic = legacy.copy(type = "AZIMUTH", unit = "°", value = 1.0, extra = """{"northReference":"magnetic"}""")
        val corrected = magnetic.copy(value = 22.0, extra = """{"northReference":"true_manual"}""")
        val rows = listOf(magnetic, corrected, magnetic.copy(value = 359.0))
        assertEquals(listOf(359.0, 361.0), History.build(rows, HistoryFilter(type = RecordType.AZIMUTH)).summary.points)
        val leq = legacy.copy(type = "DECIBEL", unit = "dB", value = 52.0, extra = """{"valueKind":"leq"}""")
        val sound = listOf(leq, leq.copy(value = 41.0, extra = ""), leq.copy(value = 48.0))
        assertEquals(listOf(48.0, 52.0), History.build(sound, HistoryFilter(type = RecordType.DECIBEL)).summary.points)
    }

    @Test fun sceneTrendsStaySeparateAndComparisonKeepsDifferentCriteriaDistinct() {
        val study = report.copy(extra = """{"scene":"自习","changeScore":98,"effectiveWeights":[42,38,20]}""")
        val sleep = report.copy(extra = """{"scene":"睡眠","changeScore":75,"effectiveWeights":[45,25,30]}""")
        val reduced = study.copy(extra = """{"scene":"自习","effectiveWeights":[0,38,20]}""")
        assertNotEquals(study.series(), sleep.series())
        assertNotEquals(study.series(), reduced.series())
        assertEquals(study.series(comparing = true), sleep.series(comparing = true))
        val text = comparisonText(study, sleep, RecordType.ENV)
        assertTrue(text.contains("稳定性分　98.0 → —") && text.contains("突变分　— → 75.0"))
        assertFalse(text.contains("-23.0"))
    }

    @Test fun reportsCompareAvailableFieldsAndMissingValues() {
        val text = comparisonText(report, report.copy(value = 80.0, extra = """{"avgDb":42}"""), RecordType.ENV)
        assertTrue(text.contains("+3.0 分") && text.contains("-3.0") && text.contains("230.0 → —"))
        val north = legacy.copy(type = "AZIMUTH", value = 1.0, unit = "°")
        assertNotEquals(north.copy(extra = """{"northReference":"magnetic"}""").series(),
            north.copy(extra = """{"northReference":"true_manual"}""").series())
    }
}
