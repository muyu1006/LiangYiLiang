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
    private var callback: CameraManager.TorchCallback? = null
    private val cameraId by lazy { findCameraId() }
    val available: Boolean get() = cameraId != null

    fun observeUnavailable(onUnavailable: () -> Unit) {
        val mgr = manager ?: return
        val id = cameraId ?: return
        val observer = object : CameraManager.TorchCallback() {
            override fun onTorchModeUnavailable(cameraId: String) {
                if (callback === this && cameraId == id) onUnavailable()
            }
        }
        runCatching { mgr.registerTorchCallback(observer, android.os.Handler(android.os.Looper.getMainLooper())) }
            .onSuccess { callback = observer }
    }

    fun setTorch(on: Boolean): Boolean {
        // 未成功开启过时，不关闭其他应用开启的灯。
        if (!on && !torchOn) return true
        val mgr = manager ?: return false
        val id = cameraId ?: return false
        return try {
            mgr.setTorchMode(id, on)
            torchOn = on
            true
        } catch (_: Exception) {
            false
        }
    }

    fun release() {
        callback?.let { runCatching { manager?.unregisterTorchCallback(it) } }
        callback = null
        setTorch(false)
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
