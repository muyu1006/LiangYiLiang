package com.example.liangyiliang.ui.settings

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import com.example.liangyiliang.ui.home.ModuleCatalog

class DeviceInfo(context: Context) {
    val hardware = ModuleCatalog.hardware(context)
    private val tools = ModuleCatalog.build(context, hardware)
    val supported = tools.filter { it.available }
    val total = tools.size
    val sensorCount = context.getSystemService(SensorManager::class.java)?.getSensorList(Sensor.TYPE_ALL)?.size ?: 0
    val name = if (Build.MODEL.startsWith(Build.BRAND, ignoreCase = true)) Build.MODEL else "${Build.BRAND} ${Build.MODEL}"

    fun describe(context: Context): String {
        val mode = context.displayMode()
        val missing = tools.filterNot { it.available }
        return listOf(
            "品牌　${Build.BRAND}",
            "型号　${Build.MODEL}",
            "系统　Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）",
            "显示分辨率　${mode.first} × ${mode.second} px",
            "传感器　$sensorCount 个",
            "\n支持的工具（${supported.size}）",
            supported.joinToString("、") { it.title }.ifEmpty { "无" },
            "\n不支持的工具（${missing.size}）",
            missing.joinToString("\n") { "${it.title} · ${it.reason}" }.ifEmpty { "无" }
        ).joinToString("\n")
    }

    @Suppress("DEPRECATION")
    private fun Context.displayMode(): Pair<Int, Int> {
        val display = if (Build.VERSION.SDK_INT >= 30) this.display
            else getSystemService(android.view.WindowManager::class.java)?.defaultDisplay
        val mode = display?.mode
        val metrics = resources.displayMetrics
        return (mode?.physicalWidth ?: metrics.widthPixels) to (mode?.physicalHeight ?: metrics.heightPixels)
    }
}
