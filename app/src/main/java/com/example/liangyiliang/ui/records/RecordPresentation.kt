package com.example.liangyiliang.ui.records

import androidx.core.view.isVisible
import com.example.liangyiliang.R
import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.databinding.RecordIconBinding
import com.example.liangyiliang.ui.home.ModuleType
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
        RecordType.DECIBEL -> fields.number("peak")?.let { "峰值 ${it.pretty()} dB" }
        RecordType.ALTITUDE -> fields.number("pressureHpa")?.let { "${it.pretty()} hPa" }
        RecordType.ENV -> fields.label("gradeLabel")
        RecordType.UNKNOWN -> null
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
                label("gradeLabel", "综合评价")
                number("durationSec", "检测时长", " 秒")
                number("avgDb", "平均噪声", " dB")
                label("noiseLabel", "噪声评价")
                number("dbSpread", "噪声波动", " dB")
                number("avgLux", "平均照度", " lx")
                label("lightLabel", "光照评价")
                number("luxSpread", "照度波动", " lx")
                if (fields.opt("hasAudio") == false) add("未获得噪声数据")
                if (fields.opt("hasLight") == false) add("未获得照度数据")
            }
            RecordType.UNKNOWN -> add("旧版或未识别的记录类型，已保留原始数据。")
        }
        if (type != RecordType.UNKNOWN && row.extra.isNotBlank() && row.extraJson() == null)
            add("部分参数无法解析，可查看原始信息。")
    }.joinToString("\n")
}
