package com.example.liangyiliang.sensor

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor

/**
 * 启动时的可用性检测：不假设设备具备全部传感器。
 */
object DeviceSensors {

    fun hasMicrophone(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)

    fun hasFlash(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)

    fun hasSensor(context: Context, type: Int): Boolean {
        val hub = SensorHub(context)
        val available = hub.has(type)
        hub.stop()
        return available
    }

    fun hasAccelerometer(context: Context) = hasSensor(context, Sensor.TYPE_ACCELEROMETER)

    fun hasMagnetometer(context: Context) = hasSensor(context, Sensor.TYPE_MAGNETIC_FIELD)

    fun hasLight(context: Context) = hasSensor(context, Sensor.TYPE_LIGHT)
}
