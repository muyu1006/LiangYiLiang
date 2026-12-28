package com.example.liangyiliang.ui.records

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.liangyiliang.R
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.databinding.DialogIntervalsBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class Series(val type: RecordType?, val name: String)

internal fun RecordEntity.series(comparing: Boolean = false): Series? {
    val kind = RecordType.of(type)
    if (!validReading(kind) || kind == RecordType.MONITOR) return null
    val variant = when (kind) {
        RecordType.ENV -> if (comparing) "" else {
            val fields = extraJson()
            val scene = fields?.optString("scene", "旧版自习") ?: "旧版自习"
            val weights = fields?.optJSONArray("effectiveWeights")
            val detail = if (weights?.length() == 3) (0..2).joinToString("/") { weights.optInt(it).toString() }
                else when {
                    fields?.opt("hasAudio") == false -> "仅照度"
                    fields?.opt("hasLight") == false -> "仅噪声"
                    else -> ""
                }
            " · $scene $detail".trimEnd()
        }
        RecordType.DECIBEL -> if (extraJson()?.optString("valueKind") == "leq") " · Leq" else " · 读数"
        RecordType.AZIMUTH -> when (extraJson()?.optString("northReference")) {
            "true_manual" -> " · 真北"
            "magnetic" -> " · 磁北"
            else -> " · 旧记录"
        }
        else -> ""
    }
    return Series(kind, kind.toolName + variant)
}

private fun Double.readable() = String.format(Locale.CHINA, "%.1f", this)

internal fun Fragment.intervalDialog(series: Series, rows: List<RecordEntity>): AlertDialog {
    val context = requireContext()
    val b = DialogIntervalsBinding.inflate(layoutInflater)
    val type = series.type
    var task: Job? = null

    fun display(period: Period) {
        for (i in 0 until b.periods.childCount) b.periods.getChildAt(i).isSelected = i == period.ordinal
        task?.cancel()
        task = viewLifecycleOwner.lifecycleScope.launch {
            val stats = withContext(Dispatchers.Default) { Statistics.intervals(rows, type, period) }
            val samples = stats.asReversed().takeLast(60)
            val values = samples.mapNotNull { if (type == null) it.count.toDouble() else it.mean }
            val points = if (type == RecordType.AZIMUTH) History.unwrap(values) else values
            b.plot.isVisible = points.size >= 2 && points.size == samples.size
            b.plot.plot(points, counts = type == null, linear = true)
            b.method.text = listOfNotNull(
                if (period == Period.WEEK) getString(R.string.analysis_week) else null,
                when (type) {
                    RecordType.AZIMUTH -> getString(R.string.analysis_bearing)
                    RecordType.DECIBEL -> getString(R.string.analysis_sound)
                    else -> null
                },
                getString(if (type == null) R.string.analysis_sum else R.string.analysis_avg)
            ).joinToString("\n")
            b.range.text = if (b.plot.isVisible) "${samples.first().label} → ${samples.last().label}"
                else getString(R.string.analysis_empty)
            b.intervals.adapter = object : ArrayAdapter<IntervalStats>(context, android.R.layout.simple_list_item_1, stats) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val label = (convertView as? TextView) ?: TextView(context).apply {
                        setTextAppearance(R.style.Text_Body)
                        val gap = resources.getDimensionPixelSize(R.dimen.space_12)
                        setPadding(0, gap, 0, gap)
                    }
                    val s = stats[position]
                    val start = if (period == Period.WEEK) "${s.label} 起" else s.label
                    val detail = when (type) {
                        null -> ""
                        RecordType.AZIMUTH -> s.mean?.let {
                            val angle = if (it >= 359.95) 0.0 else it
                            "\n平均方向　${angle.readable()}°"
                        } ?: "\n无主方向"
                        else -> "\n平均 ${s.mean?.readable()} ${type.unit}　最小 ${s.min?.readable()}　最大 ${s.max?.readable()}"
                    }
                    label.text = context.getString(R.string.interval_entry, start, s.count, detail)
                    return label
                }
            }
        }
    }

    Period.entries.forEach { period ->
        b.periods.addView(LayoutInflater.from(context).inflate(R.layout.item_period, b.periods, false).apply {
            (this as TextView).text = period.label
            setOnClickListener { display(period) }
        })
    }
    display(Period.DAY)
    return MaterialAlertDialogBuilder(context).setTitle(series.name).setView(b.root)
        .setPositiveButton(android.R.string.ok, null).setOnDismissListener { task?.cancel() }.show()
}

internal fun comparisonText(first: RecordEntity, last: RecordEntity, type: RecordType): String {
    val a = first.extraJson()
    val b = last.extraJson()
    fun signed(value: Double) = (if (value > 0) "+" else "") + value.readable()
    val delta = Statistics.difference(first.value, last.value, type)
    return buildList {
        add(if (type == RecordType.AZIMUTH) "最短转角　${signed(delta)}°（右正左负）"
            else "后一次 − 前一次　${signed(delta)} ${type.unit}")
        fun field(key: String, name: String, unit: String) {
            val x = a?.optDouble(key)?.takeIf(Double::isFinite)
            val y = b?.optDouble(key)?.takeIf(Double::isFinite)
            val change = if (x != null && y != null) "（${signed(y - x)}）" else ""
            add("$name　${x?.readable() ?: "—"} → ${y?.readable() ?: "—"} $unit$change")
        }
        when (type) {
            RecordType.ENV -> {
                fun scene(obj: org.json.JSONObject?) = obj?.optString("scene", "自习（旧版）") ?: "未标注"
                add("场景　${scene(a)} → ${scene(b)}")
                if (scene(a) != scene(b) || a?.optString("effectiveWeights") != b?.optString("effectiveWeights"))
                    add("场景或权重不同，请优先比较实测指标。")
                if (a?.has("scene") == true || b?.has("scene") == true) {
                    field("noiseScore", "噪声分", "分")
                    field("lightScore", "照度分", "分")
                    val wasSleep = scene(a) == "睡眠"
                    val isSleep = scene(b) == "睡眠"
                    if (wasSleep == isSleep) {
                        field("changeScore", if (isSleep) "突变分" else "稳定性分", "分")
                    } else {
                        val x = a?.optDouble("changeScore")?.takeIf(Double::isFinite)?.readable() ?: "—"
                        val y = b?.optDouble("changeScore")?.takeIf(Double::isFinite)?.readable() ?: "—"
                        add(if (wasSleep) "突变分　$x → —" else "稳定性分　$x → —")
                        add(if (isSleep) "突变分　— → $y" else "稳定性分　— → $y")
                    }
                    field("dbJump", "最大噪声跳变", "dB")
                    field("luxJump", "最大照度跳变", "lx")
                }
                add("等级　${a?.optString("gradeLabel", "—") ?: "—"} → ${b?.optString("gradeLabel", "—") ?: "—"}")
                field("avgDb", "平均噪声", "dB")
                field("dbSpread", "噪声波动", "dB")
                field("avgLux", "平均照度", "lx")
                field("luxSpread", "照度波动", "lx")
                field("durationSec", "检测时长", "秒")
                add("缺失项以 — 标记。评分基于手机传感器和经验阈值，仅供参考。")
            }
            RecordType.AZIMUTH -> field("field", "磁场强度", "μT")
            RecordType.TILT -> {
                field("tiltX", "横滚 X", "°")
                field("tiltY", "俯仰 Y", "°")
            }
            RecordType.ALTITUDE -> field("pressureHpa", "气压", "hPa")
            RecordType.DECIBEL -> {
                field("max", "最大声级", "dB")
                field("offset", "校准偏移", "dB")
            }
            else -> Unit
        }
    }.joinToString("\n")
}
