package com.example.core

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.model.PermissionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PermissionManager(private val context: Context) {

    private val _status = MutableStateFlow(readCurrentStatus())
    val status: StateFlow<PermissionStatus> = _status.asStateFlow()

    fun refresh(
        micRationale: Boolean = _status.value.micRationaleNeeded,
        cameraRationale: Boolean = _status.value.cameraRationaleNeeded,
        micPermanentlyDenied: Boolean = _status.value.micPermanentlyDenied,
        cameraPermanentlyDenied: Boolean = _status.value.cameraPermanentlyDenied
    ) {
        val micGranted = hasPermission(Manifest.permission.RECORD_AUDIO)
        val camGranted = hasPermission(Manifest.permission.CAMERA)
        _status.value = PermissionStatus(
            micGranted = micGranted,
            cameraGranted = camGranted,
            micRationaleNeeded = if (micGranted) false else micRationale,
            cameraRationaleNeeded = if (camGranted) false else cameraRationale,
            micPermanentlyDenied = if (micGranted) false else micPermanentlyDenied,
            cameraPermanentlyDenied = if (camGranted) false else cameraPermanentlyDenied
        )
    }

    fun onMicPermissionResult(granted: Boolean, shouldShowRationale: Boolean) {
        refresh(
            micRationale = !granted && shouldShowRationale,
            micPermanentlyDenied = !granted && !shouldShowRationale
        )
    }

    fun onCameraPermissionResult(granted: Boolean, shouldShowRationale: Boolean) {
        refresh(
            cameraRationale = !granted && shouldShowRationale,
            cameraPermanentlyDenied = !granted && !shouldShowRationale
        )
    }

    fun hasMicrophonePermission(): Boolean = hasPermission(Manifest.permission.RECORD_AUDIO)

    fun hasCameraPermission(): Boolean = hasPermission(Manifest.permission.CAMERA)

    fun canWriteSystemSettings(): Boolean = Settings.System.canWrite(context)

    fun createAppDetailsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun createWriteSettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun readCurrentStatus(): PermissionStatus = PermissionStatus(
        micGranted = hasPermission(Manifest.permission.RECORD_AUDIO),
        cameraGranted = hasPermission(Manifest.permission.CAMERA)
    )
}
