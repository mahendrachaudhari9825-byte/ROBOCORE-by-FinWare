package com.example.display

import android.app.Activity
import android.content.pm.ActivityInfo
import android.provider.Settings
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.model.DisplayPreferences
import com.example.model.DisplayProfile
import com.example.model.DisplayState
import com.example.model.OrientationPreference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class DisplayControlManager {

    private val _displayState = MutableStateFlow(DisplayState())
    val displayState: StateFlow<DisplayState> = _displayState.asStateFlow()

    fun syncFromPreferences(
        prefs: DisplayPreferences,
        activity: Activity?,
        forceFullScreen: Boolean = false
    ) {
        val canWrite = activity?.let { Settings.System.canWrite(it) } ?: false
        _displayState.update {
            it.copy(
                appBrightness = prefs.appBrightness.coerceIn(0.05f, 1.0f),
                isFullScreen = forceFullScreen || prefs.fullScreenDefault,
                keepScreenAwake = prefs.keepScreenAwake,
                orientation = prefs.orientation,
                activeProfile = prefs.defaultProfile,
                canWriteSystemSettings = canWrite
            )
        }
        activity?.let { applyToActivity(it, _displayState.value) }
    }

    fun applyToActivity(activity: Activity, state: DisplayState = _displayState.value) {
        val window = activity.window ?: return
        val params = window.attributes
        params.screenBrightness = if (state.isDarkOverlayActive) {
            0.01f
        } else {
            state.appBrightness.coerceIn(0.05f, 1.0f)
        }
        window.attributes = params

        if (state.keepScreenAwake) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        val targetOrientation = when (state.orientation) {
            OrientationPreference.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationPreference.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            OrientationPreference.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        if (activity.requestedOrientation != targetOrientation) {
            activity.requestedOrientation = targetOrientation
        }

        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (state.isFullScreen || state.isDarkOverlayActive) {
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun setAppBrightness(value: Float, activity: Activity?): Float {
        val clamped = value.coerceIn(0.05f, 1.0f)
        _displayState.update { it.copy(appBrightness = clamped, isDarkOverlayActive = false) }
        activity?.let { applyToActivity(it) }
        return clamped
    }

    fun setOrientation(orientation: OrientationPreference, activity: Activity?) {
        _displayState.update { it.copy(orientation = orientation) }
        activity?.let { applyToActivity(it) }
    }

    fun setFullScreen(enabled: Boolean, activity: Activity?) {
        _displayState.update { it.copy(isFullScreen = enabled) }
        activity?.let { applyToActivity(it) }
    }

    fun setKeepScreenAwake(enabled: Boolean, activity: Activity?) {
        _displayState.update { it.copy(keepScreenAwake = enabled) }
        activity?.let { applyToActivity(it) }
    }

    fun setDarkOverlay(enabled: Boolean, activity: Activity?) {
        _displayState.update {
            it.copy(
                isDarkOverlayActive = enabled,
                activeProfile = if (enabled) DisplayProfile.DARK_DISPLAY else DisplayProfile.NORMAL
            )
        }
        activity?.let { applyToActivity(it) }
    }

    fun setProfile(profile: DisplayProfile, activity: Activity?) {
        _displayState.update { current ->
            when (profile) {
                DisplayProfile.NORMAL -> current.copy(
                    activeProfile = profile,
                    isDarkOverlayActive = false,
                    isFullScreen = false,
                    appBrightness = 0.75f
                )
                DisplayProfile.NIGHT -> current.copy(
                    activeProfile = profile,
                    isDarkOverlayActive = false,
                    appBrightness = 0.22f
                )
                DisplayProfile.PRESENTATION -> current.copy(
                    activeProfile = profile,
                    isDarkOverlayActive = false,
                    isFullScreen = true,
                    keepScreenAwake = true,
                    orientation = OrientationPreference.LANDSCAPE
                )
                DisplayProfile.LOW_POWER -> current.copy(
                    activeProfile = profile,
                    isDarkOverlayActive = false,
                    appBrightness = 0.35f,
                    keepScreenAwake = false
                )
                DisplayProfile.STANDBY -> current.copy(
                    activeProfile = profile,
                    isDarkOverlayActive = false,
                    appBrightness = 0.18f
                )
                DisplayProfile.DARK_DISPLAY -> current.copy(
                    activeProfile = profile,
                    isDarkOverlayActive = true
                )
            }
        }
        activity?.let { applyToActivity(it) }
    }

    fun toggleCalibrationGrid() {
        _displayState.update { it.copy(showCalibrationGrid = !it.showCalibrationGrid) }
    }

    fun toggleBoundaryTest() {
        _displayState.update { it.copy(showBoundaryTest = !it.showBoundaryTest) }
    }

    fun toggleCenterMarker() {
        _displayState.update { it.copy(showCenterMarker = !it.showCenterMarker) }
    }

    fun refreshSystemWriteCapability(activity: Activity?) {
        val canWrite = activity?.let { Settings.System.canWrite(it) } ?: false
        _displayState.update { it.copy(canWriteSystemSettings = canWrite) }
    }
}
