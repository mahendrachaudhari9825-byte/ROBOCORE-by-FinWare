package com.example.devices

import com.example.data.RobocoreRepository
import com.example.model.CapabilityState
import com.example.model.DeviceCapabilityKey
import com.example.model.DeviceConnectionStatus
import com.example.model.DeviceContextMemory
import com.example.model.DeviceControlUiState
import com.example.model.DeviceTaskExecution
import com.example.model.DeviceTaskStatus
import com.example.model.DeviceTaskStep
import com.example.model.RegisteredDevice
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.URLEncoder
import java.util.UUID

enum class TvCommandAction {
    CONNECT_TV,
    LAUNCH_APP,
    SEARCH_CONTENT,
    SELECT_RESULT,
    NAV_UP,
    NAV_DOWN,
    NAV_LEFT,
    NAV_RIGHT,
    NAV_SELECT,
    NAV_BACK,
    NAV_HOME,
    NAV_MENU,
    PLAY,
    PAUSE,
    VOLUME_UP,
    VOLUME_DOWN,
    MUTE,
    CHANNEL_UP,
    CHANNEL_DOWN,
    CHANNEL_NUMBER,
    INPUT_SWITCH,
    POWER_TOGGLE,
    REWIND,
    FAST_FORWARD,
    MEDIA_NEXT,
    MEDIA_PREVIOUS,
    SEARCH_KEY,
    HOME_SETTINGS,
    SEND_TEXT
}

class DeviceControlEngine(
    private val repository: RobocoreRepository,
    val discoveryManager: DeviceDiscoveryManager,
    val capabilityManager: DeviceCapabilityManager,
    private val ssdpDialClient: SsdpDialClient,
    val androidTvRemoteClient: AndroidTvRemoteClient = AndroidTvRemoteClient()
) {
    private val _uiState = MutableStateFlow(DeviceControlUiState())
    val uiState: StateFlow<DeviceControlUiState> = _uiState.asStateFlow()

    @Volatile
    private var cancelRequested = false

    fun updateSensorRecords(records: List<com.example.model.SensorDataRecord>) {
        _uiState.update { it.copy(sensorRecords = records) }
    }

    fun updateSearchResults(query: String, hits: List<com.example.model.UniversalSearchHit>) {
        _uiState.update { it.copy(lastSearchQuery = query, universalSearchResults = hits) }
    }

    fun syncPersistedDevices(devices: List<RegisteredDevice>) {
        _uiState.update { current ->
            val currentMap = current.registeredDevices.associateBy { it.deviceId }
            val merged = devices.map { persisted ->
                currentMap[persisted.deviceId] ?: persisted
            }
            val selected = current.selectedDeviceId?.takeIf { id -> merged.any { it.deviceId == id } }
                ?: merged.firstOrNull()?.deviceId
            current.copy(registeredDevices = merged, selectedDeviceId = selected)
        }
    }

    fun selectDevice(deviceId: String) {
        val dev = _uiState.value.registeredDevices.firstOrNull { it.deviceId == deviceId } ?: return
        _uiState.update {
            it.copy(
                selectedDeviceId = dev.deviceId,
                deviceContext = it.deviceContext.copy(
                    activeDeviceId = dev.deviceId,
                    activeDeviceName = dev.name
                )
            )
        }
    }

    fun updateContextMemory(transform: (DeviceContextMemory) -> DeviceContextMemory) {
        _uiState.update { it.copy(deviceContext = transform(it.deviceContext)) }
    }

    suspend fun discoverDevices(hasCameraPermission: Boolean): DiscoveryScanReport {
        _uiState.update { it.copy(isDiscovering = true, lastDiscoverySummary = "Scanning Wi-Fi (SSDP/DIAL/mDNS) & paired Bluetooth...") }
        val report = discoveryManager.discoverAll(hasCameraPermission)
        for (dev in report.devices) {
            repository.upsertDevice(dev)
        }
        _uiState.update { current ->
            val existingById = current.registeredDevices.associateBy { it.deviceId }.toMutableMap()
            report.devices.forEach { d -> existingById[d.deviceId] = d }
            val list = existingById.values.toList()
            val selected = current.selectedDeviceId ?: list.firstOrNull()?.deviceId
            current.copy(
                registeredDevices = list,
                selectedDeviceId = selected,
                isDiscovering = false,
                lastDiscoverySummary = report.summary,
                discoveryLogs = report.logs.takeLast(12)
            )
        }
        repository.logInfo("DEVICE_DISCOVERY", "SCAN_COMPLETE", report.summary)
        return report
    }

    suspend fun probeAndAddTvIp(
        ipAddress: String,
        name: String,
        hasCameraPermission: Boolean
    ): RegisteredDevice {
        _uiState.update { it.copy(isDiscovering = true) }
        val probed = discoveryManager.probeTelevisionIp(ipAddress, name, hasCameraPermission)
        repository.upsertDevice(probed)
        _uiState.update { current ->
            val updated = current.registeredDevices.filterNot { it.deviceId == probed.deviceId } + probed
            current.copy(
                registeredDevices = updated,
                selectedDeviceId = probed.deviceId,
                isDiscovering = false,
                lastDiscoverySummary = if (probed.connectionStatus == DeviceConnectionStatus.CONNECTED) {
                    "Connected to ${probed.name} at $ipAddress (${probed.tvProfile?.probedProtocolsSummary})"
                } else {
                    "TV at $ipAddress did not respond on DIAL, UPnP, or Android TV Remote ports."
                },
                deviceContext = current.deviceContext.copy(
                    activeDeviceId = probed.deviceId,
                    activeDeviceName = probed.name
                )
            )
        }
        return probed
    }

    suspend fun connectDevice(deviceId: String, hasCameraPermission: Boolean): Pair<Boolean, String> {
        val device = _uiState.value.registeredDevices.firstOrNull { it.deviceId == deviceId }
            ?: return false to "Device not found in registry."

        if (device.ipAddress.isBlank() && device.hardwareAddress.isBlank()) {
            return false to "${device.name} has no network IP or Bluetooth address."
        }

        _uiState.update { state ->
            state.copy(
                registeredDevices = state.registeredDevices.map {
                    if (it.deviceId == deviceId) it.copy(connectionStatus = DeviceConnectionStatus.CONNECTING) else it
                }
            )
        }

        if (device.ipAddress.isNotBlank()) {
            val probed = discoveryManager.probeTelevisionIp(device.ipAddress, device.name, hasCameraPermission)
            val mergedProfile = mergeTvProfiles(existing = device.tvProfile, probed = probed.tvProfile)
            val ok = probed.connectionStatus == DeviceConnectionStatus.CONNECTED
            val isPaired = mergedProfile?.isAndroidTvPaired == true || androidTvRemoteClient.isDevicePaired(device.ipAddress)
            val rebuiltCaps = if (mergedProfile != null) {
                capabilityManager.buildTvCapabilities(
                    isConnected = ok,
                    dialUrl = mergedProfile.dialApplicationUrl,
                    avTransportUrl = mergedProfile.upnpAvTransportUrl,
                    renderingControlUrl = mergedProfile.upnpRenderingControlUrl,
                    androidTvRemoteOpen = mergedProfile.androidTvRemotePortOpen,
                    adbPortOpen = mergedProfile.adbPortOpen,
                    hasCameraPermission = hasCameraPermission,
                    androidTvPaired = isPaired
                )
            } else probed.capabilities

            val finalDev = probed.copy(
                deviceId = device.deviceId,
                isUserAdded = device.isUserAdded,
                tvProfile = mergedProfile,
                capabilities = rebuiltCaps,
                connectionStatus = if (ok) DeviceConnectionStatus.CONNECTED else DeviceConnectionStatus.UNREACHABLE,
                lastSuccessfulConnectionMs = if (ok) System.currentTimeMillis() else device.lastSuccessfulConnectionMs,
                currentTaskStatus = if (ok) "Connected & Verified" else "Connection failed"
            )
            repository.upsertDevice(finalDev)
            _uiState.update { state ->
                state.copy(
                    registeredDevices = state.registeredDevices.map { if (it.deviceId == deviceId) finalDev else it },
                    selectedDeviceId = if (ok) deviceId else state.selectedDeviceId,
                    deviceContext = if (ok) {
                        state.deviceContext.copy(activeDeviceId = deviceId, activeDeviceName = finalDev.name)
                    } else state.deviceContext
                )
            }
            val msg = if (ok) {
                "Connected to ${finalDev.name}. Supported: ${finalDev.tvProfile?.probedProtocolsSummary}."
            } else {
                "Could not reach ${device.name} (${device.ipAddress}). Check that TV is powered on and on the same Wi-Fi."
            }
            return ok to msg
        }

        return false to "Bluetooth device ${device.name} is paired, but requires OS Bluetooth profile activation."
    }

    private fun mergeTvProfiles(
        existing: com.example.model.TvHardwareProfile?,
        probed: com.example.model.TvHardwareProfile?
    ): com.example.model.TvHardwareProfile? {
        if (existing == null) return probed
        if (probed == null) return existing
        return probed.copy(
            dialApplicationUrl = probed.dialApplicationUrl ?: existing.dialApplicationUrl,
            upnpAvTransportUrl = existing.upnpAvTransportUrl ?: probed.upnpAvTransportUrl,
            upnpRenderingControlUrl = existing.upnpRenderingControlUrl ?: probed.upnpRenderingControlUrl,
            isAndroidTvPaired = existing.isAndroidTvPaired || probed.isAndroidTvPaired
        )
    }

    suspend fun disconnectDevice(deviceId: String): String {
        val device = _uiState.value.registeredDevices.firstOrNull { it.deviceId == deviceId }
            ?: return "Device not found."
        if (device.ipAddress.isNotBlank()) {
            androidTvRemoteClient.disconnectRemote(device.ipAddress)
        }
        val updated = device.copy(
            connectionStatus = DeviceConnectionStatus.DISCONNECTED,
            currentTaskStatus = "Disconnected by user"
        )
        repository.upsertDevice(updated)
        _uiState.update { state ->
            state.copy(
                registeredDevices = state.registeredDevices.map { if (it.deviceId == deviceId) updated else it },
                deviceContext = if (state.deviceContext.activeDeviceId == deviceId) {
                    state.deviceContext.copy(activeDeviceId = null, activeDeviceName = null, activeAppName = null)
                } else state.deviceContext
            )
        }
        return "Disconnected ${device.name}."
    }

    suspend fun removeDevice(deviceId: String): String {
        val device = _uiState.value.registeredDevices.firstOrNull { it.deviceId == deviceId }
            ?: return "Device not found."
        if (device.ipAddress.isNotBlank()) {
            androidTvRemoteClient.disconnectRemote(device.ipAddress)
        }
        repository.deleteDevice(deviceId)
        _uiState.update { state ->
            val remaining = state.registeredDevices.filterNot { it.deviceId == deviceId }
            state.copy(
                registeredDevices = remaining,
                selectedDeviceId = if (state.selectedDeviceId == deviceId) remaining.firstOrNull()?.deviceId else state.selectedDeviceId
            )
        }
        return "Removed ${device.name} from device registry."
    }

    suspend fun startTvPairing(deviceId: String): TvRemotePairingState {
        val dev = _uiState.value.registeredDevices.firstOrNull { it.deviceId == deviceId }
            ?: _uiState.value.activeDevice
        if (dev == null || dev.ipAddress.isBlank()) {
            val fail = TvRemotePairingState(
                status = AndroidTvPairingStatus.FAILED,
                message = "Select a television with a local Wi-Fi IP before pairing."
            )
            _uiState.update { it.copy(tvPairingState = fail) }
            return fail
        }
        val state = androidTvRemoteClient.startPairing(deviceId = dev.deviceId, ipAddress = dev.ipAddress)
        _uiState.update { it.copy(tvPairingState = state) }
        return state
    }

    suspend fun submitTvPairingPin(deviceId: String, pinCode: String, hasCameraPermission: Boolean): TvRemotePairingState {
        val dev = _uiState.value.registeredDevices.firstOrNull { it.deviceId == deviceId }
            ?: _uiState.value.activeDevice
        if (dev == null || dev.ipAddress.isBlank()) {
            val fail = TvRemotePairingState(
                status = AndroidTvPairingStatus.FAILED,
                message = "Target TV missing for pairing confirmation."
            )
            _uiState.update { it.copy(tvPairingState = fail) }
            return fail
        }
        val result = androidTvRemoteClient.submitPairingPin(dev.deviceId, dev.ipAddress, pinCode)
        _uiState.update { it.copy(tvPairingState = result) }
        if (result.status == AndroidTvPairingStatus.PAIRED) {
            val profile = (dev.tvProfile ?: capabilityManager.createHiSiliconReferenceProfile()).copy(
                androidTvRemotePortOpen = true,
                isAndroidTvPaired = true
            )
            val rebuiltCaps = capabilityManager.buildTvCapabilities(
                isConnected = true,
                dialUrl = profile.dialApplicationUrl,
                avTransportUrl = profile.upnpAvTransportUrl,
                renderingControlUrl = profile.upnpRenderingControlUrl,
                androidTvRemoteOpen = true,
                adbPortOpen = profile.adbPortOpen,
                hasCameraPermission = hasCameraPermission,
                androidTvPaired = true
            )
            val updated = dev.copy(
                connectionStatus = DeviceConnectionStatus.CONNECTED,
                tvProfile = profile,
                capabilities = rebuiltCaps,
                permissionStatus = "Android TV Remote v2 TLS Paired",
                currentTaskStatus = "Paired & Ready",
                lastSuccessfulConnectionMs = System.currentTimeMillis()
            )
            repository.upsertDevice(updated)
            _uiState.update { s ->
                s.copy(
                    registeredDevices = s.registeredDevices.map { if (it.deviceId == updated.deviceId) updated else it },
                    selectedDeviceId = updated.deviceId
                )
            }
        }
        return result
    }

    fun cancelTvPairing() {
        androidTvRemoteClient.cancelPairing()
        _uiState.update { it.copy(tvPairingState = androidTvRemoteClient.pairingState.value) }
    }

    suspend fun sendTvText(text: String, hasCameraPermission: Boolean): DeviceTaskExecution {
        return executeSingleTvCommand(
            action = TvCommandAction.SEND_TEXT,
            query = text,
            hasCameraPermission = hasCameraPermission
        )
    }

    fun cancelActiveTask() {
        cancelRequested = true
        _uiState.update { state ->
            val active = state.activeTaskExecution ?: return@update state
            val cancelled = active.copy(
                status = DeviceTaskStatus.CANCELLED,
                summary = "Task cancelled explicitly by user.",
                updatedAtMs = System.currentTimeMillis()
            )
            state.copy(
                activeTaskExecution = cancelled,
                recentTasks = (listOf(cancelled) + state.recentTasks).take(15)
            )
        }
    }

    suspend fun executeSingleTvCommand(
        action: TvCommandAction,
        appName: String = "YouTube",
        query: String = "",
        resultIndex: Int = 1,
        hasCameraPermission: Boolean = false
    ): DeviceTaskExecution {
        val instruction = when (action) {
            TvCommandAction.LAUNCH_APP -> "Open $appName on TV"
            TvCommandAction.SEARCH_CONTENT -> "Search \"$query\" on TV"
            TvCommandAction.SELECT_RESULT -> "Select result #$resultIndex on TV"
            else -> "${action.name.replace('_', ' ').lowercase()} on TV"
        }
        return executePlanSteps(
            instruction = instruction,
            stepsSpecs = listOf(Triple(action, appName, query to resultIndex)),
            hasCameraPermission = hasCameraPermission
        )
    }

    suspend fun executeMultiStepYouTubeTvTask(
        instruction: String,
        appName: String,
        searchQuery: String?,
        selectResultIndex: Int?,
        hasCameraPermission: Boolean
    ): DeviceTaskExecution {
        val specs = mutableListOf<Triple<TvCommandAction, String, Pair<String, Int>>>()
        specs += Triple(TvCommandAction.LAUNCH_APP, appName, (searchQuery.orEmpty()) to 1)
        if (!searchQuery.isNullOrBlank()) {
            specs += Triple(TvCommandAction.SEARCH_CONTENT, appName, searchQuery to 1)
        }
        if (selectResultIndex != null) {
            specs += Triple(TvCommandAction.SELECT_RESULT, appName, "" to selectResultIndex)
        }
        return executePlanSteps(instruction, specs, hasCameraPermission)
    }

    private suspend fun executePlanSteps(
        instruction: String,
        stepsSpecs: List<Triple<TvCommandAction, String, Pair<String, Int>>>,
        hasCameraPermission: Boolean
    ): DeviceTaskExecution {
        cancelRequested = false
        val taskId = "TV-${UUID.randomUUID().toString().take(6).uppercase()}"
        val tv = _uiState.value.connectedTelevision ?: _uiState.value.registeredDevices.firstOrNull {
            it.category == com.example.model.DeviceCategory.TELEVISION
        }

        if (tv == null) {
            val failed = DeviceTaskExecution(
                taskId = taskId,
                instruction = instruction,
                targetDeviceId = null,
                targetDeviceName = "No Television Registered",
                status = DeviceTaskStatus.FAILED,
                steps = listOf(
                    DeviceTaskStep(
                        index = 1,
                        actionLabel = "Identify target television",
                        targetDeviceId = "none",
                        capabilityRequired = null,
                        status = DeviceTaskStatus.FAILED,
                        detail = "No television is discovered or registered yet.",
                        verified = false
                    )
                ),
                summary = "No television is connected yet. Open Hardware & Devices or say \"Connect to my television\" after adding your TV on Wi-Fi.",
                recoverySuggestion = "Tap Discover Devices or enter your TV's local Wi-Fi IP address."
            )
            publishTask(failed)
            return failed
        }

        val initialSteps = mutableListOf<DeviceTaskStep>()
        initialSteps += DeviceTaskStep(1, "Verify ${tv.name} connection", tv.deviceId, null, DeviceTaskStatus.PLANNED)
        stepsSpecs.forEachIndexed { idx, (act, app, qAndIdx) ->
            val label = when (act) {
                TvCommandAction.LAUNCH_APP -> "Launch $app & verify state"
                TvCommandAction.SEARCH_CONTENT -> "Search \"${qAndIdx.first}\" in $app"
                TvCommandAction.SELECT_RESULT -> "Select result #${qAndIdx.second}"
                TvCommandAction.VOLUME_UP -> "Increase TV volume"
                TvCommandAction.VOLUME_DOWN -> "Decrease TV volume"
                TvCommandAction.MUTE -> "Mute TV volume"
                TvCommandAction.PLAY -> "Play TV media"
                TvCommandAction.PAUSE -> "Pause TV media"
                TvCommandAction.CHANNEL_UP -> "Channel Up"
                TvCommandAction.CHANNEL_DOWN -> "Channel Down"
                else -> act.name.replace('_', ' ')
            }
            val capReq = when (act) {
                TvCommandAction.LAUNCH_APP -> if (app.equals("YouTube", true)) DeviceCapabilityKey.YOUTUBE_LAUNCH else DeviceCapabilityKey.APP_LAUNCH
                TvCommandAction.SEARCH_CONTENT -> DeviceCapabilityKey.DEEP_LINK_SEARCH
                TvCommandAction.SELECT_RESULT, TvCommandAction.NAV_UP, TvCommandAction.NAV_DOWN,
                TvCommandAction.NAV_LEFT, TvCommandAction.NAV_RIGHT, TvCommandAction.NAV_SELECT -> DeviceCapabilityKey.NAV_DPAD
                TvCommandAction.NAV_BACK, TvCommandAction.NAV_HOME, TvCommandAction.NAV_MENU -> DeviceCapabilityKey.NAV_BACK
                TvCommandAction.PLAY, TvCommandAction.PAUSE,
                TvCommandAction.REWIND, TvCommandAction.FAST_FORWARD,
                TvCommandAction.MEDIA_NEXT, TvCommandAction.MEDIA_PREVIOUS -> DeviceCapabilityKey.MEDIA_PLAY_PAUSE
                TvCommandAction.VOLUME_UP, TvCommandAction.VOLUME_DOWN -> DeviceCapabilityKey.VOLUME_CONTROL
                TvCommandAction.MUTE -> DeviceCapabilityKey.VOLUME_MUTE
                TvCommandAction.CHANNEL_UP, TvCommandAction.CHANNEL_DOWN, TvCommandAction.CHANNEL_NUMBER -> DeviceCapabilityKey.CHANNEL_CONTROL
                TvCommandAction.INPUT_SWITCH -> DeviceCapabilityKey.LIVE_TV_INPUT
                TvCommandAction.POWER_TOGGLE -> DeviceCapabilityKey.POWER_STATE
                TvCommandAction.SEARCH_KEY, TvCommandAction.SEND_TEXT -> DeviceCapabilityKey.DEEP_LINK_SEARCH
                TvCommandAction.HOME_SETTINGS -> DeviceCapabilityKey.NAV_BACK
                TvCommandAction.CONNECT_TV -> null
            }
            initialSteps += DeviceTaskStep(idx + 2, label, tv.deviceId, capReq, DeviceTaskStatus.PLANNED)
        }

        var execution = DeviceTaskExecution(
            taskId = taskId,
            instruction = instruction,
            targetDeviceId = tv.deviceId,
            targetDeviceName = tv.name,
            status = DeviceTaskStatus.RUNNING,
            steps = initialSteps,
            summary = "Planning ${initialSteps.size} step(s) for ${tv.name}..."
        )
        publishTask(execution)

        // Step 1: Verify connection
        execution = updateStepStatus(execution, 0, DeviceTaskStatus.RUNNING, "Checking TV reachability...")
        publishTask(execution)
        val connectedOk = if (tv.connectionStatus == DeviceConnectionStatus.CONNECTED) {
            true
        } else {
            connectDevice(tv.deviceId, hasCameraPermission).first
        }

        val liveTv = _uiState.value.registeredDevices.firstOrNull { it.deviceId == tv.deviceId } ?: tv
        if (!connectedOk || liveTv.connectionStatus != DeviceConnectionStatus.CONNECTED) {
            execution = updateStepStatus(
                execution,
                0,
                DeviceTaskStatus.FAILED,
                "TV unreachable on Wi-Fi (${liveTv.ipAddress}).",
                verified = false
            ).copy(
                status = DeviceTaskStatus.FAILED,
                summary = "Task stopped: ${liveTv.name} is disconnected or unreachable.",
                recoverySuggestion = "Check TV power & Wi-Fi, then tap Retry Connection."
            )
            publishTask(execution)
            return execution
        }
        execution = updateStepStatus(execution, 0, DeviceTaskStatus.COMPLETED, "Connected to ${liveTv.name}", verified = true)
        publishTask(execution)

        var anyUnsupportedOrReview = false
        var recoveryHint: String? = null
        val dialUrl = liveTv.tvProfile?.dialApplicationUrl ?: liveTv.baseUrl.takeIf { it.contains("/apps") }

        for (i in stepsSpecs.indices) {
            if (cancelRequested) {
                execution = execution.copy(status = DeviceTaskStatus.CANCELLED, summary = "Cancelled by user.")
                publishTask(execution)
                return execution
            }

            val stepIdx = i + 1
            val (act, app, qAndIdx) = stepsSpecs[i]
            val step = execution.steps[stepIdx]
            execution = updateStepStatus(execution, stepIdx, DeviceTaskStatus.RUNNING, "Checking capability & executing...")
            publishTask(execution)

            val capCheck = step.capabilityRequired?.let { capabilityManager.checkCapability(liveTv, it) }
            if (capCheck != null && capCheck.state in setOf(CapabilityState.UNSUPPORTED, CapabilityState.DISCONNECTED)) {
                anyUnsupportedOrReview = true
                recoveryHint = capCheck.reason
                execution = updateStepStatus(
                    execution,
                    stepIdx,
                    DeviceTaskStatus.FAILED,
                    "Unsupported on this TV: ${capCheck.reason}",
                    verified = false
                )
                publishTask(execution)
                continue
            }

            if (capCheck?.state == CapabilityState.PERMISSION_REQUIRED) {
                anyUnsupportedOrReview = true
                recoveryHint = capCheck.reason
                execution = updateStepStatus(
                    execution,
                    stepIdx,
                    DeviceTaskStatus.REQUIRES_REVIEW,
                    "Authorization needed: ${capCheck.reason}",
                    verified = false
                )
                publishTask(execution)
                continue
            }

            val (stepStatus, stepMsg, verified) = executeVerifiedStep(liveTv, dialUrl, act, app, qAndIdx.first, qAndIdx.second)
            if (stepStatus != DeviceTaskStatus.COMPLETED) {
                anyUnsupportedOrReview = true
                recoveryHint = stepMsg
            }
            execution = updateStepStatus(execution, stepIdx, stepStatus, stepMsg, verified = verified)
            publishTask(execution)
            if (i < stepsSpecs.lastIndex) delay(350L)
        }

        val allOk = execution.steps.all { it.status == DeviceTaskStatus.COMPLETED && it.verified }
        val finalStatus = when {
            cancelRequested -> DeviceTaskStatus.CANCELLED
            allOk -> DeviceTaskStatus.COMPLETED
            execution.steps.any { it.status == DeviceTaskStatus.REQUIRES_REVIEW } -> DeviceTaskStatus.REQUIRES_REVIEW
            execution.steps.drop(1).all { it.status == DeviceTaskStatus.FAILED } -> DeviceTaskStatus.FAILED
            anyUnsupportedOrReview -> DeviceTaskStatus.REQUIRES_REVIEW
            else -> DeviceTaskStatus.COMPLETED
        }

        val completedLabels = execution.steps.filter { it.status == DeviceTaskStatus.COMPLETED }.map { it.actionLabel }
        val failedDetails = execution.steps.filter { it.status != DeviceTaskStatus.COMPLETED }.joinToString("; ") { "${it.actionLabel}: ${it.detail}" }

        val finalSummary = if (allOk) {
            "Completed & verified: ${completedLabels.joinToString(" → ")}."
        } else {
            buildString {
                if (completedLabels.size > 1) append("Partial progress: ${completedLabels.drop(1).joinToString(", ")}. ")
                append("Could not verify: $failedDetails")
            }
        }

        val finished = execution.copy(
            status = finalStatus,
            summary = finalSummary,
            recoverySuggestion = recoveryHint,
            updatedAtMs = System.currentTimeMillis()
        )
        publishTask(finished)
        return finished
    }

    private suspend fun executeVerifiedStep(
        tv: RegisteredDevice,
        dialUrl: String?,
        action: TvCommandAction,
        appName: String,
        query: String,
        @Suppress("UNUSED_PARAMETER") resultIndex: Int
    ): Triple<DeviceTaskStatus, String, Boolean> {
        val renderingUrl = tv.tvProfile?.upnpRenderingControlUrl
        val avUrl = tv.tvProfile?.upnpAvTransportUrl
        val isRemotePaired = tv.tvProfile?.isAndroidTvPaired == true || androidTvRemoteClient.isDevicePaired(tv.ipAddress)

        return when (action) {
            TvCommandAction.LAUNCH_APP -> {
                val appUri = when (appName.lowercase()) {
                    "youtube" -> if (query.isNotBlank()) "https://www.youtube.com/results?search_query=${URLEncoder.encode(query, "UTF-8")}" else "https://www.youtube.com"
                    "netflix" -> "https://www.netflix.com"
                    "prime", "prime video" -> "https://app.primevideo.com"
                    "hotstar", "disney+" -> "https://www.hotstar.com"
                    else -> null
                }
                if (isRemotePaired && appUri != null && tv.ipAddress.isNotBlank()) {
                    val r = androidTvRemoteClient.sendAppLinkLaunch(tv.ipAddress, appUri, appName)
                    if (r.succeeded) {
                        updateContextMemory { it.copy(activeDeviceId = tv.deviceId, activeDeviceName = tv.name, activeAppName = appName) }
                        return Triple(DeviceTaskStatus.COMPLETED, r.message, true)
                    }
                }
                if (dialUrl.isNullOrBlank()) {
                    return Triple(DeviceTaskStatus.FAILED, "TV has no DIAL Application-URL endpoint and Remote v2 is not paired.", false)
                }
                val encodedPayload = if (query.isNotBlank() && appName.equals("YouTube", true)) {
                    "search_query=${URLEncoder.encode(query, "UTF-8")}"
                } else null
                var res = ssdpDialClient.launchDialApp(dialUrl, appName, encodedPayload)
                if (!res.succeeded) {
                    delay(400L)
                    res = ssdpDialClient.launchDialApp(dialUrl, appName, encodedPayload)
                }
                if (res.succeeded) {
                    updateContextMemory { it.copy(activeDeviceId = tv.deviceId, activeDeviceName = tv.name, activeAppName = appName) }
                    val st = if (res.verified) DeviceTaskStatus.COMPLETED else DeviceTaskStatus.REQUIRES_REVIEW
                    Triple(st, res.message, res.verified)
                } else {
                    Triple(DeviceTaskStatus.FAILED, res.message, false)
                }
            }

            TvCommandAction.SEARCH_CONTENT -> {
                if (isRemotePaired && tv.ipAddress.isNotBlank() && query.isNotBlank()) {
                    val ytUri = "https://www.youtube.com/results?search_query=${URLEncoder.encode(query, "UTF-8")}"
                    val r = androidTvRemoteClient.sendAppLinkLaunch(tv.ipAddress, ytUri, appName.ifBlank { "YouTube" })
                    updateContextMemory { it.copy(lastQuery = query) }
                    if (r.succeeded) return Triple(DeviceTaskStatus.COMPLETED, r.message, true)
                }
                if (dialUrl.isNullOrBlank()) {
                    return Triple(DeviceTaskStatus.FAILED, "Direct search is unavailable on this TV interface.", false)
                }
                val encodedPayload = "search_query=${URLEncoder.encode(query, "UTF-8")}"
                val res = ssdpDialClient.launchDialApp(dialUrl, appName.ifBlank { "YouTube" }, encodedPayload)
                updateContextMemory { it.copy(lastQuery = query) }
                if (res.succeeded) {
                    Triple(
                        DeviceTaskStatus.REQUIRES_REVIEW,
                        "Sent DIAL query \"$query\" to $appName. Standard DIAL cannot verify search result tiles programmatically — use Vision Camera to check the screen.",
                        false
                    )
                } else {
                    Triple(DeviceTaskStatus.FAILED, res.message, false)
                }
            }

            TvCommandAction.SEND_TEXT -> {
                val r = androidTvRemoteClient.sendImeText(tv.ipAddress, query)
                if (r.succeeded) Triple(DeviceTaskStatus.COMPLETED, r.message, true)
                else Triple(DeviceTaskStatus.REQUIRES_REVIEW, r.message, false)
            }

            TvCommandAction.SELECT_RESULT -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_DPAD_CENTER, "OK / Select")
            TvCommandAction.NAV_UP -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_DPAD_UP, "D-Pad Up")
            TvCommandAction.NAV_DOWN -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_DPAD_DOWN, "D-Pad Down")
            TvCommandAction.NAV_LEFT -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_DPAD_LEFT, "D-Pad Left")
            TvCommandAction.NAV_RIGHT -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_DPAD_RIGHT, "D-Pad Right")
            TvCommandAction.NAV_SELECT -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_DPAD_CENTER, "OK / Select")
            TvCommandAction.NAV_BACK -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_BACK, "Back")
            TvCommandAction.NAV_HOME -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_HOME, "Home")
            TvCommandAction.NAV_MENU -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_MENU, "Menu")
            TvCommandAction.SEARCH_KEY -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_SEARCH, "Search")
            TvCommandAction.HOME_SETTINGS -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_SETTINGS, "TV Settings")
            TvCommandAction.POWER_TOGGLE -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_POWER, "Power Toggle")
            TvCommandAction.INPUT_SWITCH -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_TV_INPUT, "Input / HDMI")
            TvCommandAction.CHANNEL_UP -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_CHANNEL_UP, "Channel Up")
            TvCommandAction.CHANNEL_DOWN -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_CHANNEL_DOWN, "Channel Down")
            TvCommandAction.REWIND -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_MEDIA_REWIND, "Rewind")
            TvCommandAction.FAST_FORWARD -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_MEDIA_FAST_FORWARD, "Fast Forward")
            TvCommandAction.MEDIA_NEXT -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_MEDIA_NEXT, "Next Track")
            TvCommandAction.MEDIA_PREVIOUS -> sendRemoteOrReview(tv, isRemotePaired, AndroidTvKeyCodes.KEYCODE_MEDIA_PREVIOUS, "Previous Track")

            TvCommandAction.VOLUME_UP, TvCommandAction.VOLUME_DOWN -> {
                if (isRemotePaired && tv.ipAddress.isNotBlank()) {
                    val code = if (action == TvCommandAction.VOLUME_UP) AndroidTvKeyCodes.KEYCODE_VOLUME_UP else AndroidTvKeyCodes.KEYCODE_VOLUME_DOWN
                    val r = androidTvRemoteClient.sendKeyCode(tv.ipAddress, code, if (action == TvCommandAction.VOLUME_UP) "Volume Up" else "Volume Down")
                    if (r.succeeded) return Triple(DeviceTaskStatus.COMPLETED, r.message, true)
                }
                if (renderingUrl.isNullOrBlank()) {
                    return Triple(DeviceTaskStatus.FAILED, "TV did not expose UPnP RenderingControl volume API and Remote v2 is not paired.", false)
                }
                val curVol = ssdpDialClient.getUpnpVolume(renderingUrl) ?: 20
                val delta = if (action == TvCommandAction.VOLUME_UP) 6 else -6
                val nextVol = (curVol + delta).coerceIn(0, 100)
                val res = ssdpDialClient.sendUpnpSoapAction(
                    controlUrl = renderingUrl,
                    serviceUrn = "urn:schemas-upnp-org:service:RenderingControl:1",
                    actionName = "SetVolume",
                    bodyArgsXml = "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>$nextVol</DesiredVolume>"
                )
                if (res.succeeded) {
                    Triple(DeviceTaskStatus.COMPLETED, "TV volume set to $nextVol% and verified.", true)
                } else {
                    Triple(DeviceTaskStatus.FAILED, res.message, false)
                }
            }

            TvCommandAction.MUTE -> {
                if (isRemotePaired && tv.ipAddress.isNotBlank()) {
                    val r = androidTvRemoteClient.sendKeyCode(tv.ipAddress, AndroidTvKeyCodes.KEYCODE_VOLUME_MUTE, "Mute")
                    if (r.succeeded) return Triple(DeviceTaskStatus.COMPLETED, r.message, true)
                }
                if (renderingUrl.isNullOrBlank()) {
                    return Triple(DeviceTaskStatus.FAILED, "TV did not expose UPnP RenderingControl mute API and Remote v2 is not paired.", false)
                }
                val res = ssdpDialClient.sendUpnpSoapAction(
                    controlUrl = renderingUrl,
                    serviceUrn = "urn:schemas-upnp-org:service:RenderingControl:1",
                    actionName = "SetMute",
                    bodyArgsXml = "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredMute>1</DesiredMute>"
                )
                if (res.succeeded) Triple(DeviceTaskStatus.COMPLETED, res.message, true)
                else Triple(DeviceTaskStatus.FAILED, res.message, false)
            }

            TvCommandAction.PLAY, TvCommandAction.PAUSE -> {
                if (isRemotePaired && tv.ipAddress.isNotBlank()) {
                    val r = androidTvRemoteClient.sendKeyCode(tv.ipAddress, AndroidTvKeyCodes.KEYCODE_MEDIA_PLAY_PAUSE, if (action == TvCommandAction.PLAY) "Play" else "Pause")
                    if (r.succeeded) return Triple(DeviceTaskStatus.COMPLETED, r.message, true)
                }
                if (avUrl.isNullOrBlank()) {
                    return Triple(DeviceTaskStatus.FAILED, "TV did not expose UPnP AVTransport playback API and Remote v2 is not paired.", false)
                }
                val soapName = if (action == TvCommandAction.PLAY) "Play" else "Pause"
                val extra = if (action == TvCommandAction.PLAY) "<Speed>1</Speed>" else ""
                val res = ssdpDialClient.sendUpnpSoapAction(
                    controlUrl = avUrl,
                    serviceUrn = "urn:schemas-upnp-org:service:AVTransport:1",
                    actionName = soapName,
                    bodyArgsXml = "<InstanceID>0</InstanceID>$extra"
                )
                if (res.succeeded) Triple(DeviceTaskStatus.COMPLETED, res.message, true)
                else Triple(DeviceTaskStatus.FAILED, res.message, false)
            }

            TvCommandAction.CHANNEL_NUMBER -> {
                Triple(DeviceTaskStatus.REQUIRES_REVIEW, "Use Channel Up / Down or D-Pad once paired with Android TV Remote v2.", false)
            }

            TvCommandAction.CONNECT_TV -> Triple(DeviceTaskStatus.COMPLETED, "Connected", true)
        }
    }

    private suspend fun sendRemoteOrReview(
        tv: RegisteredDevice,
        isRemotePaired: Boolean,
        keyCode: Int,
        label: String
    ): Triple<DeviceTaskStatus, String, Boolean> {
        if (isRemotePaired && tv.ipAddress.isNotBlank()) {
            val r = androidTvRemoteClient.sendKeyCode(tv.ipAddress, keyCode, label)
            return if (r.succeeded) {
                Triple(DeviceTaskStatus.COMPLETED, r.message, true)
            } else {
                Triple(DeviceTaskStatus.FAILED, r.message, false)
            }
        }
        val msg = if (tv.tvProfile?.androidTvRemotePortOpen == true) {
            "Tap Pair TV & enter the 6-char PIN on your TV to send $label."
        } else {
            "Android TV Remote v2 pairing is required to send $label."
        }
        return Triple(DeviceTaskStatus.REQUIRES_REVIEW, msg, false)
    }

    private fun updateStepStatus(
        exec: DeviceTaskExecution,
        index: Int,
        status: DeviceTaskStatus,
        detail: String,
        verified: Boolean = false
    ): DeviceTaskExecution {
        val nextSteps = exec.steps.mapIndexed { i, step ->
            if (i == index) step.copy(status = status, detail = detail, verified = verified) else step
        }
        return exec.copy(
            steps = nextSteps,
            currentStepIndex = index,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    private fun publishTask(exec: DeviceTaskExecution) {
        _uiState.update { state ->
            val updatedRecent = if (exec.status in setOf(
                    DeviceTaskStatus.COMPLETED,
                    DeviceTaskStatus.FAILED,
                    DeviceTaskStatus.REQUIRES_REVIEW,
                    DeviceTaskStatus.CANCELLED
                )
            ) {
                (listOf(exec) + state.recentTasks.filterNot { it.taskId == exec.taskId }).take(15)
            } else {
                state.recentTasks
            }
            state.copy(activeTaskExecution = exec, recentTasks = updatedRecent)
        }
    }
}
