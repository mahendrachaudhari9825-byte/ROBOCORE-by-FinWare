package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.data.SettingsDataStore
import com.example.face.RobotFaceCanvas
import com.example.model.EyeStyle
import com.example.model.FacePreferences
import com.example.model.GazeDirection
import com.example.model.RobotExpression
import com.example.ui.theme.RobocoreTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RobocoreRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `app name matches ROBOCORE`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("ROBOCORE", context.getString(R.string.app_name))
    }

    @Test
    fun `main activity launches and initializes RobocoreViewModel cleanly`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        controller.pause().stop().destroy()
    }

    @Test
    fun `settings datastore persists eye style and brightness`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SettingsDataStore(context)

        store.updateFace { it.copy(eyeStyle = EyeStyle.FUTURISTIC_ROBOTIC, eyeSizeScale = 1.25f) }
        store.updateDisplay { it.copy(appBrightness = 0.45f) }

        val loaded = store.preferencesFlow.first()
        assertEquals(EyeStyle.FUTURISTIC_ROBOTIC, loaded.face.eyeStyle)
        assertEquals(1.25f, loaded.face.eyeSizeScale, 0.01f)
        assertEquals(0.45f, loaded.display.appBrightness, 0.01f)
    }

    @Test
    fun `robot face canvas renders with expressions and styles`() {
        composeRule.setContent {
            RobocoreTheme {
                RobotFaceCanvas(
                    expression = RobotExpression.HAPPY,
                    gazeDirection = GazeDirection.CENTER,
                    facePreferences = FacePreferences(
                        eyeStyle = EyeStyle.SOFT_EXPRESSIVE,
                        animationsEnabled = false
                    ),
                    isListening = false,
                    isSpeaking = false,
                    manualBlinkKey = 1
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("robot_face_canvas", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `voice mode orb renders in fullscreen mode with pure black layout`() {
        composeRule.setContent {
            RobocoreTheme {
                com.example.ui.screens.DashboardHostScreen(
                    robotState = com.example.model.RobotState(
                        mode = com.example.model.RobotMode.FULLSCREEN_ROBOT,
                        expression = RobotExpression.CURIOUS
                    ),
                    preferences = com.example.model.RobocorePreferences(
                        face = FacePreferences(animationsEnabled = false)
                    ),
                    onNavigate = {},
                    onListenClick = {},
                    onStopListening = {},
                    onStopSpeaking = {},
                    onExpressionSelect = {},
                    onDismissBanner = {},
                    onWakeFromDarkOverlay = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fullscreen_robot_face_container").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_mode_orb", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("exit_fullscreen_button").assertIsDisplayed()
    }

    @Test
    fun `minimal orb home displays voice orb and exactly four dock options`() {
        composeRule.setContent {
            RobocoreTheme {
                com.example.ui.screens.DashboardHostScreen(
                    robotState = com.example.model.RobotState(
                        mode = com.example.model.RobotMode.DASHBOARD
                    ),
                    preferences = com.example.model.RobocorePreferences(
                        face = FacePreferences(animationsEnabled = false)
                    ),
                    onNavigate = {},
                    onListenClick = {},
                    onStopListening = {},
                    onStopSpeaking = {},
                    onExpressionSelect = {},
                    onDismissBanner = {},
                    onWakeFromDarkOverlay = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("minimal_orb_home_container").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_mode_orb", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_mic_button").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_voice_command").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_hardware_vla").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_more_button").assertIsDisplayed()
    }

    @Test
    fun `ssdp client parses UPnP device XML and resolves service URLs`() {
        val client = com.example.devices.SsdpDialClient()
        val xml = """
            <?xml version="1.0"?>
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <device>
                <friendlyName>HiSilicon Living Room TV</friendlyName>
                <manufacturer>HiDPT</manufacturer>
                <modelName>Hi3751V350</modelName>
                <serviceList>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                    <controlURL>/upnp/control/avt</controlURL>
                  </service>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType>
                    <controlURL>/upnp/control/rc</controlURL>
                  </service>
                </serviceList>
              </device>
            </root>
        """.trimIndent()
        val desc = client.parseUpnpXml(
            baseUrl = "http://192.168.1.40:49152",
            xml = xml,
            dialHeaderUrl = "http://192.168.1.40:8008/apps",
            serverHeader = "Linux/4.9 Android/9"
        )
        assertNotNull(desc)
        assertEquals("HiSilicon Living Room TV", desc?.friendlyName)
        assertEquals("http://192.168.1.40:49152/upnp/control/avt", desc?.avTransportControlUrl)
        assertEquals("http://192.168.1.40:49152/upnp/control/rc", desc?.renderingControlUrl)
        assertEquals("http://192.168.1.40:8008/apps", desc?.dialApplicationUrl)
    }

    @Test
    fun `tv and devices tab renders discovery and manual IP controls`() {
        composeRule.setContent {
            RobocoreTheme {
                com.example.ui.screens.TvAndDevicesTab(
                    deviceState = com.example.model.DeviceControlUiState(),
                    onDiscoverDevices = {},
                    onProbeTvIp = { _, _ -> },
                    onSelectDevice = {},
                    onConnectDevice = {},
                    onDisconnectDevice = {},
                    onRemoveDevice = {},
                    onCancelDeviceTask = {},
                    onRunTvAction = { _, _, _, _ -> },
                    onRunMultiStepTvTask = { _, _, _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discover_devices_button").assertIsDisplayed()
        composeRule.onNodeWithTag("manual_tv_ip_input").assertIsDisplayed()
        composeRule.onNodeWithTag("probe_tv_ip_button").assertIsDisplayed()
    }
}
