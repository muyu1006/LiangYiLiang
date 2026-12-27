package com.example.liangyiliang.ui.records

import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class Period(val label: String) { DAY("按日"), WEEK("按周"), MONTH("按月") }

data class IntervalStats(
    val label: String, val count: Int,
    val min: Double?, val max: Double?, val mean: Double?
)

internal object Statistics {
    fun difference(first: Double, second: Double, type: RecordType) =
        if (type == RecordType.AZIMUTH) ((second - first) % 360 + 540) % 360 - 180 else second - first

    // 不同工具的值不相加。方位没有线性极值，方向相互抵消时不显示虚假的平均角。
    fun summarize(label: String, type: RecordType?, rows: List<RecordEntity>): IntervalStats {
        if (type == null) return IntervalStats(label, rows.size, null, null, null)
        val values = rows.filter { it.validReading(type) }.map { it.value }
        if (values.isEmpty()) return IntervalStats(label, 0, null, null, null)
        if (type == RecordType.AZIMUTH) {
            val x = values.sumOf { cos(Math.toRadians(it)) }
            val y = values.sumOf { sin(Math.toRadians(it)) }
            val angle = if (hypot(x, y) < values.size * 1e-8) null
                else (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
            return IntervalStats(label, values.size, null, null, angle)
        }
        return IntervalStats(label, values.size, values.min(), values.max(), values.average())
    }

    fun intervals(rows: List<RecordEntity>, type: RecordType?, period: Period,
                  zone: TimeZone = TimeZone.getDefault()): List<IntervalStats> {
        val calendar = Calendar.getInstance(zone)
        val format = SimpleDateFormat(if (period == Period.MONTH) "yyyy-MM" else "yyyy-MM-dd", Locale.CHINA)
            .apply { timeZone = zone }
        return rows.groupBy {
            calendar.timeInMillis = it.createdAt
            if (period == Period.WEEK) {
                val offset = (calendar.get(Calendar.DAY_OF_WEEK) + 5) % 7
                calendar.add(Calendar.DAY_OF_MONTH, -offset)
            }
            format.format(calendar.time)
        }.toSortedMap(reverseOrder()).map { (label, bucket) -> summarize(label, type, bucket) }
    }
}
