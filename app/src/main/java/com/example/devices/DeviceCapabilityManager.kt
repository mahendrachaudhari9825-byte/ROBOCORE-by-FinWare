package com.example.devices

import com.example.model.CapabilityState
import com.example.model.DeviceCapabilityKey
import com.example.model.DeviceCapabilityStatus
import com.example.model.DeviceConnectionStatus
import com.example.model.RegisteredDevice
import com.example.model.TvHardwareProfile

class DeviceCapabilityManager {

    fun buildTvCapabilities(
        isConnected: Boolean,
        dialUrl: String?,
        avTransportUrl: String?,
        renderingControlUrl: String?,
        androidTvRemoteOpen: Boolean,
        adbPortOpen: Boolean,
        hasCameraPermission: Boolean,
        androidTvPaired: Boolean = false
    ): Map<DeviceCapabilityKey, DeviceCapabilityStatus> {
        if (!isConnected) {
            return DeviceCapabilityKey.entries.associateWith { key ->
                if (key == DeviceCapabilityKey.VISUAL_VERIFICATION) {
                    DeviceCapabilityStatus(
                        key = key,
                        state = if (hasCameraPermission) CapabilityState.SUPPORTED else CapabilityState.PERMISSION_REQUIRED,
                        protocolHint = "Phone CameraX + Gemini Vision",
                        reason = if (hasCameraPermission) "Optional phone camera TV check ready." else "Requires Camera permission."
                    )
                } else {
                    DeviceCapabilityStatus(
                        key = key,
                        state = CapabilityState.DISCONNECTED,
                        reason = "TV is currently disconnected or unreachable."
                    )
                }
            }
        }

        val map = linkedMapOf<DeviceCapabilityKey, DeviceCapabilityStatus>()

        map[DeviceCapabilityKey.YOUTUBE_LAUNCH] = when {
            dialUrl != null -> DeviceCapabilityStatus(
                DeviceCapabilityKey.YOUTUBE_LAUNCH,
                CapabilityState.SUPPORTED,
                protocolHint = "DIAL HTTP ($dialUrl/YouTube)",
                reason = "DIAL endpoint detected on TV."
            )
            androidTvRemoteOpen -> DeviceCapabilityStatus(
                DeviceCapabilityKey.YOUTUBE_LAUNCH,
                CapabilityState.PERMISSION_REQUIRED,
                protocolHint = "Android TV Remote (Port 6466/6467)",
                reason = "Requires pairing PIN authorization on TV."
            )
            else -> DeviceCapabilityStatus(
                DeviceCapabilityKey.YOUTUBE_LAUNCH,
                CapabilityState.UNSUPPORTED,
                reason = "TV did not expose DIAL or remote launch service."
            )
        }

        map[DeviceCapabilityKey.APP_LAUNCH] = when {
            dialUrl != null -> DeviceCapabilityStatus(
                DeviceCapabilityKey.APP_LAUNCH,
                CapabilityState.AVAILABLE_BUT_UNTESTED,
                protocolHint = "DIAL HTTP ($dialUrl)",
                reason = "DIAL supports registered apps such as YouTube/Netflix if installed on TV."
            )
            androidTvRemoteOpen -> DeviceCapabilityStatus(
                DeviceCapabilityKey.APP_LAUNCH,
                CapabilityState.PERMISSION_REQUIRED,
                protocolHint = "Android TV Remote",
                reason = "Pairing required before app launch intents."
            )
            else -> DeviceCapabilityStatus(
                DeviceCapabilityKey.APP_LAUNCH,
                CapabilityState.UNSUPPORTED,
                reason = "No supported app launch protocol detected on TV."
            )
        }

        map[DeviceCapabilityKey.DEEP_LINK_SEARCH] = when {
            dialUrl != null -> DeviceCapabilityStatus(
                DeviceCapabilityKey.DEEP_LINK_SEARCH,
                CapabilityState.AVAILABLE_BUT_UNTESTED,
                protocolHint = "DIAL launch query payload",
                reason = "In-app search works only if the TV YouTube DIAL receiver accepts query payloads."
            )
            else -> DeviceCapabilityStatus(
                DeviceCapabilityKey.DEEP_LINK_SEARCH,
                CapabilityState.UNSUPPORTED,
                reason = "TV does not expose a cross-app search or keyboard input API."
            )
        }

        val remoteHint = when {
            androidTvPaired -> CapabilityState.SUPPORTED to "Android TV Remote v2 TLS paired — full D-Pad & key injection active."
            androidTvRemoteOpen -> CapabilityState.PERMISSION_REQUIRED to "Android TV Remote pairing required (tap Pair TV & enter 6-char PIN)."
            adbPortOpen -> CapabilityState.AVAILABLE_BUT_UNTESTED to "ADB TCP port 5555 open; requires user-authorized RSA trust on TV."
            else -> CapabilityState.UNSUPPORTED to "No D-Pad / remote navigation interface exposed over Wi-Fi."
        }
        val remoteProto = if (androidTvPaired) "Android TV Remote v2 (Paired)" else if (androidTvRemoteOpen) "Android TV Remote v2" else if (adbPortOpen) "Authorized ADB" else "None"
        map[DeviceCapabilityKey.NAV_DPAD] = DeviceCapabilityStatus(
            DeviceCapabilityKey.NAV_DPAD,
            remoteHint.first,
            protocolHint = remoteProto,
            reason = remoteHint.second
        )
        map[DeviceCapabilityKey.NAV_BACK] = DeviceCapabilityStatus(
            DeviceCapabilityKey.NAV_BACK,
            remoteHint.first,
            protocolHint = remoteProto,
            reason = remoteHint.second
        )

        map[DeviceCapabilityKey.VOLUME_CONTROL] = when {
            androidTvPaired -> DeviceCapabilityStatus(
                DeviceCapabilityKey.VOLUME_CONTROL,
                CapabilityState.SUPPORTED,
                protocolHint = "Android TV Remote v2 (Paired)",
                reason = "Volume Up / Down / Mute keys sent directly over TLS remote socket."
            )
            renderingControlUrl != null -> DeviceCapabilityStatus(
                DeviceCapabilityKey.VOLUME_CONTROL,
                CapabilityState.SUPPORTED,
                protocolHint = "UPnP RenderingControl",
                reason = "UPnP SetVolume / GetVolume endpoint exposed."
            )
            androidTvRemoteOpen -> DeviceCapabilityStatus(
                DeviceCapabilityKey.VOLUME_CONTROL,
                CapabilityState.PERMISSION_REQUIRED,
                protocolHint = "Android TV Remote",
                reason = "Requires Android TV Remote pairing."
            )
            else -> DeviceCapabilityStatus(
                DeviceCapabilityKey.VOLUME_CONTROL,
                CapabilityState.UNSUPPORTED,
                reason = "TV did not expose UPnP RenderingControl volume API."
            )
        }

        map[DeviceCapabilityKey.VOLUME_MUTE] = map[DeviceCapabilityKey.VOLUME_CONTROL]!!.copy(
            key = DeviceCapabilityKey.VOLUME_MUTE
        )

        map[DeviceCapabilityKey.MEDIA_PLAY_PAUSE] = when {
            androidTvPaired -> DeviceCapabilityStatus(
                DeviceCapabilityKey.MEDIA_PLAY_PAUSE,
                CapabilityState.SUPPORTED,
                protocolHint = "Android TV Remote v2 (Paired)",
                reason = "Play, Pause, Rewind, Fast-Forward, Next & Prev keys active."
            )
            avTransportUrl != null -> DeviceCapabilityStatus(
                DeviceCapabilityKey.MEDIA_PLAY_PAUSE,
                CapabilityState.SUPPORTED,
                protocolHint = "UPnP AVTransport",
                reason = "UPnP Play / Pause endpoint exposed."
            )
            androidTvRemoteOpen -> DeviceCapabilityStatus(
                DeviceCapabilityKey.MEDIA_PLAY_PAUSE,
                CapabilityState.PERMISSION_REQUIRED,
                protocolHint = "Android TV Remote",
                reason = "Requires Android TV Remote pairing."
            )
            else -> DeviceCapabilityStatus(
                DeviceCapabilityKey.MEDIA_PLAY_PAUSE,
                CapabilityState.UNSUPPORTED,
                reason = "TV did not expose UPnP AVTransport playback API."
            )
        }

        map[DeviceCapabilityKey.CHANNEL_CONTROL] = if (androidTvPaired) {
            DeviceCapabilityStatus(
                DeviceCapabilityKey.CHANNEL_CONTROL,
                CapabilityState.SUPPORTED,
                protocolHint = "Android TV Remote v2 (Paired)",
                reason = "Channel Up / Down key events active."
            )
        } else {
            DeviceCapabilityStatus(
                DeviceCapabilityKey.CHANNEL_CONTROL,
                CapabilityState.UNSUPPORTED,
                reason = "Pair Android TV Remote v2 for Channel Up / Down keys."
            )
        }
        map[DeviceCapabilityKey.LIVE_TV_INPUT] = if (androidTvPaired) {
            DeviceCapabilityStatus(
                DeviceCapabilityKey.LIVE_TV_INPUT,
                CapabilityState.SUPPORTED,
                protocolHint = "Android TV Remote v2 (Paired)",
                reason = "TV Input / HDMI switcher key active."
            )
        } else {
            DeviceCapabilityStatus(
                DeviceCapabilityKey.LIVE_TV_INPUT,
                CapabilityState.UNSUPPORTED,
                reason = "Pair Android TV Remote v2 to send Input / HDMI switch key."
            )
        }
        map[DeviceCapabilityKey.POWER_STATE] = DeviceCapabilityStatus(
            DeviceCapabilityKey.POWER_STATE,
            if (androidTvPaired) CapabilityState.SUPPORTED else CapabilityState.DETECTED,
            protocolHint = if (androidTvPaired) "Android TV Remote v2 (Power Key)" else "TCP / SSDP Reachability",
            reason = if (androidTvPaired) {
                "Power standby/wake key supported via paired TLS remote."
            } else {
                "Network reachability can be checked; pair Remote v2 or use IR blaster for power."
            }
        )
        map[DeviceCapabilityKey.VISUAL_VERIFICATION] = DeviceCapabilityStatus(
            DeviceCapabilityKey.VISUAL_VERIFICATION,
            if (hasCameraPermission) CapabilityState.SUPPORTED else CapabilityState.PERMISSION_REQUIRED,
            protocolHint = "Phone CameraX + Gemini Vision",
            reason = if (hasCameraPermission) {
                "Optional camera screen verification enabled when you take a photo."
            } else {
                "Grant Camera permission to visually verify TV screen state."
            }
        )
        return map
    }

    fun checkCapability(device: RegisteredDevice?, key: DeviceCapabilityKey): DeviceCapabilityStatus {
        if (device == null) {
            return DeviceCapabilityStatus(key, CapabilityState.DISCONNECTED, reason = "No target device selected or connected.")
        }
        if (device.connectionStatus != DeviceConnectionStatus.CONNECTED &&
            key != DeviceCapabilityKey.VISUAL_VERIFICATION
        ) {
            return DeviceCapabilityStatus(
                key,
                CapabilityState.DISCONNECTED,
                reason = "${device.name} is ${device.connectionStatus.label}."
            )
        }
        return device.capabilities[key] ?: DeviceCapabilityStatus(
            key,
            CapabilityState.UNKNOWN,
            reason = "Capability not yet probed on ${device.name}."
        )
    }

    fun createHiSiliconReferenceProfile(
        dialUrl: String? = null,
        avTransportUrl: String? = null,
        renderingControlUrl: String? = null,
        androidTvRemoteOpen: Boolean = false,
        adbPortOpen: Boolean = false,
        serverHeader: String = ""
    ): TvHardwareProfile {
        val protocols = buildList {
            if (dialUrl != null) add("DIAL ($dialUrl)")
            if (avTransportUrl != null) add("UPnP AVTransport")
            if (renderingControlUrl != null) add("UPnP RenderingControl")
            if (androidTvRemoteOpen) add("Android TV Remote Port")
            if (adbPortOpen) add("ADB TCP :5555")
        }.ifEmpty { listOf("No open control protocols verified yet") }.joinToString(", ")

        val osDetected = when {
            serverHeader.contains("Android/9", ignoreCase = true) -> "Confirmed Android 9 via SSDP header"
            serverHeader.contains("Android/12", ignoreCase = true) -> "Confirmed Android 12 via SSDP header"
            serverHeader.isNotBlank() -> "SSDP Server: $serverHeader (API level discrepancy unconfirmed)"
            else -> "Pending live network probe (Pie 9 vs Settings 12 reported)"
        }

        return TvHardwareProfile(
            runtimeOsDetected = osDetected,
            dialApplicationUrl = dialUrl,
            upnpAvTransportUrl = avTransportUrl,
            upnpRenderingControlUrl = renderingControlUrl,
            androidTvRemotePortOpen = androidTvRemoteOpen,
            adbPortOpen = adbPortOpen,
            probedProtocolsSummary = protocols
        )
    }
}
