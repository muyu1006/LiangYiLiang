package com.example.liangyiliang

import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.ui.records.Category
import com.example.liangyiliang.ui.records.History
import com.example.liangyiliang.ui.records.HistoryFilter
import com.example.liangyiliang.util.CsvExporter
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class HistoryTest {
    private val now = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
        clear()
        set(2025, Calendar.MARCH, 10, 12, 0)
    }

    private fun row(kind: RecordType, value: Double, days: Int = 0, hour: Int = 12): RecordEntity {
        val date = (now.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, -days)
            set(Calendar.HOUR_OF_DAY, hour)
        }
        return RecordEntity(type = kind.key, value = value, unit = kind.unit, createdAt = date.timeInMillis)
    }

    private val rows = RecordType.entries.map { row(it, 42.0) } +
        row(RecordType.UNKNOWN, -5.0).copy(type = "V0", unit = "u", extra = "{bad", note = "a,b")

    @Test fun categoriesAndSpecificTypesIncludeLegacyKeysOnlyInAll() {
        fun subset(c: Category, t: RecordType? = null) = History.build(rows, HistoryFilter(c, t), now).visible
        assertEquals(rows, subset(Category.ALL))
        assertEquals(listOf("DECIBEL"), subset(Category.SOUND).map { it.type })
        assertEquals(listOf("TILT", "AZIMUTH", "ALTITUDE"), subset(Category.SPACE).map { it.type })
        assertEquals(listOf("LUX", "ENV"), subset(Category.ENVIRONMENT).map { it.type })
        assertEquals(listOf("V0", "UNKNOWN"), subset(Category.ALL, RecordType.UNKNOWN).map { it.type }.reversed())
        for (type in Category.SPACE.types) assertEquals(type.key, subset(Category.SPACE, type).single().type)
    }

    @Test fun sevenLocalDaysIncludeMidnightAndExcludeDayEightAcrossDst() {
        val mixed = listOf(row(RecordType.LUX, 1200.0), row(RecordType.TILT, 3.0, 0, 0),
            row(RecordType.ENV, 89.0, 1, 23), row(RecordType.UNKNOWN, 999.0, 6), row(RecordType.ALTITUDE, 5.0, 7))
        val summary = History.build(mixed, HistoryFilter(), now).summary
        assertEquals(5, summary.count)
        assertEquals(2, summary.today)
        assertEquals(listOf(1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 2.0), summary.points)
        assertEquals(mixed.first(), summary.latest)
    }

    @Test fun lightTrendUsesValidValuesInChronologicalOrder() {
        val light = RecordType.LUX
        val invalid = listOf(row(light, Double.NaN), row(light, -10.0), row(light, 200.0).copy(unit = "m"))
        val valid = (15 downTo 1).map { row(light, it.toDouble()) }
        val history = History.build(invalid + valid, HistoryFilter(Category.ENVIRONMENT, light), now)
        assertEquals(18, history.summary.count)
        assertEquals(valid, history.lights)
        assertEquals(valid.first(), history.summary.latest)
        assertEquals((4..15).map { it.toDouble() }, history.summary.points)
    }

    @Test fun azimuthWrapsNorthInBothDirections() {
        val data = listOf(358.0, 1.0, 359.0).map { row(RecordType.AZIMUTH, it) }
        val summary = History.build(data, HistoryFilter(Category.SPACE, RecordType.AZIMUTH), now).summary
        assertEquals(listOf(359.0, 361.0, 358.0), summary.points)
    }

    @Test fun emptySingleAndUnknownDoNotInventMeasurements() {
        assertTrue(History.build(emptyList(), HistoryFilter(), now).summary.points.isEmpty())
        assertTrue(History.build(rows.take(1), HistoryFilter(), now).summary.points.isEmpty())
        val unknown = History.build(rows, HistoryFilter(type = RecordType.UNKNOWN), now).summary
        assertNull(unknown.metric)
        assertEquals(2.0, unknown.points.last(), 0.0)
        val sound = History.build(rows, HistoryFilter(Category.SOUND), now).summary
        assertEquals(listOf(42.0), sound.points)
    }

    @Test fun exportsUseExactlyConfirmedRowsAndKeepRawLegacyData() {
        val history = History.build(rows, HistoryFilter(Category.ENVIRONMENT), now)
        val filtered = CsvExporter.encode(history.exportRows(true))
        assertTrue(filtered.contains(",ENV,"))
        assertTrue(filtered.contains(",LUX,"))
        assertFalse(filtered.contains(",V0,"))
        val all = CsvExporter.encode(history.exportRows(false))
        assertTrue(all.contains(",V0,-5.0,u,{bad,\"a,b\","))
        assertEquals(CsvExporter.encode(rows), all)
    }
}
