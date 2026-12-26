package com.example.liangyiliang.ui.torch

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager

/**
 * 补光灯控制：CameraManager.setTorchMode 直接开关闪光灯。
 */
class TorchController(context: Context) {

    private val manager = context.applicationContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private var torchOn = false

    val cameraId: String? by lazy { findCameraId() }

    val available: Boolean get() = cameraId != null

    fun setTorch(on: Boolean): Boolean {
        val id = cameraId ?: return false
        return try {
            manager?.setTorchMode(id, on)
            torchOn = on
            true
        } catch (e: Exception) {
            false
        }
    }

    fun isOn(): Boolean = torchOn

    fun release() {
        runCatching { setTorch(false) }
    }

    private fun findCameraId(): String? {
        val mgr = manager ?: return null
        return try {
            var fallback: String? = null
            mgr.cameraIdList.forEach { id ->
                val characteristics = mgr.getCameraCharacteristics(id)
                val flash = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) ?: false
                val facing = characteristics.get(CameraCharacteristics.LENS_FACING)
                if (flash) {
                    if (facing == CameraCharacteristics.LENS_FACING_BACK) return id
                    if (fallback == null) fallback = id
                }
            }
            fallback
        } catch (e: Exception) {
            null
        }
    }
}
