package com.example.devices

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.model.CapabilityState
import com.example.model.DeviceCapabilityKey
import com.example.model.DeviceCapabilityStatus
import com.example.model.DeviceCategory
import com.example.model.DeviceConnectionMethod
import com.example.model.DeviceConnectionStatus
import com.example.model.RegisteredDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Collections

data class DiscoveryScanReport(
    val devices: List<RegisteredDevice>,
    val logs: List<String>,
    val summary: String
)

class DeviceDiscoveryManager(
    private val context: Context,
    private val ssdpDialClient: SsdpDialClient,
    private val capabilityManager: DeviceCapabilityManager
) {

    suspend fun discoverAll(hasCameraPermission: Boolean): DiscoveryScanReport = withContext(Dispatchers.IO) {
        val logs = mutableListOf<String>()
        val discoveredMap = linkedMapOf<String, RegisteredDevice>()

        // 1. SSDP / UPnP / DIAL Local Wi-Fi Discovery
        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = try {
            wifiMgr?.createMulticastLock("robocore_ssdp")?.apply {
                setReferenceCounted(true)
                acquire()
            }
        } catch (_: Exception) {
            null
        }

        try {
            val ssdpHits = ssdpDialClient.discoverSsdpEndpoints(timeoutMs = 2200)
            logs += "SSDP M-SEARCH returned ${ssdpHits.size} endpoint response(s)."
            val uniqueIps = linkedMapOf<String, SsdpDiscoveryResponse>()
            ssdpHits.forEach { hit ->
                val key = hit.hostIp.ifBlank { hit.locationUrl }
                if (!uniqueIps.containsKey(key) || hit.locationUrl.isNotBlank()) {
                    uniqueIps[key] = hit
                }
            }
            for ((hostIp, ssdp) in uniqueIps) {
                val desc = if (ssdp.locationUrl.isNotBlank()) {
                    ssdpDialClient.fetchDeviceDescription(ssdp.locationUrl)
                } else null

                val dialUrl = desc?.dialApplicationUrl ?: ssdpDialClient.probeDialBaseUrl(hostIp)
                val androidTvOpen = ssdpDialClient.probeTcpPort(hostIp, 6466) || ssdpDialClient.probeTcpPort(hostIp, 6467)
                val adbOpen = ssdpDialClient.probeTcpPort(hostIp, 5555)
                val isTv = desc?.friendlyName?.contains("TV", ignoreCase = true) == true ||
                    dialUrl != null ||
                    ssdp.stHeader.contains("dial", ignoreCase = true) ||
                    ssdp.stHeader.contains("MediaRenderer", ignoreCase = true) ||
                    androidTvOpen

                val id = "net_${hostIp.replace('.', '_')}"
                val devName = desc?.friendlyName ?: "Smart TV ($hostIp)"
                val caps = capabilityManager.buildTvCapabilities(
                    isConnected = true,
                    dialUrl = dialUrl,
                    avTransportUrl = desc?.avTransportControlUrl,
                    renderingControlUrl = desc?.renderingControlUrl,
                    androidTvRemoteOpen = androidTvOpen,
                    adbPortOpen = adbOpen,
                    hasCameraPermission = hasCameraPermission
                )
                val method = when {
                    dialUrl != null -> DeviceConnectionMethod.LOCAL_WIFI_DIAL
                    desc?.avTransportControlUrl != null || desc?.renderingControlUrl != null -> DeviceConnectionMethod.LOCAL_WIFI_UPNP
                    androidTvOpen -> DeviceConnectionMethod.ANDROID_TV_REMOTE
                    else -> DeviceConnectionMethod.LOCAL_WIFI_NSD
                }
                val profile = if (isTv) {
                    capabilityManager.createHiSiliconReferenceProfile(
                        dialUrl = dialUrl,
                        avTransportUrl = desc?.avTransportControlUrl,
                        renderingControlUrl = desc?.renderingControlUrl,
                        androidTvRemoteOpen = androidTvOpen,
                        adbPortOpen = adbOpen,
                        serverHeader = desc?.serverHeader ?: ssdp.serverHeader
                    )
                } else null

                discoveredMap[id] = RegisteredDevice(
                    deviceId = id,
                    name = devName,
                    category = if (isTv) DeviceCategory.TELEVISION else DeviceCategory.OTHER,
                    manufacturer = desc?.manufacturer ?: "Network Device",
                    model = desc?.modelName ?: "SSDP Device",
                    connectionType = method,
                    ipAddress = hostIp,
                    port = if (dialUrl != null) 8008 else 1900,
                    baseUrl = dialUrl ?: ssdp.locationUrl,
                    connectionStatus = DeviceConnectionStatus.DETECTED,
                    capabilities = caps,
                    lastSuccessfulConnectionMs = System.currentTimeMillis(),
                    permissionStatus = if (androidTvOpen) "Pairing PIN required for Remote v2" else "Local LAN reachable",
                    currentTaskStatus = "Ready to connect",
                    tvProfile = profile,
                    notes = "SSDP Server: ${ssdp.serverHeader.ifBlank { "No server header" }}"
                )
            }
        } catch (e: Exception) {
            logs += "SSDP discovery error: ${e.localizedMessage ?: "Wi-Fi multicast blocked"}"
        } finally {
            try {
                if (multicastLock?.isHeld == true) multicastLock.release()
            } catch (_: Exception) {
            }
        }

        // 2. NsdManager mDNS Scan (Google Cast / Android TV Remote / DIAL)
        val nsdServices = scanNsdServices(durationMs = 1500)
        logs += "mDNS / NSD scan found ${nsdServices.size} service(s)."
        for (svc in nsdServices) {
            val hostIp = svc.host?.hostAddress.orEmpty()
            if (hostIp.isBlank()) continue
            val id = "net_${hostIp.replace('.', '_')}"
            if (!discoveredMap.containsKey(id)) {
                val dialUrl = ssdpDialClient.probeDialBaseUrl(hostIp)
                val androidTvOpen = svc.serviceType.contains("androidtvremote", ignoreCase = true) ||
                    ssdpDialClient.probeTcpPort(hostIp, 6466)
                val adbOpen = ssdpDialClient.probeTcpPort(hostIp, 5555)
                discoveredMap[id] = RegisteredDevice(
                    deviceId = id,
                    name = svc.serviceName.ifBlank { "Android TV ($hostIp)" },
                    category = DeviceCategory.TELEVISION,
                    manufacturer = "mDNS / Google Cast / TV",
                    model = svc.serviceType,
                    connectionType = if (androidTvOpen) DeviceConnectionMethod.ANDROID_TV_REMOTE else DeviceConnectionMethod.LOCAL_WIFI_NSD,
                    ipAddress = hostIp,
                    port = svc.port,
                    baseUrl = dialUrl.orEmpty(),
                    connectionStatus = DeviceConnectionStatus.DETECTED,
                    capabilities = capabilityManager.buildTvCapabilities(
                        isConnected = true,
                        dialUrl = dialUrl,
                        avTransportUrl = null,
                        renderingControlUrl = null,
                        androidTvRemoteOpen = androidTvOpen,
                        adbPortOpen = adbOpen,
                        hasCameraPermission = hasCameraPermission
                    ),
                    tvProfile = capabilityManager.createHiSiliconReferenceProfile(
                        dialUrl = dialUrl,
                        androidTvRemoteOpen = androidTvOpen,
                        adbPortOpen = adbOpen
                    ),
                    notes = "Discovered via mDNS (${svc.serviceType})"
                )
            }
        }

        // 3. Paired Bluetooth Devices (bonded only — zero location permission needed)
        val btDevices = scanBondedBluetoothDevices(logs)
        btDevices.forEach { discoveredMap[it.deviceId] = it }

        val list = discoveredMap.values.toList()
        val summary = if (list.isEmpty()) {
            "No local-network TV or paired Bluetooth device responded. Ensure Wi-Fi is connected on the same subnet or add TV IP manually."
        } else {
            "Detected ${list.size} device(s) across Wi-Fi SSDP/NSD & paired Bluetooth."
        }
        DiscoveryScanReport(devices = list, logs = logs, summary = summary)
    }

    suspend fun probeTelevisionIp(
        ipAddress: String,
        customName: String = "HiSilicon Smart TV",
        hasCameraPermission: Boolean
    ): RegisteredDevice = withContext(Dispatchers.IO) {
        val cleanIp = ipAddress.trim()
        val dialUrl = ssdpDialClient.probeDialBaseUrl(cleanIp)
        val androidTvOpen = ssdpDialClient.probeTcpPort(cleanIp, 6466) || ssdpDialClient.probeTcpPort(cleanIp, 6467)
        val adbOpen = ssdpDialClient.probeTcpPort(cleanIp, 5555)
        val httpUpnpPort = listOf(49152, 56789, 8008, 7676, 60000).firstOrNull {
            ssdpDialClient.probeTcpPort(cleanIp, it)
        }
        val anyOpen = dialUrl != null || androidTvOpen || adbOpen || httpUpnpPort != null

        val status = if (anyOpen) DeviceConnectionStatus.CONNECTED else DeviceConnectionStatus.UNREACHABLE
        val caps = capabilityManager.buildTvCapabilities(
            isConnected = anyOpen,
            dialUrl = dialUrl,
            avTransportUrl = null,
            renderingControlUrl = null,
            androidTvRemoteOpen = androidTvOpen,
            adbPortOpen = adbOpen,
            hasCameraPermission = hasCameraPermission
        )
        val profile = capabilityManager.createHiSiliconReferenceProfile(
            dialUrl = dialUrl,
            androidTvRemoteOpen = androidTvOpen,
            adbPortOpen = adbOpen
        )
        RegisteredDevice(
            deviceId = "tv_ip_${cleanIp.replace('.', '_')}",
            name = customName.ifBlank { "Smart TV ($cleanIp)" },
            category = DeviceCategory.TELEVISION,
            manufacturer = "HiSilicon / HiDPT",
            model = "Hi3751V350 (bigfish)",
            connectionType = when {
                dialUrl != null -> DeviceConnectionMethod.LOCAL_WIFI_DIAL
                androidTvOpen -> DeviceConnectionMethod.ANDROID_TV_REMOTE
                else -> DeviceConnectionMethod.MANUAL_IP
            },
            ipAddress = cleanIp,
            port = if (dialUrl != null) 8008 else (httpUpnpPort ?: 6466),
            baseUrl = dialUrl.orEmpty(),
            connectionStatus = status,
            capabilities = caps,
            lastSuccessfulConnectionMs = if (anyOpen) System.currentTimeMillis() else null,
            permissionStatus = when {
                !anyOpen -> "TV unreachable at $cleanIp on DIAL/Remote/ADB ports"
                androidTvOpen -> "Pairing PIN required for Android TV Remote"
                adbOpen -> "ADB port open (authorization required on TV)"
                else -> "DIAL HTTP reachable"
            },
            currentTaskStatus = if (anyOpen) "Connected & Probed" else "Unreachable",
            tvProfile = profile,
            isUserAdded = true,
            notes = profile.probedProtocolsSummary
        )
    }

    private suspend fun scanNsdServices(durationMs: Long): List<NsdServiceInfo> {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return emptyList()
        val found = Collections.synchronizedList(mutableListOf<NsdServiceInfo>())
        val types = listOf("_googlecast._tcp.", "_androidtvremote2._tcp.", "_dial._tcp.")
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()

        for (type in types) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    try {
                        @Suppress("DEPRECATION")
                        nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo?, errorCode: Int) = Unit
                            override fun onServiceResolved(resolved: NsdServiceInfo) {
                                found.add(resolved)
                            }
                        })
                    } catch (_: Exception) {
                    }
                }
                override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            }
            try {
                nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
                listeners += listener
            } catch (_: Exception) {
            }
        }

        delay(durationMs)
        for (l in listeners) {
            try {
                nsd.stopServiceDiscovery(l)
            } catch (_: Exception) {
            }
        }
        return found.toList()
    }

    @SuppressLint("MissingPermission")
    private fun scanBondedBluetoothDevices(logs: MutableList<String>): List<RegisteredDevice> {
        val hasPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED
        }
        if (!hasPerm) {
            logs += "Bluetooth bonded scan skipped (BLUETOOTH_CONNECT not granted)."
            return emptyList()
        }
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        if (adapter == null || !adapter.isEnabled) {
            logs += "Bluetooth adapter is disabled or unavailable."
            return emptyList()
        }
        val bonded: Set<BluetoothDevice> = adapter.bondedDevices ?: emptySet()
        logs += "Bluetooth bonded scan found ${bonded.size} paired device(s)."
        return bonded.map { dev ->
            val name = dev.name ?: "Bluetooth Device (${dev.address})"
            val isTvOrMedia = name.contains("TV", ignoreCase = true) ||
                name.contains("Remote", ignoreCase = true) ||
                dev.bluetoothClass?.majorDeviceClass == android.bluetooth.BluetoothClass.Device.Major.AUDIO_VIDEO
            RegisteredDevice(
                deviceId = "bt_${dev.address.replace(":", "")}",
                name = name,
                category = if (name.contains("TV", true)) DeviceCategory.TELEVISION else if (isTvOrMedia) DeviceCategory.SPEAKER else DeviceCategory.REMOTE,
                manufacturer = "Bluetooth Paired",
                model = dev.address,
                connectionType = DeviceConnectionMethod.BLUETOOTH,
                hardwareAddress = dev.address,
                connectionStatus = DeviceConnectionStatus.DETECTED,
                capabilities = mapOf(
                    DeviceCapabilityKey.MEDIA_PLAY_PAUSE to DeviceCapabilityStatus(
                        DeviceCapabilityKey.MEDIA_PLAY_PAUSE,
                        CapabilityState.AVAILABLE_BUT_UNTESTED,
                        protocolHint = "Bluetooth A2DP / AVRCP",
                        reason = "Paired via Bluetooth; requires active profile connection."
                    ),
                    DeviceCapabilityKey.NAV_DPAD to DeviceCapabilityStatus(
                        DeviceCapabilityKey.NAV_DPAD,
                        CapabilityState.PERMISSION_REQUIRED,
                        protocolHint = "Bluetooth HID Remote",
                        reason = "Direct TV control requires Bluetooth HID pairing profile from TV side."
                    )
                ),
                permissionStatus = "Bluetooth paired",
                notes = "Bonded Bluetooth device (${dev.address})"
            )
        }
    }
}
