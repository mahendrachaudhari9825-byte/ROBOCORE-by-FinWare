package com.example

import com.example.commands.IntentRouter
import com.example.display.DisplayControlManager
import com.example.hardware.HardwareManager
import com.example.hardware.SafetySupervisor
import com.example.model.CommandClassification
import com.example.model.HardwareCommandType
import com.example.model.HardwareConnectionState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RobocoreCoreTest {

    private val router = IntentRouter()

    @Test
    fun `routes brightness percentage and aliases deterministically`() {
        val r1 = router.route("Set display brightness to eighty", emptyList(), null)
        assertEquals("display_brightness_percent", r1.command?.id)
        assertEquals(80, r1.extractedPercent)
        assertEquals(CommandClassification.DISPLAY_COMMAND, r1.classification)

        val r2 = router.route("Make it brighter please", emptyList(), null)
        assertEquals("display_brightness_up", r2.command?.id)
    }

    @Test
    fun `handles ambiguous make it dark command with clarification`() {
        val ambiguous = router.route("Make it dark", emptyList(), null)
        assertEquals(CommandClassification.AMBIGUOUS_COMMAND, ambiguous.classification)
        assertNotNull(ambiguous.clarificationQuestion)

        val clarifiedTheme = router.route("dark theme", emptyList(), "make_it_dark")
        assertEquals("theme_dark", clarifiedTheme.command?.id)

        val clarifiedDim = router.route("dimmer display", emptyList(), "make_it_dark")
        assertEquals("display_brightness_down", clarifiedDim.command?.id)
    }

    @Test
    fun `safety supervisor blocks physical motor commands when hardware not connected`() = runTest {
        val safety = SafetySupervisor()
        val disconnectedState = HardwareConnectionState(
            isPhysicalHardwareConnected = false,
            simulationEnabled = false
        )
        val result = safety.validateHardwareCommand(
            commandType = HardwareCommandType.MOVE_FORWARD,
            connectionState = disconnectedState,
            requiresPhysicalController = true
        )
        assertFalse(result.approved)

        // Emergency stop is always permitted
        val estop = safety.validateHardwareCommand(
            commandType = HardwareCommandType.EMERGENCY_STOP,
            connectionState = disconnectedState,
            requiresPhysicalController = true
        )
        assertTrue(estop.approved)
    }

    @Test
    fun `safety supervisor blocks unrestricted AI action categories`() {
        val safety = SafetySupervisor()
        val bad = safety.validateAiActionProposal("RAW_MOTOR_PWM")
        assertFalse(bad.approved)

        val good = safety.validateAiActionProposal("PERCEIVE")
        assertTrue(good.approved)
    }

    @Test
    fun `hardware manager updates virtual pose only in simulation and honors emergency stop`() = runTest {
        val safety = SafetySupervisor()
        val hw = HardwareManager(safety)

        hw.sendSimulatedDriveCommand(HardwareCommandType.MOVE_FORWARD)
        assertTrue(hw.state.value.telemetry.virtualPoseX > 0f)
        assertFalse(hw.state.value.isPhysicalHardwareConnected)

        hw.triggerEmergencyStop()
        assertTrue(hw.state.value.telemetry.emergencyStopActive)

        val blockedAfterEstop = hw.sendSimulatedDriveCommand(HardwareCommandType.MOVE_FORWARD)
        assertFalse(blockedAfterEstop.approved)
    }

    @Test
    fun `display control manager clamps brightness into valid window range`() {
        val dcm = DisplayControlManager()
        assertEquals(1.0f, dcm.setAppBrightness(2.5f, null), 0.001f)
        assertEquals(0.05f, dcm.setAppBrightness(-0.5f, null), 0.001f)
    }

    @Test
    fun `local command registry contains at least 150 deterministic tasks`() {
        assertTrue(
            "Expected >= 150 commands, got ${com.example.commands.LocalCommandRegistry.commands.size}",
            com.example.commands.LocalCommandRegistry.commands.size >= 150
        )
    }

    @Test
    fun `privacy guard hides password screens from AI and confirms send delete pay`() {
        val sensitiveSnap = com.example.handsfree.ScreenSnapshot(
            packageName = "com.bank.app",
            appLabel = "Bank App",
            elements = listOf(
                com.example.handsfree.ScreenElementNode(1, "Protected field", "otp_box", "EditText", 0, 0, 100, 50, true, true, isSensitive = true)
            ),
            hasSensitiveFields = true
        )
        val sanitized = com.example.handsfree.ScreenPrivacyGuard.sanitizeScreenForAi(sensitiveSnap)
        assertTrue(sanitized.contains("SENSITIVE"))
        assertFalse(sanitized.contains("otp_box"))

        val sendPrompt = com.example.handsfree.ScreenPrivacyGuard.isActionDestructiveOrFinancial(
            com.example.handsfree.PlannedDeviceAction(com.example.handsfree.HandsFreeActionType.TAP_BY_NAME, target = "Send"),
            null
        )
        assertNotNull(sendPrompt)

        val payPrompt = com.example.handsfree.ScreenPrivacyGuard.isActionDestructiveOrFinancial(
            com.example.handsfree.PlannedDeviceAction(com.example.handsfree.HandsFreeActionType.TAP_BY_NAME, target = "Pay ₹500"),
            null
        )
        assertNotNull(payPrompt)
    }

    @Test
    fun `hands-free planner maps Phase 1, 2, multi-step, multilingual stop, and memory`() = runTest {
        val planner = com.example.handsfree.GeminiHandsFreePlanner()
        val mem = com.example.handsfree.HandsFreeConversationMemory(
            currentAppName = "YouTube",
            lastRobotQuestion = "Want to open Shorts?",
            lastTarget = "Shorts",
            lastActionType = com.example.handsfree.HandsFreeActionType.MEDIA_NEXT
        )

        val multi = planner.plan("open YouTube and search cricket highlights", null, mem, null, allowOnlineAi = false)
        assertEquals(2, multi.actions.size)
        assertEquals(com.example.handsfree.HandsFreeActionType.OPEN_APP, multi.actions[0].type)
        assertEquals("YouTube", multi.actions[0].target)
        assertEquals(com.example.handsfree.HandsFreeActionType.SEARCH_TEXT, multi.actions[1].type)
        assertEquals("cricket highlights", multi.actions[1].text)

        val slowScroll = planner.plan("slowly scroll down", null, mem, null, allowOnlineAi = false)
        assertEquals(com.example.handsfree.HandsFreeActionType.SCROLL_SLOW_DOWN, slowScroll.actions.first().type)

        val tapNum = planner.plan("tap 4", null, mem, null, allowOnlineAi = false)
        assertEquals(com.example.handsfree.HandsFreeActionType.TAP_BY_NUMBER, tapNum.actions.first().type)
        assertEquals(4, tapNum.actions.first().numberIndex)

        val hindiStop = planner.plan("ruko", null, mem, null, allowOnlineAi = false)
        assertEquals(com.example.handsfree.HandsFreeActionType.STOP_ALL, hindiStop.actions.first().type)

        val followYes = planner.plan("yes", null, mem, null, allowOnlineAi = false)
        assertEquals(com.example.handsfree.HandsFreeActionType.TAP_BY_NAME, followYes.actions.first().type)
        assertEquals("Shorts", followYes.actions.first().target)
    }

    @Test
    fun `intent router handles universal TV commands and search disambiguation`() {
        val connectRoute = router.route("Connect to my television", emptyList(), null)
        assertEquals(
            com.example.commands.UniversalDeviceCommandType.DISCOVER_DEVICES,
            connectRoute.deviceCommand?.type
        )

        val statusRoute = router.route("What devices are connected?", emptyList(), null)
        assertEquals(
            com.example.commands.UniversalDeviceCommandType.LIST_CONNECTED_DEVICES,
            statusRoute.deviceCommand?.type
        )

        val launchYt = router.route("Open YouTube on my TV", emptyList(), null)
        assertEquals(
            com.example.commands.UniversalDeviceCommandType.TV_LAUNCH_APP,
            launchYt.deviceCommand?.type
        )
        assertEquals("YouTube", launchYt.deviceCommand?.appName)

        val multiStep = router.route(
            "Open YouTube on my TV, search for cricket highlights and play the first result",
            emptyList(),
            null
        )
        assertEquals(
            com.example.commands.UniversalDeviceCommandType.TV_MULTI_STEP,
            multiStep.deviceCommand?.type
        )
        assertEquals("cricket highlights", multiStep.deviceCommand?.query)
        assertEquals(1, multiStep.deviceCommand?.resultIndex)

        val volUp = router.route("TV volume up", emptyList(), null)
        assertEquals(com.example.devices.TvCommandAction.VOLUME_UP, volUp.deviceCommand?.tvAction)

        val ambiguousSearch = router.route(
            "Search for cricket highlights",
            emptyList(),
            null,
            hasConnectedTv = true
        )
        assertEquals(CommandClassification.AMBIGUOUS_COMMAND, ambiguousSearch.classification)
        assertNotNull(ambiguousSearch.clarificationToken)

        val clarifiedTv = router.route(
            "on my TV",
            emptyList(),
            ambiguousSearch.clarificationToken,
            hasConnectedTv = true
        )
        assertEquals(
            com.example.commands.UniversalDeviceCommandType.TV_SEARCH,
            clarifiedTv.deviceCommand?.type
        )
        assertEquals("cricket highlights", clarifiedTv.deviceCommand?.query)
    }

    @Test
    fun `device capability manager reports honest disconnected and protocol-gated states`() {
        val mgr = com.example.devices.DeviceCapabilityManager()

        val disconnected = mgr.buildTvCapabilities(
            isConnected = false,
            dialUrl = null,
            avTransportUrl = null,
            renderingControlUrl = null,
            androidTvRemoteOpen = false,
            adbPortOpen = false,
            hasCameraPermission = false
        )
        assertEquals(
            com.example.model.CapabilityState.DISCONNECTED,
            disconnected[com.example.model.DeviceCapabilityKey.YOUTUBE_LAUNCH]?.state
        )
        assertEquals(
            com.example.model.CapabilityState.PERMISSION_REQUIRED,
            disconnected[com.example.model.DeviceCapabilityKey.VISUAL_VERIFICATION]?.state
        )

        val dialOnly = mgr.buildTvCapabilities(
            isConnected = true,
            dialUrl = "http://192.168.1.40:8008/apps",
            avTransportUrl = null,
            renderingControlUrl = null,
            androidTvRemoteOpen = false,
            adbPortOpen = false,
            hasCameraPermission = true
        )
        assertEquals(
            com.example.model.CapabilityState.SUPPORTED,
            dialOnly[com.example.model.DeviceCapabilityKey.YOUTUBE_LAUNCH]?.state
        )
        assertEquals(
            com.example.model.CapabilityState.UNSUPPORTED,
            dialOnly[com.example.model.DeviceCapabilityKey.VOLUME_CONTROL]?.state
        )
        assertEquals(
            com.example.model.CapabilityState.UNSUPPORTED,
            dialOnly[com.example.model.DeviceCapabilityKey.CHANNEL_CONTROL]?.state
        )
        assertEquals(
            com.example.model.CapabilityState.SUPPORTED,
            dialOnly[com.example.model.DeviceCapabilityKey.VISUAL_VERIFICATION]?.state
        )
    }

    @Test
    fun `ssdp client parses valid SSDP discovery packet`() {
        val client = com.example.devices.SsdpDialClient()
        val raw = "HTTP/1.1 200 OK\r\n" +
            "LOCATION: http://192.168.1.40:49152/description.xml\r\n" +
            "SERVER: Linux/4.9 Android/9 UPnP/1.0\r\n" +
            "ST: urn:dial-multiscreen-org:service:dial:1\r\n" +
            "USN: uuid:tv-1234::urn:dial-multiscreen-org:service:dial:1\r\n\r\n"
        val parsed = client.parseSsdpPacket("192.168.1.40", raw)
        assertNotNull(parsed)
        assertEquals("192.168.1.40", parsed?.hostIp)
        assertEquals("http://192.168.1.40:49152/description.xml", parsed?.locationUrl)
        assertTrue(parsed?.serverHeader?.contains("Android/9") == true)
    }

    @Test
    fun `android tv remote v2 protobuf framing round-trips varint and builds valid packets`() {
        val encoded = com.example.devices.AndroidTvRemoteClient.encodeVarint(300)
        val (decoded, endIdx) = com.example.devices.AndroidTvRemoteClient.decodeVarint(encoded)
        assertEquals(300, decoded)
        assertEquals(encoded.size, endIdx)

        val pairFrame = com.example.devices.AndroidTvRemoteClient.frameLengthPrefixed(
            com.example.devices.AndroidTvRemoteClient.encodePairingRequest("ROBOCORE", "ROBOCORE")
        )
        assertTrue(pairFrame.isNotEmpty())
        val (payloadLen, offset) = com.example.devices.AndroidTvRemoteClient.decodeVarint(pairFrame)
        assertEquals(pairFrame.size - offset, payloadLen)

        val keyFrame = com.example.devices.AndroidTvRemoteClient.encodeRemoteKeyInject(
            com.example.devices.AndroidTvKeyCodes.KEYCODE_DPAD_CENTER
        )
        assertTrue(keyFrame.isNotEmpty())
        assertEquals(0x52.toByte(), keyFrame[0]) // field 10, wire type 2 => (10 << 3) | 2 = 82 = 0x52

        val secretBytes = com.example.devices.AndroidTvRemoteClient.hexStringToBytes("A1B2C3")
        assertEquals(3, secretBytes.size)
        assertEquals(0xA1.toByte(), secretBytes[0])
    }

    @Test
    fun `device capability manager promotes full controls when android tv remote v2 is paired`() {
        val mgr = com.example.devices.DeviceCapabilityManager()
        val paired = mgr.buildTvCapabilities(
            isConnected = true,
            dialUrl = "http://192.168.1.40:8008/apps",
            avTransportUrl = null,
            renderingControlUrl = null,
            androidTvRemoteOpen = true,
            adbPortOpen = false,
            hasCameraPermission = true,
            androidTvPaired = true
        )
        assertEquals(
            com.example.model.CapabilityState.SUPPORTED,
            paired[com.example.model.DeviceCapabilityKey.NAV_DPAD]?.state
        )
        assertEquals(
            com.example.model.CapabilityState.SUPPORTED,
            paired[com.example.model.DeviceCapabilityKey.VOLUME_CONTROL]?.state
        )
        assertEquals(
            com.example.model.CapabilityState.SUPPORTED,
            paired[com.example.model.DeviceCapabilityKey.CHANNEL_CONTROL]?.state
        )
        assertEquals(
            com.example.model.CapabilityState.SUPPORTED,
            paired[com.example.model.DeviceCapabilityKey.LIVE_TV_INPUT]?.state
        )
        assertEquals(
            com.example.model.CapabilityState.SUPPORTED,
            paired[com.example.model.DeviceCapabilityKey.POWER_STATE]?.state
        )
    }

    @Test
    fun `unified context bridge formats TV, phone, and cross-channel history cleanly`() {
        val ctx = com.example.core.UnifiedRobotContext(
            connectedTvName = "HiSilicon Living Room TV",
            connectedTvIp = "192.168.1.40",
            connectedTvStatus = "Connected",
            isTvRemotePaired = true,
            activeTvApp = "YouTube",
            lastTvQuery = "cricket highlights",
            phoneBatteryPercent = 82,
            networkLabel = "Wi-Fi",
            currentPhoneAppLabel = "YouTube",
            backgroundVoiceRunning = true,
            recentTurns = listOf("[BG Voice] User: \"next\" -> Robot: \"Next video\"")
        )
        val block = ctx.toSystemContextBlock()
        assertTrue(block.contains("HiSilicon Living Room TV"))
        assertTrue(block.contains("Remote v2 Paired: Yes"))
        assertTrue(block.contains("82%"))
        assertTrue(block.contains("cricket highlights"))
        assertTrue(block.contains("Next video"))
    }
}
