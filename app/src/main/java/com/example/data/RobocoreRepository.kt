package com.example.data

import com.example.model.CapabilityState
import com.example.model.CommandHistoryItem
import com.example.model.ConversationMessage
import com.example.model.DeviceCapabilityKey
import com.example.model.DeviceCapabilityStatus
import com.example.model.DeviceCategory
import com.example.model.DeviceConnectionMethod
import com.example.model.DeviceConnectionStatus
import com.example.model.DiagnosticEntry
import com.example.model.RegisteredDevice
import com.example.model.RobocoreError
import com.example.model.Routine
import com.example.model.RoutineAction
import com.example.model.RoutineActionType
import com.example.model.TvHardwareProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

class RobocoreRepository(private val db: RobocoreDatabase) {

    val conversationFlow: Flow<List<ConversationMessage>> =
        db.conversationDao().observeAll().map { list ->
            list.map {
                ConversationMessage(
                    id = it.id,
                    isUser = it.isUser,
                    text = it.text,
                    sourceLabel = it.sourceLabel,
                    timestampMs = it.timestampMs
                )
            }
        }

    val commandHistoryFlow: Flow<List<CommandHistoryItem>> =
        db.commandHistoryDao().observeRecent().map { list ->
            list.map {
                CommandHistoryItem(
                    id = it.id,
                    commandReceived = it.commandReceived,
                    classification = it.classification,
                    executionDetail = it.executionDetail,
                    status = it.status,
                    timestampMs = it.timestampMs
                )
            }
        }

    val routinesFlow: Flow<List<Routine>> =
        db.routineDao().observeAll().map { list ->
            list.map { entity ->
                Routine(
                    id = entity.id,
                    name = entity.name,
                    triggerPhrase = entity.triggerPhrase,
                    enabled = entity.enabled,
                    isPreset = entity.isPreset,
                    actions = deserializeActions(entity.actionsSerialized),
                    scheduleLabel = entity.scheduleLabel,
                    targetDeviceId = entity.targetDeviceId
                )
            }
        }

    val diagnosticsFlow: Flow<List<DiagnosticEntry>> =
        db.diagnosticDao().observeRecent().map { list ->
            list.map {
                DiagnosticEntry(
                    id = it.id,
                    category = it.category,
                    severity = it.severity,
                    code = it.code,
                    message = it.message,
                    recoveryHint = it.recoveryHint,
                    timestampMs = it.timestampMs
                )
            }
        }

    val devicesFlow: Flow<List<RegisteredDevice>> =
        db.deviceDao().observeAll().map { list ->
            list.mapNotNull { deserializeDevice(it.payloadJson) }
        }

    suspend fun ensureDefaultRoutines() {
        val existingIds = db.routineDao().observeAll().first().map { it.id }.toSet()
        val defaults = listOf(
            Routine(
                id = "preset_good_morning",
                name = "Good morning",
                triggerPhrase = "good morning",
                enabled = true,
                isPreset = true,
                actions = listOf(
                    RoutineAction(RoutineActionType.SET_EXPRESSION, "HAPPY"),
                    RoutineAction(RoutineActionType.SET_BRIGHTNESS, "0.80"),
                    RoutineAction(RoutineActionType.REPORT_TIME_BATTERY, ""),
                    RoutineAction(RoutineActionType.SPEAK_TEXT, "Good morning! ROBOCORE systems are ready.")
                )
            ),
            Routine(
                id = "preset_night_mode",
                name = "Night mode",
                triggerPhrase = "night mode",
                enabled = true,
                isPreset = true,
                actions = listOf(
                    RoutineAction(RoutineActionType.SET_THEME_POLARITY, "DARK"),
                    RoutineAction(RoutineActionType.SET_BRIGHTNESS, "0.20"),
                    RoutineAction(RoutineActionType.SET_ANIMATION_SPEED, "0.60"),
                    RoutineAction(RoutineActionType.SET_DISPLAY_PROFILE, "NIGHT"),
                    RoutineAction(RoutineActionType.SET_EXPRESSION, "SLEEPY")
                )
            ),
            Routine(
                id = "preset_presentation",
                name = "Presentation mode",
                triggerPhrase = "presentation mode",
                enabled = true,
                isPreset = true,
                actions = listOf(
                    RoutineAction(RoutineActionType.SET_ORIENTATION, "LANDSCAPE"),
                    RoutineAction(RoutineActionType.SET_FULLSCREEN, "true"),
                    RoutineAction(RoutineActionType.SET_KEEP_AWAKE, "true"),
                    RoutineAction(RoutineActionType.SET_DISPLAY_PROFILE, "PRESENTATION"),
                    RoutineAction(RoutineActionType.SET_EXPRESSION, "HAPPY")
                )
            ),
            Routine(
                id = "scene_movie_time",
                name = "MOVIE TIME",
                triggerPhrase = "movie time",
                enabled = true,
                isPreset = true,
                actions = listOf(
                    RoutineAction(RoutineActionType.DEVICE_LAUNCH_APP, "YouTube"),
                    RoutineAction(RoutineActionType.SET_THEME_POLARITY, "DARK"),
                    RoutineAction(RoutineActionType.SET_BRIGHTNESS, "0.25"),
                    RoutineAction(RoutineActionType.SET_EXPRESSION, "HAPPY"),
                    RoutineAction(RoutineActionType.SPEAK_TEXT, "Movie Time scene active.")
                )
            ),
            Routine(
                id = "scene_cricket_time",
                name = "CRICKET TIME",
                triggerPhrase = "cricket time",
                enabled = true,
                isPreset = true,
                actions = listOf(
                    RoutineAction(RoutineActionType.DEVICE_LAUNCH_APP, "YouTube"),
                    RoutineAction(RoutineActionType.DEVICE_SEARCH, "live cricket highlights"),
                    RoutineAction(RoutineActionType.SET_BRIGHTNESS, "0.80"),
                    RoutineAction(RoutineActionType.SET_EXPRESSION, "ALERT")
                )
            ),
            Routine(
                id = "scene_good_night",
                name = "GOOD NIGHT",
                triggerPhrase = "good night",
                enabled = true,
                isPreset = true,
                actions = listOf(
                    RoutineAction(RoutineActionType.DEVICE_SET_VOLUME, "MUTE"),
                    RoutineAction(RoutineActionType.SET_DISPLAY_PROFILE, "NIGHT"),
                    RoutineAction(RoutineActionType.SET_BRIGHTNESS, "0.15"),
                    RoutineAction(RoutineActionType.SET_EXPRESSION, "SLEEPY"),
                    RoutineAction(RoutineActionType.SPEAK_TEXT, "Good night. Dimming ROBOCORE display.")
                )
            ),
            Routine(
                id = "scene_study_time",
                name = "STUDY TIME",
                triggerPhrase = "study time",
                enabled = true,
                isPreset = true,
                actions = listOf(
                    RoutineAction(RoutineActionType.SET_BRIGHTNESS, "0.70"),
                    RoutineAction(RoutineActionType.SET_EXPRESSION, "CURIOUS"),
                    RoutineAction(RoutineActionType.DEVICE_SET_VOLUME, "MUTE"),
                    RoutineAction(RoutineActionType.SPEAK_TEXT, "Study Time ready. Quiet mode enabled.")
                )
            )
        )
        val missing = defaults.filter { it.id !in existingIds }
        if (missing.isNotEmpty()) {
            db.routineDao().upsertAll(missing.map { it.toEntity() })
        }
    }

    suspend fun upsertDevice(device: RegisteredDevice) {
        db.deviceDao().upsert(
            RegisteredDeviceEntity(
                deviceId = device.deviceId,
                payloadJson = serializeDevice(device),
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteDevice(deviceId: String) {
        db.deviceDao().deleteById(deviceId)
    }

    suspend fun addConversationMessage(isUser: Boolean, text: String, sourceLabel: String) {
        db.conversationDao().insert(
            ConversationEntity(
                isUser = isUser,
                text = text,
                sourceLabel = sourceLabel
            )
        )
    }

    suspend fun clearConversationHistory() {
        db.conversationDao().clearAll()
    }

    suspend fun addCommandHistory(
        commandReceived: String,
        classification: String,
        executionDetail: String,
        status: String
    ) {
        db.commandHistoryDao().insert(
            CommandHistoryEntity(
                commandReceived = commandReceived,
                classification = classification,
                executionDetail = executionDetail,
                status = status
            )
        )
    }

    suspend fun clearCommandHistory() {
        db.commandHistoryDao().clearAll()
    }

    suspend fun saveRoutine(routine: Routine) {
        db.routineDao().upsert(routine.toEntity())
    }

    suspend fun deleteRoutine(id: String) {
        db.routineDao().deleteById(id)
    }

    suspend fun logError(error: RobocoreError) {
        db.diagnosticDao().insert(
            DiagnosticEntity(
                category = error.category,
                severity = "ERROR",
                code = error.code,
                message = error.userMessage,
                recoveryHint = error.recoveryHint
            )
        )
    }

    suspend fun logInfo(category: String, code: String, message: String) {
        db.diagnosticDao().insert(
            DiagnosticEntity(
                category = category,
                severity = "INFO",
                code = code,
                message = message,
                recoveryHint = "No action required"
            )
        )
    }

    suspend fun clearDiagnostics() {
        db.diagnosticDao().clearAll()
    }

    private fun Routine.toEntity() = RoutineEntity(
        id = id,
        name = name,
        triggerPhrase = triggerPhrase,
        enabled = enabled,
        isPreset = isPreset,
        actionsSerialized = serializeActions(actions),
        scheduleLabel = scheduleLabel,
        targetDeviceId = targetDeviceId
    )

    private fun serializeActions(actions: List<RoutineAction>): String =
        actions.joinToString("\n") { "${it.type.name}|${it.parameter.replace("\n", " ")}" }

    private fun deserializeActions(raw: String): List<RoutineAction> =
        raw.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val idx = line.indexOf('|')
                if (idx <= 0) null
                else {
                    val typeName = line.substring(0, idx)
                    val param = line.substring(idx + 1)
                    val type = RoutineActionType.entries.find { it.name == typeName }
                    type?.let { RoutineAction(it, param) }
                }
            }
            .toList()

    private fun serializeDevice(device: RegisteredDevice): String {
        val obj = JSONObject().apply {
            put("deviceId", device.deviceId)
            put("name", device.name)
            put("category", device.category.name)
            put("manufacturer", device.manufacturer)
            put("model", device.model)
            put("connectionType", device.connectionType.name)
            put("ipAddress", device.ipAddress)
            put("port", device.port)
            put("baseUrl", device.baseUrl)
            put("hardwareAddress", device.hardwareAddress)
            put("connectionStatus", device.connectionStatus.name)
            put("lastSuccessfulConnectionMs", device.lastSuccessfulConnectionMs ?: -1L)
            put("permissionStatus", device.permissionStatus)
            put("currentTaskStatus", device.currentTaskStatus)
            put("isUserAdded", device.isUserAdded)
            put("notes", device.notes)

            val capArray = JSONArray()
            device.capabilities.values.forEach { cap ->
                capArray.put(
                    JSONObject().apply {
                        put("key", cap.key.name)
                        put("state", cap.state.name)
                        put("protocolHint", cap.protocolHint)
                        put("reason", cap.reason)
                    }
                )
            }
            put("capabilities", capArray)

            device.tvProfile?.let { tv ->
                put(
                    "tvProfile",
                    JSONObject().apply {
                        put("chipset", tv.chipset)
                        put("board", tv.board)
                        put("platform", tv.platform)
                        put("abi", tv.abi)
                        put("cpuSummary", tv.cpuSummary)
                        put("reportedOsPie", tv.reportedOsPie)
                        put("reportedOsSettings", tv.reportedOsSettings)
                        put("runtimeOsDetected", tv.runtimeOsDetected)
                        put("buildFingerprint", tv.buildFingerprint)
                        put("incrementalBuild", tv.incrementalBuild)
                        put("rooted", tv.rooted)
                        put("hdcpLevel", tv.hdcpLevel)
                        put("dialApplicationUrl", tv.dialApplicationUrl ?: "")
                        put("upnpAvTransportUrl", tv.upnpAvTransportUrl ?: "")
                        put("upnpRenderingControlUrl", tv.upnpRenderingControlUrl ?: "")
                        put("androidTvRemotePortOpen", tv.androidTvRemotePortOpen)
                        put("isAndroidTvPaired", tv.isAndroidTvPaired)
                        put("adbPortOpen", tv.adbPortOpen)
                        put("probedProtocolsSummary", tv.probedProtocolsSummary)
                    }
                )
            }
        }
        return obj.toString()
    }

    private fun deserializeDevice(jsonStr: String): RegisteredDevice? = try {
        val obj = JSONObject(jsonStr)
        val caps = mutableMapOf<DeviceCapabilityKey, DeviceCapabilityStatus>()
        val capArray = obj.optJSONArray("capabilities")
        if (capArray != null) {
            for (i in 0 until capArray.length()) {
                val c = capArray.getJSONObject(i)
                val key = DeviceCapabilityKey.entries.find { it.name == c.optString("key") } ?: continue
                val state = CapabilityState.entries.find { it.name == c.optString("state") } ?: CapabilityState.UNKNOWN
                caps[key] = DeviceCapabilityStatus(
                    key = key,
                    state = state,
                    protocolHint = c.optString("protocolHint", ""),
                    reason = c.optString("reason", "")
                )
            }
        }
        val tvJson = obj.optJSONObject("tvProfile")
        val tvProfile = tvJson?.let { t ->
            TvHardwareProfile(
                chipset = t.optString("chipset", "HiSilicon Hi3751V350"),
                board = t.optString("board", "bigfish"),
                platform = t.optString("platform", "HiDPT / HiSilicon"),
                abi = t.optString("abi", "ARMv7 / armeabi-v7a (32-bit)"),
                cpuSummary = t.optString("cpuSummary", "4 cores @ ~1000 MHz • 128 MB heap"),
                reportedOsPie = t.optString("reportedOsPie", "Android 9 Pie (API 28)"),
                reportedOsSettings = t.optString("reportedOsSettings", "Android 12 (Reported discrepancy)"),
                runtimeOsDetected = t.optString("runtimeOsDetected", "Unverified until probed"),
                buildFingerprint = t.optString("buildFingerprint", "PPR1.180610.001"),
                incrementalBuild = t.optString("incrementalBuild", "eng.fuyu.20250723.094727"),
                rooted = t.optBoolean("rooted", false),
                hdcpLevel = t.optString("hdcpLevel", "HDCP 2.2"),
                dialApplicationUrl = t.optString("dialApplicationUrl", "").takeIf { it.isNotBlank() },
                upnpAvTransportUrl = t.optString("upnpAvTransportUrl", "").takeIf { it.isNotBlank() },
                upnpRenderingControlUrl = t.optString("upnpRenderingControlUrl", "").takeIf { it.isNotBlank() },
                androidTvRemotePortOpen = t.optBoolean("androidTvRemotePortOpen", false),
                isAndroidTvPaired = t.optBoolean("isAndroidTvPaired", false),
                adbPortOpen = t.optBoolean("adbPortOpen", false),
                probedProtocolsSummary = t.optString("probedProtocolsSummary", "Not yet probed")
            )
        }
        val lastConn = obj.optLong("lastSuccessfulConnectionMs", -1L).takeIf { it > 0L }
        RegisteredDevice(
            deviceId = obj.getString("deviceId"),
            name = obj.optString("name", "Device"),
            category = DeviceCategory.entries.find { it.name == obj.optString("category") } ?: DeviceCategory.TELEVISION,
            manufacturer = obj.optString("manufacturer", "Unknown"),
            model = obj.optString("model", "Smart TV"),
            connectionType = DeviceConnectionMethod.entries.find { it.name == obj.optString("connectionType") }
                ?: DeviceConnectionMethod.LOCAL_WIFI_DIAL,
            ipAddress = obj.optString("ipAddress", ""),
            port = obj.optInt("port", 0),
            baseUrl = obj.optString("baseUrl", ""),
            hardwareAddress = obj.optString("hardwareAddress", ""),
            connectionStatus = DeviceConnectionStatus.entries.find { it.name == obj.optString("connectionStatus") }
                ?: DeviceConnectionStatus.DISCONNECTED,
            capabilities = caps,
            lastSuccessfulConnectionMs = lastConn,
            permissionStatus = obj.optString("permissionStatus", "None required"),
            currentTaskStatus = obj.optString("currentTaskStatus", "Idle"),
            tvProfile = tvProfile,
            isUserAdded = obj.optBoolean("isUserAdded", false),
            notes = obj.optString("notes", "")
        )
    } catch (_: Exception) {
        null
    }
}
