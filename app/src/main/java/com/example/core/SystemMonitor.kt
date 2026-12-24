package com.example.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.example.model.BatteryStatus
import com.example.model.NetworkState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SystemMonitor(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val timeFormatter = SimpleDateFormat("hh:mm a", Locale.getDefault())
    private val dateFormatter = SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault())

    private val _batteryStatus = MutableStateFlow(readInitialBattery())
    val batteryStatus: StateFlow<BatteryStatus> = _batteryStatus.asStateFlow()

    private val _networkState = MutableStateFlow(readCurrentNetwork())
    val networkState: StateFlow<NetworkState> = _networkState.asStateFlow()

    private val _currentTime = MutableStateFlow(formatTime())
    val currentTime: StateFlow<String> = _currentTime.asStateFlow()

    private val _currentDate = MutableStateFlow(formatDate())
    val currentDate: StateFlow<String> = _currentDate.asStateFlow()

    private var clockJob: Job? = null
    private var batteryReceiverRegistered = false
    private var networkCallbackRegistered = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            intent?.let { updateBatteryFromIntent(it) }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _networkState.value = readCurrentNetwork()
        }

        override fun onLost(network: Network) {
            _networkState.value = readCurrentNetwork()
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            _networkState.value = readCurrentNetwork()
        }
    }

    fun start() {
        if (!batteryReceiverRegistered) {
            try {
                val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
                val sticky = ContextCompat.registerReceiver(
                    context,
                    batteryReceiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                sticky?.let { updateBatteryFromIntent(it) }
                batteryReceiverRegistered = true
            } catch (_: Exception) {
                _batteryStatus.value = readInitialBattery()
            }
        }
        if (!networkCallbackRegistered) {
            try {
                connectivityManager.registerDefaultNetworkCallback(networkCallback)
                networkCallbackRegistered = true
            } catch (_: Exception) {
                _networkState.value = readCurrentNetwork()
            }
        }
        if (clockJob == null || clockJob?.isActive != true) {
            clockJob = scope.launch {
                while (isActive) {
                    _currentTime.value = formatTime()
                    _currentDate.value = formatDate()
                    delay(15_000L)
                }
            }
        }
    }

    fun stop() {
        if (batteryReceiverRegistered) {
            try {
                context.unregisterReceiver(batteryReceiver)
            } catch (_: Exception) {
            }
            batteryReceiverRegistered = false
        }
        if (networkCallbackRegistered) {
            try {
                connectivityManager.unregisterNetworkCallback(networkCallback)
            } catch (_: Exception) {
            }
            networkCallbackRegistered = false
        }
        clockJob?.cancel()
        clockJob = null
    }

    fun refreshNow() {
        _networkState.value = readCurrentNetwork()
        _currentTime.value = formatTime()
        _currentDate.value = formatDate()
        _batteryStatus.value = readInitialBattery()
    }

    fun isCameraHardwareAvailable(): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

    fun isMicrophoneHardwareAvailable(): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)

    fun isSpeechRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context)

    fun deviceSummary(): String =
        "${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    private fun readInitialBattery(): BatteryStatus {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val charging = bm?.isCharging ?: false
        return if (pct in 0..100) {
            BatteryStatus(
                percentage = pct,
                isCharging = charging,
                statusLabel = if (charging) "$pct% Charging" else "$pct%"
            )
        } else {
            BatteryStatus(-1, false, "Unavailable")
        }
    }

    private fun updateBatteryFromIntent(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        _batteryStatus.value = if (pct in 0..100) {
            BatteryStatus(
                percentage = pct,
                isCharging = charging,
                statusLabel = if (charging) "$pct% Charging" else "$pct%"
            )
        } else {
            BatteryStatus(-1, false, "Unavailable")
        }
    }

    private fun readCurrentNetwork(): NetworkState {
        val activeNetwork = connectivityManager.activeNetwork ?: return NetworkState(
            isConnected = false,
            isWifi = false,
            transportLabel = "Offline"
        )
        val caps = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return NetworkState(
            isConnected = false,
            isWifi = false,
            transportLabel = "Offline"
        )
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        val isCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        val label = when {
            !hasInternet -> "No Internet"
            isWifi -> "Wi-Fi Connected"
            isCellular -> "Mobile Data"
            else -> "Online"
        }
        return NetworkState(
            isConnected = hasInternet,
            isWifi = isWifi,
            transportLabel = label
        )
    }

    private fun formatTime(): String = timeFormatter.format(Date())

    private fun formatDate(): String = dateFormatter.format(Date())
}
