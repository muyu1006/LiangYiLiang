package com.example.liangyiliang.ui.records

import androidx.core.view.isVisible
import com.example.liangyiliang.R
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.databinding.RecordIconBinding
import com.example.liangyiliang.ui.home.ModuleType
import com.example.liangyiliang.ui.monitor.Meter
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

internal fun RecordEntity.extraJson(): JSONObject? =
    if (extra.isBlank()) null else runCatching { JSONObject(extra) }.getOrNull()

internal fun RecordIconBinding.show(type: RecordType) {
    val module = when (type) {
        RecordType.TILT -> ModuleType.LEVEL
        RecordType.LUX -> ModuleType.LIGHT
        RecordType.AZIMUTH -> ModuleType.COMPASS
        RecordType.ALTITUDE -> ModuleType.ALTITUDE
        else -> null
    }
    instrument.isVisible = module != null
    symbol.isVisible = module == null
    if (module != null) instrument.type = module else {
        symbol.setImageResource(when (type) {
            RecordType.DECIBEL -> R.drawable.ic_mic
            RecordType.ENV -> R.drawable.ic_nav_measure
            else -> R.drawable.ic_nav_records
        })
        symbol.setColorFilter(root.context.getColor(when (type) {
            RecordType.DECIBEL -> R.color.secondary
            RecordType.ENV -> R.color.accent
            else -> R.color.text_tertiary
        }))
    }
}

private fun Double.pretty(): String = if (this == toLong().toDouble()) toLong().toString()
    else String.format(Locale.CHINA, "%.1f", this)

private val directions = listOf("北", "东北", "东", "东南", "南", "西南", "西", "西北")
private fun JSONObject.number(key: String) = optDouble(key).takeIf { it.isFinite() }
private fun JSONObject.label(key: String) = (opt(key) as? String)?.takeIf { it.isNotBlank() }

internal class Reading(private val row: RecordEntity) {
    val type = RecordType.of(row.type)
    private val fields = row.extraJson() ?: JSONObject()
    private val location = if (type == RecordType.ENV) fields.label("place") else null
    val name = if (type == RecordType.UNKNOWN) listOf(type.toolName, row.type).filter(String::isNotBlank)
        .joinToString(" · ") else type.toolName
    val caption = listOfNotNull(name, location, row.note.takeIf { it.isNotBlank() }).distinct().joinToString(" · ")
    private val valid = row.validReading(type)
    val value = when {
        !valid -> listOf(row.value.toString(), row.unit).joinToString(" ").trim()
        row.unit == "°" -> row.value.pretty() + "°"
        else -> row.value.pretty() + " " + row.unit
    }
    val status = if (!valid) null else when (type) {
        RecordType.AZIMUTH -> fields.label("direction") ?: directions[(row.value / 45).roundToInt() % 8]
        RecordType.TILT -> {
            val x = fields.number("tiltX")
            val y = fields.number("tiltY")
            if (x != null && y != null) "X ${x.pretty()}°  Y ${y.pretty()}°"
            else if (fields.optBoolean("leveled")) "已水平" else null
        }
        RecordType.LUX -> fields.label("rating")
        RecordType.DECIBEL -> if (fields.optString("valueKind") == "leq") "报告 · 估算 Leq"
            else fields.number("peak")?.let { "峰值 ${it.pretty()} dB" }
        RecordType.ALTITUDE -> fields.number("pressureHpa")?.let { "${it.pretty()} hPa" }
        RecordType.ENV -> listOfNotNull(fields.label("scene"), fields.label("gradeLabel")).joinToString(" · ")
        RecordType.MONITOR -> fields.number("durationMs")?.let { "${(it / 1000).pretty()} 秒" }
        RecordType.UNKNOWN -> null
    }

    fun soundCurve(): List<Double> {
        if (type != RecordType.DECIBEL) return emptyList()
        val points = fields.optJSONArray("curveDb") ?: return emptyList()
        if (points.length() !in 2..120) return emptyList()
        return List(points.length()) { points.optDouble(it) }.takeIf { list ->
            list.all { it.isFinite() && it in -300.0..200.0 }
        }.orEmpty()
    }

    private fun channels() = buildList {
        val items = fields.optJSONArray("channels") ?: return@buildList
        for (i in 0 until minOf(items.length(), 4)) {
            val obj = items.optJSONObject(i) ?: continue
            val meter = Meter.entries.find { it.name == obj.optString("meter") } ?: continue
            add(meter to obj)
        }
    }

    fun plots() = buildList<Pair<String, List<Double>>> {
        fun append(meter: Meter, data: org.json.JSONArray?) {
            if (data == null || data.length() !in 2..120) return
            val points = List(data.length()) { data.optDouble(it) }
            if (points.any { !it.isFinite() || kotlin.math.abs(it) > 1e9 }) return
            val values = if (meter == Meter.COMPASS) History.unwrap(points) else points
            add("${meter.title} · ${meter.unit}" to values)
        }
        if (type == RecordType.ENV) {
            append(Meter.SOUND, fields.optJSONArray("curveDb"))
            append(Meter.LIGHT, fields.optJSONArray("curveLux"))
        }
        if (type == RecordType.MONITOR) channels().forEach { (meter, channel) ->
            append(meter, channel.optJSONArray("curve"))
        }
    }

    fun details(): String = buildList<String> {
        fun number(key: String, title: String, unit: String) {
            fields.number(key)?.let { add("$title　${it.pretty()}$unit") }
        }
        fun label(key: String, title: String) {
            fields.label(key)?.let { add("$title　$it") }
        }
        location?.let { add("地点　$it") }
        if (row.note.isNotBlank() && row.note != location) add("备注　${row.note}")
        when (type) {
            RecordType.DECIBEL -> {
                if (fields.optString("valueKind") == "current") add("读数类型　保存时的声级")
                if (fields.optString("valueKind") == "leq") add("测量报告　主读数为估算 Leq")
                number("durationSec", "有效测量", " 秒")
                number("threshold", "提醒阈值", " dB")
                fields.number("overSec")?.let { over ->
                    val duration = fields.number("durationSec")
                    val ratio = if (duration != null && duration > 0 && over in 0.0..duration)
                        String.format(Locale.CHINA, "（%.1f%%）", over * 100 / duration) else ""
                    add("累计超限　" + String.format(Locale.CHINA, "%.2f 秒", over) + ratio)
                }
                number("leq", "估算 Leq（未计权）", " dB")
                number("max", "最大值", " dB")
                number("min", "最小值", " dB")
                number("avg", "平均值", " dB")
                number("peak", "峰值", " dB")
                number("offset", "校准偏移", " dB")
            }
            RecordType.TILT -> {
                number("tiltX", "横滚 X", "°")
                number("tiltY", "俯仰 Y", "°")
                (fields.opt("leveled") as? Boolean)?.let { add(if (it) "已水平" else "未水平") }
            }
            RecordType.AZIMUTH -> {
                status?.let { add("方向　$it") }
                if (fields.optBoolean("locked")) add("已锁定方位，磁场为保存时读数")
                number("target", "目标角度", "°")
                number("turn", "转向偏差（右正左负）", "°")
                number("field", "磁场强度", " μT")
                number("declination", "磁偏角", "°")
                when (fields.optString("northReference")) {
                    "magnetic" -> add("方向基准　磁北")
                    "true_manual" -> add("方向基准　真北（手动校正）")
                    else -> Unit
                }
            }
            RecordType.LUX -> {
                label("rating", "照度评价")
                number("level", "照度等级", "")
            }
            RecordType.ALTITUDE -> {
                number("pressureHpa", "气压", " hPa")
                number("seaLevelPressureHpa", "参考气压", " hPa")
                number("relativeMeters", "相对高度", " m")
            }
            RecordType.ENV -> {
                label("scene", "场景")
                label("gradeLabel", "综合评价")
                number("durationSec", "检测时长", " 秒")
                number("avgDb", "平均噪声", " dB")
                label("noiseLabel", "噪声评价")
                number("dbSpread", "噪声波动", " dB")
                number("avgLux", "平均照度", " lx")
                label("lightLabel", "光照评价")
                number("luxSpread", "照度波动", " lx")
                number("dbJump", "最大噪声跳变", " dB")
                number("luxJump", "最大照度跳变", " lx")
                number("offset", "校准偏移", " dB")
                label("breakdown", "分项评分\n")
                label("basis", "评分依据\n")
                label("advice", "改善建议\n")
                add("评分基于手机传感器和经验阈值，仅供参考。")
                val weights = fields.optJSONArray("weights")
                if (fields.opt("hasAudio") == false && weights?.optInt(0) != 0) add("未获得噪声数据")
                if (fields.opt("hasLight") == false && weights?.optInt(1) != 0) add("未获得照度数据")
            }
            RecordType.MONITOR -> {
                fields.number("durationMs")?.let { add("有效时长　${(it / 1000).pretty()} 秒") }
                channels().forEach { (meter, channel) ->
                    val reading = channel.number("value")?.let { "${it.pretty()} ${meter.unit}" } ?: "无有效读数"
                    add("${meter.title}　$reading　${channel.optString("hint")}".trimEnd())
                }
                number("offset", "分贝校准偏移", " dB")
                number("declination", "磁偏角", "°")
            }
            RecordType.UNKNOWN -> add("旧版或未识别的记录类型，已保留原始数据。")
        }
        if (type != RecordType.UNKNOWN && row.extra.isNotBlank() && row.extraJson() == null)
            add("部分参数无法解析，可查看原始信息。")
    }.joinToString("\n")
}
