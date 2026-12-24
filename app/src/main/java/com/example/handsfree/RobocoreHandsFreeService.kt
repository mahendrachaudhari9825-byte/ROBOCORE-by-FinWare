package com.example.handsfree

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

private const val TAG = "RobocoreHandsFreeSvc"
private const val CHANNEL_ID = "robocore_handsfree_channel"
private const val NOTIFICATION_ID = 4010

object RobocoreHandsFreeController {
    const val ACTION_START_LISTEN = "com.example.handsfree.ACTION_START_LISTEN"
    const val ACTION_STOP_LISTEN = "com.example.handsfree.ACTION_STOP_LISTEN"
    const val ACTION_STOP_ALL = "com.example.handsfree.ACTION_STOP_ALL"
    const val ACTION_TOGGLE_NUMBERS = "com.example.handsfree.ACTION_TOGGLE_NUMBERS"
    const val EXTRA_WAKE_WORD_REQUIRED = "extra_wake_word_required"

    private val _status = MutableStateFlow(HandsFreeServiceStatus())
    val status: StateFlow<HandsFreeServiceStatus> = _status.asStateFlow()

    internal fun updateStatus(transform: (HandsFreeServiceStatus) -> HandsFreeServiceStatus) {
        _status.update(transform)
    }

    fun refreshPermissionsStatus(context: Context) {
        val a11yEnabled = isAccessibilityEnabled(context) || RobocoreAccessibilityService.isConnected.value
        val overlayGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }
        _status.update {
            it.copy(
                isAccessibilityEnabled = a11yEnabled,
                isOverlayPermissionGranted = overlayGranted
            )
        }
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        if (RobocoreAccessibilityService.isConnected.value) return true
        return try {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            enabled.contains(context.packageName) &&
                enabled.contains(RobocoreAccessibilityService::class.java.simpleName)
        } catch (_: Exception) {
            false
        }
    }

    fun startService(context: Context, wakeWordRequired: Boolean = false) {
        val intent = Intent(context, RobocoreHandsFreeService::class.java).apply {
            action = ACTION_START_LISTEN
            putExtra(EXTRA_WAKE_WORD_REQUIRED, wakeWordRequired)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopService(context: Context) {
        RobocoreAccessibilityService.instance?.stopAllMotion()
        context.stopService(Intent(context, RobocoreHandsFreeService::class.java))
        _status.update {
            it.copy(
                isServiceRunning = false,
                isAlwaysListeningActive = false,
                isListeningNow = false,
                isContinuousScrolling = false,
                numbersOverlayVisible = false
            )
        }
    }

    fun toggleAlwaysListening(context: Context) {
        val current = _status.value
        if (!current.isServiceRunning) {
            startService(context, wakeWordRequired = current.wakeWordRequired)
            return
        }
        val intent = Intent(context, RobocoreHandsFreeService::class.java).apply {
            action = if (current.isAlwaysListeningActive) ACTION_STOP_LISTEN else ACTION_START_LISTEN
            putExtra(EXTRA_WAKE_WORD_REQUIRED, current.wakeWordRequired)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun toggleNumbersOverlay(context: Context) {
        if (!_status.value.isServiceRunning) {
            _status.update { it.copy(numbersOverlayVisible = !it.numbersOverlayVisible) }
            return
        }
        val intent = Intent(context, RobocoreHandsFreeService::class.java).apply {
            action = ACTION_TOGGLE_NUMBERS
        }
        context.startService(intent)
    }

    fun triggerImmediateStop(context: Context) {
        RobocoreAccessibilityService.instance?.stopAllMotion()
        if (_status.value.isServiceRunning) {
            val intent = Intent(context, RobocoreHandsFreeService::class.java).apply {
                action = ACTION_STOP_ALL
            }
            context.startService(intent)
        }
    }
}

class RobocoreHandsFreeService : Service(), TextToSpeech.OnInitListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val planner = GeminiHandsFreePlanner()

    private var windowManager: WindowManager? = null
    private var floatingOrbView: View? = null
    private var orbParams: WindowManager.LayoutParams? = null
    private var orbCircleBg: GradientDrawable? = null
    private var orbStopButton: TextView? = null
    private var orbNumbersButton: TextView? = null

    private var numbersOverlayView: NumbersBadgeOverlayView? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var isSpeakingNow = false
    private var restartJob: Job? = null

    private var memory = HandsFreeConversationMemory()
    private var pendingConfirmation: PendingConfirmation? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        createNotificationChannel()
        tts = TextToSpeech(this, this)
        initSpeechRecognizer()

        RobocoreHandsFreeController.refreshPermissionsStatus(this)
        RobocoreHandsFreeController.updateStatus {
            it.copy(isServiceRunning = true, isAlwaysListeningActive = true)
        }

        // Observe Accessibility screen snapshots & update numbers overlay + memory
        scope.launch {
            RobocoreAccessibilityService.snapshot.collect { snap ->
                if (snap != null && snap.packageName != packageName) {
                    memory = memory.copy(
                        currentAppPackage = snap.packageName,
                        currentAppName = snap.appLabel,
                        lastScreenSummary = ScreenPrivacyGuard.sanitizeScreenForAi(snap)
                    )
                }
                RobocoreHandsFreeController.updateStatus {
                    it.copy(
                        currentAppLabel = snap?.appLabel ?: it.currentAppLabel,
                        detectedElements = snap?.elements.orEmpty(),
                        isAccessibilityEnabled = RobocoreAccessibilityService.isConnected.value
                    )
                }
                if (snap != null && snap.appLabel.isNotBlank()) {
                    com.example.core.RobocoreContextBridge.update { cur ->
                        cur.copy(currentPhoneAppLabel = snap.appLabel)
                    }
                }
                numbersOverlayView?.updateElements(snap?.elements.orEmpty())
            }
        }

        scope.launch {
            RobocoreAccessibilityService.isContinuousScrolling.collect { scrolling ->
                RobocoreHandsFreeController.updateStatus {
                    it.copy(isContinuousScrolling = scrolling)
                }
                refreshFloatingOrbVisuals()
            }
        }

        showFloatingOrbIfPermitted()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val wakeWord = intent?.getBooleanExtra(RobocoreHandsFreeController.EXTRA_WAKE_WORD_REQUIRED, false)
            ?: RobocoreHandsFreeController.status.value.wakeWordRequired

        startForegroundSafely(
            buildNotification(
                if (RobocoreHandsFreeController.status.value.isAlwaysListeningActive) {
                    "Listening in background • Say a command or 'Stop'"
                } else {
                    "ROBOCORE ready • Tap orb to listen"
                }
            )
        )

        when (intent?.action) {
            RobocoreHandsFreeController.ACTION_STOP_ALL -> {
                haltEverythingImmediately()
            }
            RobocoreHandsFreeController.ACTION_STOP_LISTEN -> {
                RobocoreHandsFreeController.updateStatus {
                    it.copy(isAlwaysListeningActive = false, isListeningNow = false)
                }
                stopListeningCycle()
                refreshFloatingOrbVisuals()
            }
            RobocoreHandsFreeController.ACTION_TOGGLE_NUMBERS -> {
                val next = !RobocoreHandsFreeController.status.value.numbersOverlayVisible
                setNumbersOverlayVisible(next)
            }
            else -> {
                RobocoreHandsFreeController.updateStatus {
                    it.copy(
                        isServiceRunning = true,
                        isAlwaysListeningActive = true,
                        wakeWordRequired = wakeWord
                    )
                }
                showFloatingOrbIfPermitted()
                scheduleListening(delayMs = 250L)
                refreshFloatingOrbVisuals()
            }
        }

        return START_STICKY
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isTtsReady = true
            tts?.language = Locale("en", "IN")
            tts?.setSpeechRate(1.02f)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    isSpeakingNow = true
                }

                override fun onDone(utteranceId: String?) {
                    isSpeakingNow = false
                    if (RobocoreHandsFreeController.status.value.isAlwaysListeningActive) {
                        scheduleListening(420L)
                    }
                }

                @Deprecated("Deprecated in API 21")
                override fun onError(utteranceId: String?) {
                    isSpeakingNow = false
                    if (RobocoreHandsFreeController.status.value.isAlwaysListeningActive) {
                        scheduleListening(520L)
                    }
                }
            })
        }
    }

    private fun startForegroundSafely(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val hasMic = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                val type = if (hasMic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    0
                }
                if (type != 0) {
                    startForeground(NOTIFICATION_ID, notification, type)
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unable to enter microphone foreground service", e)
            stopSelf()
        }
    }

    private fun initSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            RobocoreHandsFreeController.updateStatus {
                it.copy(lastExecutedAction = "SpeechRecognizer unavailable on this device")
            }
            return
        }
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    RobocoreHandsFreeController.updateStatus { it.copy(isListeningNow = true) }
                    refreshFloatingOrbVisuals()
                }

                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    RobocoreHandsFreeController.updateStatus { it.copy(isListeningNow = false) }
                    refreshFloatingOrbVisuals()
                }

                override fun onError(error: Int) {
                    RobocoreHandsFreeController.updateStatus { it.copy(isListeningNow = false) }
                    refreshFloatingOrbVisuals()
                    if (!RobocoreHandsFreeController.status.value.isAlwaysListeningActive) return

                    val backoff = when (error) {
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                        SpeechRecognizer.ERROR_AUDIO -> 1350L
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            RobocoreHandsFreeController.updateStatus {
                                it.copy(
                                    isAlwaysListeningActive = false,
                                    lastExecutedAction = "Mic permission required"
                                )
                            }
                            return
                        }
                        else -> 580L
                    }
                    scheduleListening(backoff)
                }

                override fun onResults(results: Bundle?) {
                    RobocoreHandsFreeController.updateStatus { it.copy(isListeningNow = false) }
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val heard = matches?.firstOrNull().orEmpty().trim()
                    if (heard.isNotEmpty()) {
                        handleHeardSpeech(heard)
                    } else if (RobocoreHandsFreeController.status.value.isAlwaysListeningActive) {
                        scheduleListening(450L)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty().trim()
                    if (partial.isNotEmpty() && planner.isStopPhrase(partial)) {
                        // Instant barge-in stop without even waiting for final result
                        haltEverythingImmediately()
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }
    }

    private fun scheduleListening(delayMs: Long) {
        restartJob?.cancel()
        restartJob = scope.launch {
            delay(delayMs)
            val st = RobocoreHandsFreeController.status.value
            if (!st.isAlwaysListeningActive || isSpeakingNow) return@launch
            val hasMic = ContextCompat.checkSelfPermission(
                this@RobocoreHandsFreeService,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) return@launch

            try {
                if (speechRecognizer == null) {
                    initSpeechRecognizer()
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 2)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                }
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                Log.w(TAG, "SpeechRecognizer restart error", e)
                scheduleListening(1400L)
            }
        }
    }

    private fun stopListeningCycle() {
        restartJob?.cancel()
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
        } catch (_: Exception) {
        }
        RobocoreHandsFreeController.updateStatus { it.copy(isListeningNow = false) }
    }

    private fun handleHeardSpeech(rawSpeech: String) {
        val statusNow = RobocoreHandsFreeController.status.value
        val allowBypass = statusNow.isContinuousScrolling ||
            pendingConfirmation != null ||
            planner.isStopPhrase(rawSpeech) ||
            !statusNow.wakeWordRequired

        var cleanedSpeech = rawSpeech
        if (!allowBypass && statusNow.wakeWordRequired) {
            val wakePrefixes = listOf("hey robocore", "ok robocore", "robocore", "hey robot", "robot")
            val low = rawSpeech.lowercase()
            val hit = wakePrefixes.firstOrNull { low.startsWith(it) || low.contains(it) }
            if (hit == null) {
                if (statusNow.isAlwaysListeningActive) scheduleListening(420L)
                return
            }
            cleanedSpeech = low.substringAfter(hit).trim().ifBlank { rawSpeech }
        }

        RobocoreHandsFreeController.updateStatus { it.copy(lastHeardSpeech = cleanedSpeech) }

        val lowTvCheck = cleanedSpeech.lowercase()
        val looksLikeTvCmd = (lowTvCheck.contains(" tv") || lowTvCheck.contains("television")) &&
            listOf("open", "play", "pause", "volume", "mute", "search", "channel", "power", "home", "back", "hdmi", "input", "connect").any { it in lowTvCheck }
        if (looksLikeTvCmd) {
            com.example.core.RobocoreContextBridge.emitTvCommandForward(cleanedSpeech)
            com.example.core.RobocoreContextBridge.emitBackgroundTurn(
                heardText = cleanedSpeech,
                actionSummary = "Forwarded to TV control engine",
                spokenReply = "Sending that to your TV.",
                appLabel = statusNow.currentAppLabel
            )
            RobocoreHandsFreeController.updateStatus { it.copy(lastExecutedAction = "TV: $cleanedSpeech") }
            speakBrief("Sending that to your TV.")
            return
        }

        scope.launch {
            val snap = RobocoreAccessibilityService.instance?.refreshSnapshot()
                ?: RobocoreAccessibilityService.snapshot.value

            val planResult = planner.plan(
                rawTranscript = cleanedSpeech,
                snapshot = snap,
                memory = memory,
                pendingConfirmation = pendingConfirmation,
                allowOnlineAi = isNetworkOnline(),
                unifiedContextSummary = com.example.core.RobocoreContextBridge.currentSummary()
            )

            if (planResult.cancelPending) {
                pendingConfirmation = null
                RobocoreAccessibilityService.instance?.stopAllMotion()
                RobocoreHandsFreeController.updateStatus {
                    it.copy(
                        pendingConfirmation = null,
                        lastExecutedAction = planResult.spokenReply.ifBlank { "Stopped" }
                    )
                }
                if (planResult.spokenReply.isNotBlank()) {
                    speakBrief(planResult.spokenReply)
                } else if (RobocoreHandsFreeController.status.value.isAlwaysListeningActive) {
                    scheduleListening(420L)
                }
                return@launch
            }

            if (planResult.confirmPending) {
                val pending = pendingConfirmation
                pendingConfirmation = null
                RobocoreHandsFreeController.updateStatus { it.copy(pendingConfirmation = null) }
                if (pending != null) {
                    executePlannedActions(
                        actions = pending.actions.map { it.copy(requiresConfirmation = false) },
                        spokenFollowUp = "Done."
                    )
                    return@launch
                }
            }

            if (!planResult.followUpQuestion.isNullOrBlank()) {
                memory = memory.copy(
                    lastRobotQuestion = planResult.followUpQuestion,
                    lastTarget = planResult.suggestedTarget ?: memory.lastTarget
                )
            } else if (!planResult.suggestedTarget.isNullOrBlank()) {
                memory = memory.copy(
                    lastTarget = planResult.suggestedTarget,
                    lastRobotQuestion = null
                )
            }

            executePlannedActions(
                actions = planResult.actions,
                spokenFollowUp = planResult.spokenReply
            )
        }
    }

    private suspend fun executePlannedActions(
        actions: List<PlannedDeviceAction>,
        spokenFollowUp: String
    ) {
        if (actions.isEmpty()) {
            if (spokenFollowUp.isNotBlank()) {
                speakBrief(spokenFollowUp)
            } else if (RobocoreHandsFreeController.status.value.isAlwaysListeningActive) {
                scheduleListening(450L)
            }
            return
        }

        val a11y = RobocoreAccessibilityService.instance
        var summary = ""

        for (idx in actions.indices) {
            val action = actions[idx]

            // Confirmation gate for Send / Post / Delete / Pay
            if (action.requiresConfirmation) {
                val remaining = actions.drop(idx)
                val prompt = action.confirmationPrompt ?: "Confirm before I proceed?"
                val pending = PendingConfirmation(remaining, prompt)
                pendingConfirmation = pending
                RobocoreHandsFreeController.updateStatus {
                    it.copy(
                        pendingConfirmation = pending,
                        lastExecutedAction = "Waiting confirmation"
                    )
                }
                speakBrief(prompt)
                return
            }

            val (ok, msg) = when (action.type) {
                HandsFreeActionType.STOP_ALL -> {
                    haltEverythingImmediately()
                    return
                }
                HandsFreeActionType.OPEN_APP -> {
                    val res = RobocoreAccessibilityService.openAppByName(this, action.target)
                    if (res.first && idx < actions.lastIndex) {
                        delay(950L)
                    }
                    res
                }
                HandsFreeActionType.SWITCH_APP -> {
                    if (a11y == null) false to "Enable Accessibility Service first."
                    else a11y.performRecentsAction() to "App switcher"
                }
                HandsFreeActionType.CLOSE_CURRENT_APP -> {
                    if (a11y == null) false to "Enable Accessibility Service first."
                    else a11y.performHomeAction() to "Closed app"
                }
                HandsFreeActionType.BACK -> {
                    if (a11y == null) false to "Enable Accessibility Service first."
                    else a11y.performBackAction() to "Back"
                }
                HandsFreeActionType.HOME -> {
                    if (a11y == null) false to "Enable Accessibility Service first."
                    else a11y.performHomeAction() to "Home"
                }
                HandsFreeActionType.SCROLL_DOWN -> {
                    if (a11y == null) false to "Enable Accessibility Service first."
                    else a11y.performSwipeScroll(down = true) to "Scrolled down"
                }
                HandsFreeActionType.SCROLL_UP -> {
                    if (a11y == null) false to "Enable Accessibility Service first."
                    else a11y.performSwipeScroll(down = false) to "Scrolled up"
                }
                HandsFreeActionType.SCROLL_SLOW_DOWN -> {
                    if (a11y == null) false to "Enable Accessibility Service first."
                    else {
                        a11y.startContinuousScroll(down = true, slow = true)
                        RobocoreHandsFreeController.updateStatus { it.copy(scrollDirectionLabel = "Slow Down") }
                        true to "Slowly scrolling down"
                    }
                }
                HandsFreeActionType.SCROLL_SLOW_UP -> {
                    if (a11y == null) false to "Enable Accessibility Service first."
                    else {
                        a11y.startContinuousScroll(down = false, slow = true)
                        RobocoreHandsFreeController.updateStatus { it.copy(scrollDirectionLabel = "Slow Up") }
                        true to "Slowly scrolling up"
                    }
                }
                HandsFreeActionType.SCROLL_FAST_DOWN -> {
                    if (a11y == null) false to "Enable Accessibility Service first."
                    else a11y.performSwipeScroll(down = true, durationMs = 170L, distanceFraction = 0.72f) to "Fast scroll down"
                }
                HandsFreeActionType.SCROLL_FAST_UP -> {
                    if (a11y == null) false to "Enable Accessibility Service first."
                    else a11y.performSwipeScroll(down = false, durationMs = 170L, distanceFraction = 0.72f) to "Fast scroll up"
                }
                HandsFreeActionType.TAP_BY_NUMBER -> {
                    if (a11y == null) false to "Enable Accessibility Service first."
                    else a11y.tapByNumber(action.numberIndex ?: 1)
                }
                HandsFreeActionType.TAP_BY_NAME -> {
                    if (a11y == null) false to "Enable Accessibility Service first."
                    else a11y.tapByName(action.target)
                }
                HandsFreeActionType.TYPE_TEXT -> {
                    if (a11y == null) false to "Enable Accessibility Service first."
                    else a11y.typeIntoFocusedOrEditable(action.text, submitSearch = false)
                }
                HandsFreeActionType.SEARCH_TEXT -> {
                    if (a11y == null) {
                        false to "Enable Accessibility Service first."
                    } else {
                        // If a search bar button exists instead of an active edit box, try tapping Search icon first
                        val direct = a11y.typeIntoFocusedOrEditable(action.text, submitSearch = true)
                        if (direct.first) {
                            direct
                        } else {
                            a11y.tapByName("Search")
                            delay(550L)
                            a11y.typeIntoFocusedOrEditable(action.text, submitSearch = true)
                        }
                    }
                }
                HandsFreeActionType.DELETE_TEXT -> {
                    if (a11y == null) false to "Enable Accessibility Service first."
                    else a11y.deleteTextFromEditable(clearAll = action.text == "__CLEAR_ALL__")
                }
                HandsFreeActionType.VOLUME_UP -> true to RobocoreAccessibilityService.adjustVolume(this, +1)
                HandsFreeActionType.VOLUME_DOWN -> true to RobocoreAccessibilityService.adjustVolume(this, -1)
                HandsFreeActionType.VOLUME_MUTE -> true to RobocoreAccessibilityService.adjustVolume(this, 0, mute = true)
                HandsFreeActionType.MEDIA_PLAY -> true to RobocoreAccessibilityService.sendMediaKey(this, KeyEvent.KEYCODE_MEDIA_PLAY)
                HandsFreeActionType.MEDIA_PAUSE -> true to RobocoreAccessibilityService.sendMediaKey(this, KeyEvent.KEYCODE_MEDIA_PAUSE)
                HandsFreeActionType.MEDIA_NEXT -> true to RobocoreAccessibilityService.sendMediaKey(this, KeyEvent.KEYCODE_MEDIA_NEXT)
                HandsFreeActionType.MEDIA_PREVIOUS -> true to RobocoreAccessibilityService.sendMediaKey(this, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                HandsFreeActionType.SHOW_NUMBERS -> {
                    setNumbersOverlayVisible(true)
                    true to "Numbers visible"
                }
                HandsFreeActionType.HIDE_NUMBERS -> {
                    setNumbersOverlayVisible(false)
                    true to "Numbers hidden"
                }
                HandsFreeActionType.ASK_CLARIFICATION -> {
                    true to spokenFollowUp
                }
                HandsFreeActionType.SPEAK_REPLY -> {
                    true to spokenFollowUp
                }
            }

            memory = memory.copy(
                lastActionType = action.type,
                lastTarget = action.target.takeIf { it.isNotBlank() } ?: memory.lastTarget
            )
            summary = msg
            if (!ok) break
            if (idx < actions.lastIndex) delay(320L)
        }

        val replyToSpeak = if (summary.isNotBlank() && actions.none { it.type == HandsFreeActionType.SPEAK_REPLY || it.type == HandsFreeActionType.ASK_CLARIFICATION }) {
            summary
        } else {
            spokenFollowUp.ifBlank { summary }
        }

        val curStatus = RobocoreHandsFreeController.status.value
        val execSummary = summary.ifBlank { replyToSpeak }
        RobocoreHandsFreeController.updateStatus {
            it.copy(lastExecutedAction = execSummary)
        }
        com.example.core.RobocoreContextBridge.emitBackgroundTurn(
            heardText = curStatus.lastHeardSpeech,
            actionSummary = execSummary,
            spokenReply = replyToSpeak,
            appLabel = curStatus.currentAppLabel
        )
        updateNotification("App: ${curStatus.currentAppLabel} • $summary")

        if (replyToSpeak.isNotBlank()) {
            speakBrief(replyToSpeak)
        } else if (RobocoreHandsFreeController.status.value.isAlwaysListeningActive) {
            scheduleListening(420L)
        }
    }

    private fun haltEverythingImmediately() {
        pendingConfirmation = null
        RobocoreAccessibilityService.instance?.stopAllMotion()
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        isSpeakingNow = false
        RobocoreHandsFreeController.updateStatus {
            it.copy(
                isContinuousScrolling = false,
                scrollDirectionLabel = "",
                pendingConfirmation = null,
                lastExecutedAction = "Stopped everything"
            )
        }
        refreshFloatingOrbVisuals()
        speakBrief("Stopped.")
    }

    private fun speakBrief(text: String) {
        RobocoreHandsFreeController.updateStatus { it.copy(lastSpokenReply = text) }
        if (!isTtsReady || tts == null) {
            if (RobocoreHandsFreeController.status.value.isAlwaysListeningActive) {
                scheduleListening(550L)
            }
            return
        }
        stopListeningCycle()
        isSpeakingNow = true
        val params = Bundle()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, UUID.randomUUID().toString())
    }

    private fun isNetworkOnline(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // Minimal Floating Mic Orb + Number Overlay
    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingOrbIfPermitted() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) return
        if (floatingOrbView != null) return

        val density = resources.displayMetrics.density
        val orbSize = (50 * density).toInt()
        val miniSize = (34 * density).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#E60F172A"))
            setStroke((2 * density).toInt(), Color.parseColor("#00F0FF"))
        }
        orbCircleBg = bg

        val micIcon = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_btn_speak_now)
            setColorFilter(Color.parseColor("#00F0FF"))
            background = bg
            val pad = (11 * density).toInt()
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(orbSize, orbSize)
        }

        val numBtn = TextView(this).apply {
            text = "#"
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#D91E293B"))
                setStroke((1.5f * density).toInt(), Color.parseColor("#A855F7"))
            }
            layoutParams = LinearLayout.LayoutParams(miniSize, miniSize).apply {
                leftMargin = (6 * density).toInt()
            }
            setOnClickListener {
                val next = !RobocoreHandsFreeController.status.value.numbersOverlayVisible
                setNumbersOverlayVisible(next)
            }
        }
        orbNumbersButton = numBtn

        val stopBtn = TextView(this).apply {
            text = "■"
            textSize = 12f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E6DC2626"))
            }
            layoutParams = LinearLayout.LayoutParams(miniSize, miniSize).apply {
                leftMargin = (6 * density).toInt()
            }
            visibility = View.GONE
            setOnClickListener { haltEverythingImmediately() }
        }
        orbStopButton = stopBtn

        container.addView(micIcon)
        container.addView(numBtn)
        container.addView(stopBtn)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (18 * density).toInt()
            y = (110 * density).toInt()
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        micIcon.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = lp.x
                    initialY = lp.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 12 || abs(dy) > 12) {
                        moved = true
                        lp.x = initialX + dx
                        lp.y = initialY + dy
                        try {
                            windowManager?.updateViewLayout(container, lp)
                        } catch (_: Exception) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        RobocoreHandsFreeController.toggleAlwaysListening(this)
                    }
                    true
                }
                else -> false
            }
        }

        orbParams = lp
        floatingOrbView = container
        try {
            windowManager?.addView(container, lp)
            refreshFloatingOrbVisuals()
        } catch (e: Exception) {
            Log.w(TAG, "Failed adding floating mic orb", e)
            floatingOrbView = null
        }
    }

    private fun refreshFloatingOrbVisuals() {
        val st = RobocoreHandsFreeController.status.value
        val density = resources.displayMetrics.density
        val strokeColor = when {
            st.isContinuousScrolling -> Color.parseColor("#FF2E93")
            st.isListeningNow -> Color.parseColor("#00FF9D")
            st.isAlwaysListeningActive -> Color.parseColor("#00F0FF")
            else -> Color.parseColor("#64748B")
        }
        orbCircleBg?.setStroke((2.2f * density).toInt(), strokeColor)
        orbStopButton?.visibility = if (st.isContinuousScrolling || st.pendingConfirmation != null) {
            View.VISIBLE
        } else {
            View.GONE
        }
        orbNumbersButton?.alpha = if (st.numbersOverlayVisible) 1.0f else 0.72f
    }

    private fun setNumbersOverlayVisible(visible: Boolean) {
        RobocoreHandsFreeController.updateStatus { it.copy(numbersOverlayVisible = visible) }
        refreshFloatingOrbVisuals()

        val canOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
        if (!canOverlay) return

        if (visible) {
            if (numbersOverlayView == null) {
                val overlay = NumbersBadgeOverlayView(this)
                val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }
                val lp = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                )
                try {
                    windowManager?.addView(overlay, lp)
                    numbersOverlayView = overlay
                } catch (e: Exception) {
                    Log.w(TAG, "Failed adding numbers overlay", e)
                }
            }
            val elements = RobocoreAccessibilityService.instance?.refreshSnapshot()?.elements
                ?: RobocoreAccessibilityService.snapshot.value?.elements.orEmpty()
            numbersOverlayView?.updateElements(elements)
        } else {
            numbersOverlayView?.let { v ->
                try {
                    windowManager?.removeView(v)
                } catch (_: Exception) {
                }
            }
            numbersOverlayView = null
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(com.example.R.string.handsfree_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps ROBOCORE hands-free voice control active across apps"
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, RobocoreHandsFreeService::class.java).apply {
                action = RobocoreHandsFreeController.ACTION_STOP_ALL
            },
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("ROBOCORE Hands-Free")
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
            .build()
    }

    private fun updateNotification(contentText: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    override fun onDestroy() {
        restartJob?.cancel()
        scope.cancel()
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        floatingOrbView?.let { v ->
            try {
                windowManager?.removeView(v)
            } catch (_: Exception) {
            }
        }
        numbersOverlayView?.let { v ->
            try {
                windowManager?.removeView(v)
            } catch (_: Exception) {
            }
        }
        RobocoreHandsFreeController.updateStatus {
            it.copy(
                isServiceRunning = false,
                isAlwaysListeningActive = false,
                isListeningNow = false,
                numbersOverlayVisible = false
            )
        }
        super.onDestroy()
    }
}

private class NumbersBadgeOverlayView(context: Context) : View(context) {
    private var items: List<ScreenElementNode> = emptyList()
    private val density = context.resources.displayMetrics.density

    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E60F172A")
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00F0FF")
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 11.5f * density
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    fun updateElements(elements: List<ScreenElementNode>) {
        items = elements.filter { !it.isSensitive }.take(35)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = 24f * density
        val h = 18f * density
        val radius = 6f * density

        for (item in items) {
            val left = item.left.toFloat().coerceIn(4f, width - w - 4f)
            val top = item.top.toFloat().coerceIn(4f, height - h - 4f)
            val rect = RectF(left, top, left + w, top + h)
            canvas.drawRoundRect(rect, radius, radius, badgePaint)
            canvas.drawRoundRect(rect, radius, radius, borderPaint)
            val baseline = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(item.index.toString(), rect.centerX(), baseline, textPaint)
        }
    }
}
