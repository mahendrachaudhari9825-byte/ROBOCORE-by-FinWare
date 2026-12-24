package com.example.model

enum class DeviceCategory(val label: String) {
    TELEVISION("Television"),
    SPEAKER("Audio / Speaker"),
    DISPLAY("Smart Display"),
    MICROCONTROLLER("Robotics Controller"),
    REMOTE("Bluetooth Remote"),
    OTHER("External Device")
}

enum class DeviceConnectionMethod(val label: String) {
    LOCAL_WIFI_DIAL("Wi-Fi (DIAL)"),
    LOCAL_WIFI_UPNP("Wi-Fi (UPnP / SSDP)"),
    LOCAL_WIFI_NSD("Wi-Fi (mDNS / NSD)"),
    ANDROID_TV_REMOTE("Android TV Remote"),
    BLUETOOTH("Bluetooth Paired"),
    USB_SERIAL("USB / OTG"),
    COMPANION_BRIDGE("Companion Integration"),
    MANUAL_IP("Manual Local IP")
}

enum class DeviceConnectionStatus(val label: String) {
    DETECTED("Detected"),
    CONNECTING("Connecting"),
    CONNECTED("Connected"),
    DISCONNECTED("Disconnected"),
    UNREACHABLE("Unreachable"),
    ERROR("Error")
}

enum class CapabilityState(val label: String) {
    DETECTED("Detected"),
    SUPPORTED("Supported"),
    AVAILABLE_BUT_UNTESTED("Available (Untested)"),
    PERMISSION_REQUIRED("Permission / Pairing Required"),
    UNSUPPORTED("Unsupported"),
    UNKNOWN("Unknown"),
    DISCONNECTED("Disconnected")
}

enum class DeviceCapabilityKey(val label: String) {
    APP_LAUNCH("App Launching"),
    YOUTUBE_LAUNCH("Launch YouTube"),
    DEEP_LINK_SEARCH("In-App Search"),
    NAV_DPAD("D-Pad Navigation"),
    NAV_BACK("Back / Home / Menu"),
    MEDIA_PLAY_PAUSE("Play / Pause Media"),
    VOLUME_CONTROL("Volume Up / Down"),
    VOLUME_MUTE("Mute Audio"),
    CHANNEL_CONTROL("Live TV Channels"),
    LIVE_TV_INPUT("TV Input / HDMI"),
    POWER_STATE("Standby / Wake Check"),
    VISUAL_VERIFICATION("Camera TV Screen Check")
}

data class DeviceCapabilityStatus(
    val key: DeviceCapabilityKey,
    val state: CapabilityState,
    val protocolHint: String = "",
    val reason: String = ""
)

data class TvHardwareProfile(
    val chipset: String = "HiSilicon Hi3751V350",
    val board: String = "bigfish",
    val platform: String = "HiDPT / HiSilicon",
    val abi: String = "ARMv7 / armeabi-v7a (32-bit)",
    val cpuSummary: String = "4 cores @ ~1000 MHz • 128 MB heap",
    val reportedOsPie: String = "Android 9 Pie (API 28)",
    val reportedOsSettings: String = "Android 12 (Reported discrepancy)",
    val runtimeOsDetected: String = "Unverified until probed",
    val buildFingerprint: String = "PPR1.180610.001",
    val incrementalBuild: String = "eng.fuyu.20250723.094727",
    val rooted: Boolean = false,
    val hdcpLevel: String = "HDCP 2.2",
    val dialApplicationUrl: String? = null,
    val upnpAvTransportUrl: String? = null,
    val upnpRenderingControlUrl: String? = null,
    val androidTvRemotePortOpen: Boolean = false,
    val isAndroidTvPaired: Boolean = false,
    val adbPortOpen: Boolean = false,
    val probedProtocolsSummary: String = "Not yet probed on local network"
)

data class RegisteredDevice(
    val deviceId: String,
    val name: String,
    val category: DeviceCategory = DeviceCategory.TELEVISION,
    val manufacturer: String = "Unknown",
    val model: String = "Smart TV",
    val connectionType: DeviceConnectionMethod = DeviceConnectionMethod.LOCAL_WIFI_DIAL,
    val ipAddress: String = "",
    val port: Int = 0,
    val baseUrl: String = "",
    val hardwareAddress: String = "",
    val connectionStatus: DeviceConnectionStatus = DeviceConnectionStatus.DISCONNECTED,
    val capabilities: Map<DeviceCapabilityKey, DeviceCapabilityStatus> = emptyMap(),
    val lastSuccessfulConnectionMs: Long? = null,
    val permissionStatus: String = "None required",
    val currentTaskStatus: String = "Idle",
    val tvProfile: TvHardwareProfile? = null,
    val isUserAdded: Boolean = false,
    val notes: String = ""
)

enum class DeviceTaskStatus(val label: String) {
    PLANNED("PLANNED"),
    RUNNING("RUNNING"),
    WAITING("WAITING"),
    REQUIRES_REVIEW("REQUIRES REVIEW"),
    COMPLETED("COMPLETED"),
    FAILED("FAILED"),
    CANCELLED("CANCELLED"),
    UNKNOWN("UNKNOWN")
}

data class DeviceTaskStep(
    val index: Int,
    val actionLabel: String,
    val targetDeviceId: String,
    val capabilityRequired: DeviceCapabilityKey?,
    val status: DeviceTaskStatus = DeviceTaskStatus.PLANNED,
    val detail: String = "",
    val verified: Boolean = false
)

data class DeviceTaskExecution(
    val taskId: String,
    val instruction: String,
    val targetDeviceId: String?,
    val targetDeviceName: String,
    val status: DeviceTaskStatus,
    val steps: List<DeviceTaskStep>,
    val currentStepIndex: Int = 0,
    val summary: String,
    val recoverySuggestion: String? = null,
    val startedAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class UniversalSearchHit(
    val id: String,
    val title: String,
    val subtitle: String,
    val sourceDeviceId: String?,
    val sourceDeviceName: String,
    val sourceApp: String,
    val isExecutable: Boolean,
    val actionHint: String,
    val queryText: String = ""
)

data class SensorDataRecord(
    val sensorId: String,
    val sourceName: String,
    val timestampMs: Long,
    val value: String?,
    val unit: String,
    val isValid: Boolean,
    val confidence: Float?,
    val connectionState: HardwareStatusLabel
)

data class DeviceContextMemory(
    val activeDeviceId: String? = null,
    val activeDeviceName: String? = null,
    val activeAppName: String? = null,
    val lastQuery: String? = null,
    val lastClarificationPrompt: String? = null,
    val pendingConfirmationCommand: String? = null,
    val pendingConfirmationPrompt: String? = null
)

data class DeviceControlUiState(
    val registeredDevices: List<RegisteredDevice> = emptyList(),
    val selectedDeviceId: String? = null,
    val isDiscovering: Boolean = false,
    val lastDiscoverySummary: String = "No discovery scan run yet. Tap Discover Devices on Wi-Fi.",
    val activeTaskExecution: DeviceTaskExecution? = null,
    val recentTasks: List<DeviceTaskExecution> = emptyList(),
    val universalSearchResults: List<UniversalSearchHit> = emptyList(),
    val lastSearchQuery: String = "",
    val discoveryLogs: List<String> = emptyList(),
    val deviceContext: DeviceContextMemory = DeviceContextMemory(),
    val sensorRecords: List<SensorDataRecord> = emptyList(),
    val tvPairingState: com.example.devices.TvRemotePairingState = com.example.devices.TvRemotePairingState()
) {
    val activeDevice: RegisteredDevice?
        get() = registeredDevices.firstOrNull { it.deviceId == selectedDeviceId }
            ?: registeredDevices.firstOrNull { it.connectionStatus == DeviceConnectionStatus.CONNECTED }
            ?: registeredDevices.firstOrNull()

    val connectedTelevision: RegisteredDevice?
        get() = registeredDevices.firstOrNull {
            it.category == DeviceCategory.TELEVISION &&
                it.connectionStatus == DeviceConnectionStatus.CONNECTED
        } ?: registeredDevices.firstOrNull {
            it.category == DeviceCategory.TELEVISION && it.deviceId == selectedDeviceId
        }
}
