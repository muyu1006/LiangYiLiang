package com.example.liangyiliang.ui.torch

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/** 仅关闭本页成功点亮的闪光灯。每次重新授权或重试都重新查询硬件。 */
internal class TorchController(context: Context) {
    enum class Failure { BUSY, DENIED, UNAVAILABLE, INTERRUPTED }
    private val manager = context.applicationContext.getSystemService(CameraManager::class.java)
    private var cameraId: String? = null
    private var callback: CameraManager.TorchCallback? = null
    private var owned = false
    private var confirmed = false
    var maxLevel = 1
        private set
    var defaultLevel = 1
        private set

    fun connect(onLoss: (Failure) -> Unit): Failure? = attempt {
        val mgr = checkNotNull(manager)
        val id = mgr.cameraIdList.map { it to mgr.getCameraCharacteristics(it) }
            .filter { it.second[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true }
            .maxByOrNull { if (it.second[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_BACK) 1 else 0 }
            ?.first ?: return@attempt Failure.UNAVAILABLE
        cameraId = id
        if (Build.VERSION.SDK_INT >= 33) {
            val info = mgr.getCameraCharacteristics(id)
            maxLevel = (info[CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL] ?: 1).coerceAtLeast(1)
            defaultLevel = (info[CameraCharacteristics.FLASH_INFO_STRENGTH_DEFAULT_LEVEL] ?: 1).coerceIn(1, maxLevel)
        }
        val observer = object : CameraManager.TorchCallback() {
            override fun onTorchModeUnavailable(cameraId: String) {
                if (callback !== this || cameraId != id) return
                owned = false
                confirmed = false
                onLoss(Failure.BUSY)
            }

            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (callback !== this || cameraId != id || !owned) return
                if (enabled) confirmed = true
                else if (confirmed) {
                    owned = false
                    confirmed = false
                    onLoss(Failure.INTERRUPTED)
                }
            }
        }
        mgr.registerTorchCallback(observer, Handler(Looper.getMainLooper()))
        callback = observer
        null
    }

    fun switch(on: Boolean, level: Int = defaultLevel): Failure? {
        if (!on && !owned) return null
        return attempt {
            val id = checkNotNull(cameraId)
            val mgr = checkNotNull(manager)
            if (on && Build.VERSION.SDK_INT >= 33 && maxLevel > 1) {
                mgr.turnOnTorchWithStrengthLevel(id, level.coerceIn(1, maxLevel))
            } else {
                mgr.setTorchMode(id, on)
            }
            if (!on) confirmed = false
            owned = on
            null
        }
    }

    fun release() {
        callback?.let { runCatching { manager?.unregisterTorchCallback(it) } }
        callback = null
        switch(false)
    }

    private inline fun attempt(action: () -> Failure?): Failure? = try {
        action()
    } catch (_: SecurityException) {
        Failure.DENIED
    } catch (error: CameraAccessException) {
        when (error.reason) {
            CameraAccessException.CAMERA_IN_USE, CameraAccessException.MAX_CAMERAS_IN_USE -> Failure.BUSY
            else -> Failure.UNAVAILABLE
        }
    } catch (_: RuntimeException) {
        Failure.UNAVAILABLE
    }
}
