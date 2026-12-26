package com.example.liangyiliang.ui.records

import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import java.util.Calendar

enum class Category(val label: String, val types: List<RecordType>) {
    ALL("全部", RecordType.entries),
    SOUND("声音", listOf(RecordType.DECIBEL)),
    SPACE("空间", listOf(RecordType.TILT, RecordType.AZIMUTH, RecordType.ALTITUDE)),
    ENVIRONMENT("环境", listOf(RecordType.LUX, RecordType.ENV))
}

val RecordType.toolName: String get() = when (this) {
    RecordType.DECIBEL -> "分贝仪"
    RecordType.TILT -> "水平仪"
    RecordType.AZIMUTH -> "指南针"
    RecordType.LUX -> "光照计"
    RecordType.ALTITUDE -> "海拔仪"
    RecordType.ENV -> "综合环境检测"
    RecordType.UNKNOWN -> "未知记录"
}

data class HistoryFilter(val category: Category = Category.ALL, val type: RecordType? = null) {
    init { require(type == null || type in category.types) }
    val metric get() = (type ?: category.types.singleOrNull())?.takeUnless { it == RecordType.UNKNOWN }
    val label get() = type?.toolName ?: category.label

    fun matches(row: RecordEntity): Boolean {
        val kind = RecordType.of(row.type)
        return if (type == null) kind in category.types else type == kind
    }
}

fun RecordEntity.validReading(kind: RecordType): Boolean {
    if (type != kind.key || !value.isFinite() || unit.trim() != kind.unit) return false
    return when (kind) {
        RecordType.UNKNOWN -> false
        RecordType.AZIMUTH -> value in 0.0..360.0
        RecordType.LUX, RecordType.TILT -> value >= 0
        RecordType.ENV -> value in 0.0..100.0
        else -> true
    }
}

data class Summary(
    val count: Int,
    val today: Int,
    val latest: RecordEntity?,
    val metric: RecordType?,
    val points: List<Double>
)

data class History(
    val all: List<RecordEntity>,
    val filter: HistoryFilter,
    val visible: List<RecordEntity>,
    val lights: List<RecordEntity>,
    val summary: Summary
) {
    fun exportRows(filtered: Boolean) = if (filtered) visible else all

    companion object {
        // DAO 已按时间和主键倒序排序。日期使用当地自然日，包括夏令时切换日。
        fun build(all: List<RecordEntity>, filter: HistoryFilter, now: Calendar = Calendar.getInstance()): History {
            val visible = if (filter == HistoryFilter()) all else all.filter(filter::matches)
            val lights = all.filter { it.validReading(RecordType.LUX) }
            val day = (now.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.DAY_OF_MONTH, -6)
            }
            val boundaries = LongArray(8) { day.timeInMillis.also { day.add(Calendar.DAY_OF_MONTH, 1) } }
            val bins = IntArray(7)
            for (row in visible) {
                if (row.createdAt < boundaries.first()) break
                if (row.createdAt < boundaries.last()) bins[boundaries.indexOfLast { it <= row.createdAt }]++
            }
            val metric = filter.metric
            val latest: RecordEntity?
            val points: List<Double>
            if (metric == null) {
                latest = visible.firstOrNull()
                points = if (bins.sum() >= 2) bins.map(Int::toDouble) else emptyList()
            } else {
                val valid = visible.asSequence().filter { it.validReading(metric) }.take(12).toList()
                latest = valid.firstOrNull()
                val readings = valid.asReversed().map { it.value }
                points = if (metric == RecordType.AZIMUTH) unwrap(readings) else readings
            }
            return History(all, filter, visible, lights, Summary(visible.size, bins.last(), latest, metric, points))
        }

        // 连续两次取最短转角，359° → 1° 对应 +2°。
        private fun unwrap(values: List<Double>): List<Double> {
            var previous = values.firstOrNull() ?: return emptyList()
            return values.map { angle ->
                previous += ((angle - previous) % 360 + 540) % 360 - 180
                previous
            }
        }
    }
}
