package com.example.liangyiliang.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Format {

    private val timeFormat = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
    private val fullTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)

    fun time(timestamp: Long): String = timeFormat.format(Date(timestamp))

    fun fullTime(timestamp: Long): String = fullTimeFormat.format(Date(timestamp))

    fun two(value: Float): String = String.format(Locale.CHINA, "%.2f", value)

    fun one(value: Float): String = String.format(Locale.CHINA, "%.1f", value)

    fun zero(value: Float): String = String.format(Locale.CHINA, "%.0f", value)

    fun signed(value: Float, unit: String): String {
        val prefix = if (value > 0) "+" else ""
        return "$prefix${one(value)}$unit"
    }
}
