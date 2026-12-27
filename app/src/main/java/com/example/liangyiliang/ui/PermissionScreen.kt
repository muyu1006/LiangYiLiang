package com.example.liangyiliang.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.liangyiliang.R
import com.example.liangyiliang.sensor.DeviceSensors

// 权限只在点击授权时申请。系统对话框返回时以实际权限为准，避免启动两次采集。
abstract class PermissionScreen(private val permission: String) : BaseScreenFragment() {
    private var requested = false
    private val request = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (isResumed && view != null) checkAccess()
    }

    protected fun hasPermission() =
        ContextCompat.checkSelfPermission(requireContext(), permission) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requested = savedInstanceState?.getBoolean("requested") ?: false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("requested", requested)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        checkAccess()
    }

    private fun checkAccess() {
        val audio = permission == Manifest.permission.RECORD_AUDIO
        val icon = if (audio) R.drawable.ic_mic else R.drawable.ic_flash
        val supported = if (audio) DeviceSensors.hasMicrophone(requireContext()) else DeviceSensors.hasFlash(requireContext())
        if (!supported) {
            status(R.string.status_hardware, if (audio) R.string.unavailable_mic else R.string.unavailable_torch, icon)
        } else if (hasPermission()) {
            content()
            onAuthorized()
        } else {
            val blocked = requested && !shouldShowRequestPermissionRationale(permission)
            status(if (audio) R.string.permission_needed else R.string.status_camera,
                if (blocked) R.string.status_blocked else if (audio) R.string.permission_needed_hint else R.string.status_cam_hint,
                icon, if (blocked) R.string.permission_go_settings else R.string.permission_grant) {
                if (blocked) {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", requireContext().packageName, null)))
                } else {
                    requested = true
                    request.launch(permission)
                }
            }
        }
    }

    protected abstract fun onAuthorized()
}

abstract class MicrophoneScreen : PermissionScreen(Manifest.permission.RECORD_AUDIO) {
    protected var pausedByUser = false
    protected abstract fun startAudio(): Boolean

    override fun onAuthorized() {
        if (!pausedByUser && !startAudio()) audioFailure()
    }

    protected fun audioFailure() {
        if (!isResumed || !hasPermission()) return
        status(R.string.status_mic, R.string.microphone_help, R.drawable.ic_mic, R.string.retry_load) {
            if (isResumed && startAudio()) content()
        }
    }
}
