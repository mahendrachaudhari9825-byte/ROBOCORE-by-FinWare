package com.example.core

import android.content.Context
import com.example.ai.HybridIntelligenceManager
import com.example.ai.OnlineAiEngine
import com.example.commands.IntentRouter
import com.example.data.RobocoreDatabase
import com.example.data.RobocoreRepository
import com.example.data.SettingsDataStore
import com.example.devices.AndroidTvRemoteClient
import com.example.devices.DeviceCapabilityManager
import com.example.devices.DeviceControlEngine
import com.example.devices.DeviceDiscoveryManager
import com.example.devices.SsdpDialClient
import com.example.devices.UniversalDeviceSearchEngine
import com.example.display.DisplayControlManager
import com.example.embodied.EmbodiedEngine
import com.example.hardware.HardwareManager
import com.example.hardware.SafetySupervisor
import com.example.vision.CameraVisionManager
import com.example.voice.SynthAudioEngine
import com.example.voice.TtsEngine
import com.example.voice.VoiceInputEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class RobocoreContainer(context: Context) {
    private val appContext = context.applicationContext
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settingsDataStore = SettingsDataStore(appContext)
    val database = RobocoreDatabase.getInstance(appContext)
    val repository = RobocoreRepository(database)

    val permissionManager = PermissionManager(appContext)
    val systemMonitor = SystemMonitor(appContext, applicationScope)
    val sensorReflexManager = SensorReflexManager(appContext)
    val displayControlManager = DisplayControlManager()

    val ttsEngine = TtsEngine(appContext)
    val synthAudioEngine = SynthAudioEngine(applicationScope)
    val voiceInputEngine = VoiceInputEngine(appContext)
    val intentRouter = IntentRouter()

    val onlineAiEngine = OnlineAiEngine()
    val hybridIntelligenceManager = HybridIntelligenceManager(onlineAiEngine)

    val cameraVisionManager = CameraVisionManager(appContext)
    val safetySupervisor = SafetySupervisor()
    val hardwareManager = HardwareManager(safetySupervisor)
    val embodiedEngine = EmbodiedEngine(hybridIntelligenceManager, safetySupervisor)

    val contextBridge = RobocoreContextBridge
    val ssdpDialClient = SsdpDialClient()
    val androidTvRemoteClient = AndroidTvRemoteClient()
    val deviceCapabilityManager = DeviceCapabilityManager()
    val deviceDiscoveryManager = DeviceDiscoveryManager(appContext, ssdpDialClient, deviceCapabilityManager)
    val deviceControlEngine = DeviceControlEngine(
        repository = repository,
        discoveryManager = deviceDiscoveryManager,
        capabilityManager = deviceCapabilityManager,
        ssdpDialClient = ssdpDialClient,
        androidTvRemoteClient = androidTvRemoteClient
    )
    val universalSearchEngine = UniversalDeviceSearchEngine(appContext)
}
