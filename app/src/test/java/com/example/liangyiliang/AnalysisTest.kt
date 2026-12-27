package com.example.liangyiliang

import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.ui.records.*
import com.example.liangyiliang.util.CsvExporter
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.*
import org.junit.Test

class AnalysisTest {
    private val zone = TimeZone.getTimeZone("Asia/Shanghai")
    private val light = RecordType.LUX
    private val compass = RecordType.AZIMUTH
    private fun row(value: Double, day: Int = 1, kind: RecordType = light): RecordEntity {
        val date = Calendar.getInstance(zone).apply {
            clear()
            set(2025, 0, day, 12, 0)
        }
        return RecordEntity(type = kind.key, unit = kind.unit, value = value, createdAt = date.timeInMillis)
    }

    @Test fun combinedFiltersRespectBothBoundariesAndFavorite() {
        val a = row(12.0).copy(note = "Lab 门口", favorite = true)
        val b = row(19.0, 2).copy(extra = """{"place":"lab"}""", favorite = true)
        val filter = HistoryFilter(Category.ENVIRONMENT, light, " LAB ", true, a.createdAt, b.createdAt)
        val data = listOf(b.copy(createdAt = b.createdAt + 1), b, b.copy(favorite = false),
            a.copy(type = "ENV"), a, a.copy(createdAt = a.createdAt - 1))
        val history = History.build(data, filter)
        assertEquals(listOf(b, a), history.exportRows(true))
        assertEquals(2, history.rows().filterIsInstance<RecordRow.Day>().size)
        assertEquals(data, history.exportRows(false))
        assertTrue(filter.copy(keyword = "光照").matches(a))
        assertTrue(filter.copy(keyword = "12").matches(a))
    }

    @Test fun dayWeekMonthAndMixedCountsDoNotMixUnits() {
        val rows = listOf(row(1.0), row(3.0), row(6.0, 5), row(8.0, 6), row(10.0, 32))
        assertEquals(listOf(1, 1, 1, 2), Statistics.intervals(rows, light, Period.DAY, zone).map { it.count })
        val weeks = Statistics.intervals(rows, light, Period.WEEK, zone)
        assertEquals(listOf(1, 1, 3), weeks.map { it.count })
        assertEquals("2024-12-30", weeks.last().label)
        val month = Statistics.intervals(rows, light, Period.MONTH, zone).last()
        assertEquals(1.0, month.min!!, 0.0)
        assertEquals(8.0, month.max!!, 0.0)
        assertEquals(4.5, month.mean!!, 0.0)
        val all = Statistics.summarize("", null, rows + row(99.0, kind = compass))
        assertEquals(6, all.count)
        assertNull(all.mean)
    }

    @Test fun circularMeanAndShortestComparisonCrossNorth() {
        fun mean(a: Double, b: Double) = Statistics.summarize("", compass,
            listOf(row(a, kind = compass), row(b, kind = compass)))
        assertEquals(0.0, mean(359.0, 1.0).mean!!, 0.0001)
        assertNull(mean(359.0, 1.0).max)
        assertNull(mean(180.0, 0.0).mean)
        assertEquals(2.0, Statistics.difference(359.0, 1.0, compass), 0.0)
        assertEquals(-2.0, Statistics.difference(1.0, 359.0, compass), 0.0)
        assertEquals(-358.0, Statistics.difference(359.0, 1.0, light), 0.0)
    }

    @Test fun rejectsUnknownUnitsAndInvalidValues() {
        val stats = Statistics.summarize("", light, listOf(row(6.0), row(999.0).copy(unit = "m"),
            row(Double.NaN), row(-1.0), row(9.0, kind = compass)))
        assertEquals(1, stats.count)
        assertEquals(6.0, stats.mean!!, 0.0)
    }

    @Test fun csvPreservesFavoriteAndEscapesOnlyTextColumns() {
        val text = CsvExporter.encode(listOf(row(-5.5, kind = RecordType.ALTITUDE)
            .copy(note = " =1+2,\n\"房间\"", favorite = true)))
        assertTrue(text.contains(",-5.5,m,"))
        assertTrue(text.contains("\"' =1+2,\n\"\"房间\"\"\""))
        assertTrue(text.endsWith(",1\r\n"))
    }
}
