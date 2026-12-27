package com.example.liangyiliang.ui.home

import android.content.Context
import android.hardware.Sensor
import com.example.liangyiliang.R
import com.example.liangyiliang.sensor.DeviceSensors

enum class ModuleType(val key: String) {
    DECIBEL("decibel"), ENV_CHECK("environment"), LEVEL("level"), COMPASS("compass"),
    SPECTRUM("spectrum"), LIGHT("light"), TORCH("torch"), ALTITUDE("altitude"), SENSOR_LAB("lab")
}

object FavoriteTools {
    const val LIMIT = 8
    val defaults = listOf(ModuleType.DECIBEL, ModuleType.LEVEL, ModuleType.COMPASS, ModuleType.LIGHT)
    private val byKey = ModuleType.entries.filterNot { it == ModuleType.SENSOR_LAB }.associateBy { it.key }

    // 未配置和主动清空是两种不同的状态。
    fun decode(raw: String?): List<ModuleType> = raw?.split(',')
        ?.mapNotNull(byKey::get)?.distinct()?.take(LIMIT) ?: defaults

    fun encode(tools: List<ModuleType>): String = tools.filter { it.key in byKey }
        .distinct().take(LIMIT).joinToString(",") { it.key }
}

data class ModuleItem(
    val type: ModuleType,
    val title: String,
    val desc: String,
    val available: Boolean,
    val reason: String?
)

data class Hardware(val label: Int, val supported: Boolean, val color: Int, val icon: Int,
    val tools: String, val permission: String? = null)

object ModuleCatalog {

    fun hardware(context: Context): List<Hardware> = listOf(
        Hardware(R.string.sensor_mic, DeviceSensors.hasMicrophone(context), R.color.accent, R.drawable.ic_mic,
            "分贝仪、频谱分析、环境检测", android.Manifest.permission.RECORD_AUDIO),
        Hardware(R.string.lab_name_accel, DeviceSensors.hasAccelerometer(context), R.color.success, R.drawable.ic_motion,
            "水平仪、指南针、体感游戏"),
        Hardware(R.string.lab_name_mag, DeviceSensors.hasMagnetometer(context), R.color.secondary, R.drawable.ic_declination,
            "指南针"),
        Hardware(R.string.lab_name_light, DeviceSensors.hasLight(context), R.color.amber, R.drawable.ic_sun,
            "光照计、环境检测"),
        Hardware(R.string.sensor_pressure, DeviceSensors.hasSensor(context, Sensor.TYPE_PRESSURE), R.color.violet,
            R.drawable.ic_pressure, "海拔仪"),
        Hardware(R.string.sensor_flash, DeviceSensors.hasFlash(context), R.color.amber, R.drawable.ic_flash,
            "手电筒", android.Manifest.permission.CAMERA)
    )

    fun build(context: Context, hardware: List<Hardware> = hardware(context)): List<ModuleItem> {
        fun supports(label: Int) = hardware.any { it.label == label && it.supported }
        val mic = supports(R.string.sensor_mic)
        val accel = supports(R.string.lab_name_accel)
        val mag = supports(R.string.lab_name_mag)
        val light = supports(R.string.lab_name_light)
        val pressure = supports(R.string.sensor_pressure)
        val flash = supports(R.string.sensor_flash)
        val envAvailable = mic || light

        return listOf(
            item(context, ModuleType.DECIBEL, R.string.module_decibel, R.string.module_decibel_desc, mic, R.string.unavailable_mic),
            item(context, ModuleType.ENV_CHECK, R.string.module_env_check, R.string.module_env_check_desc, envAvailable, R.string.unavailable_env),
            item(context, ModuleType.LEVEL, R.string.module_level, R.string.module_level_desc, accel, R.string.unavailable_accel),
            item(context, ModuleType.COMPASS, R.string.module_compass, R.string.module_compass_desc, mag && accel, if (accel) R.string.unavailable_mag else R.string.unavailable_accel),
            item(context, ModuleType.SPECTRUM, R.string.home_spectrum, R.string.module_spectrum_desc, mic, R.string.unavailable_mic),
            item(context, ModuleType.LIGHT, R.string.module_light, R.string.module_light_desc, light, R.string.unavailable_light),
            item(context, ModuleType.TORCH, R.string.module_torch, R.string.module_torch_desc, flash, R.string.unavailable_torch),
            item(context, ModuleType.ALTITUDE, R.string.home_altitude, R.string.module_altitude_desc, pressure, R.string.unavailable_pressure)
        )
    }

    private fun item(
        context: Context,
        type: ModuleType,
        titleRes: Int,
        descRes: Int,
        available: Boolean,
        reasonRes: Int
    ) = ModuleItem(
        type = type,
        title = context.getString(titleRes),
        desc = context.getString(descRes),
        available = available,
        reason = if (available) null else context.getString(reasonRes)
    )
}
