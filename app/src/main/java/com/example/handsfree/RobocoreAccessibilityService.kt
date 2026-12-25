package com.example.handsfree

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "RobocoreA11y"

class RobocoreAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var continuousScrollJob: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        refreshSnapshot()
        Log.i(TAG, "ROBOCORE AccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                refreshSnapshot()
            }
        }
    }

    override fun onInterrupt() {
        stopAllMotion()
    }

    override fun onDestroy() {
        stopAllMotion()
        scope.cancel()
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
        _snapshot.value = null
        super.onDestroy()
    }

    fun refreshSnapshot(): ScreenSnapshot? {
        val root = try {
            rootInActiveWindow
        } catch (_: Exception) {
            null
        } ?: return null

        val pkg = root.packageName?.toString().orEmpty()
        val appLabel = resolveAppLabel(this, pkg)
        val collected = mutableListOf<ScreenElementNode>()
        var hasSensitive = false
        var visited = 0
        var nextIndex = 1

        fun traverse(node: AccessibilityNodeInfo?) {
            if (node == null || visited >= 140 || collected.size >= 40) return
            visited++

            val sensitive = ScreenPrivacyGuard.isSensitiveNode(node)
            if (sensitive) {
                hasSensitive = true
            }

            val clickable = node.isClickable
            val editable = node.isEditable
            if ((clickable || editable) && node.isVisibleToUser) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() >= 16 && rect.height() >= 16) {
                    val label = if (sensitive) {
                        "Protected field"
                    } else {
                        extractReadableLabel(node)
                    }
                    if (label.isNotBlank() || editable || clickable) {
                        val displayLabel = label.ifBlank {
                            if (editable) "Text box" else "Button $nextIndex"
                        }
                        collected += ScreenElementNode(
                            index = nextIndex++,
                            label = displayLabel.take(60),
                            viewId = node.viewIdResourceName,
                            className = node.className?.toString().orEmpty(),
                            left = rect.left,
                            top = rect.top,
                            right = rect.right,
                            bottom = rect.bottom,
                            isClickable = clickable,
                            isEditable = editable,
                            isSensitive = sensitive
                        )
                    }
                }
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                val child = try {
                    node.getChild(i)
                } catch (_: Exception) {
                    null
                }
                if (child != null) {
                    traverse(child)
                }
            }
        }

        traverse(root)
        val snap = ScreenSnapshot(
            packageName = pkg,
            appLabel = appLabel,
            elements = collected,
            hasSensitiveFields = hasSensitive
        )
        _snapshot.value = snap
        return snap
    }

    private fun extractReadableLabel(node: AccessibilityNodeInfo): String {
        val primary = node.text?.toString()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                node.hintText?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
        if (!primary.isNullOrBlank()) return primary

        for (i in 0 until node.childCount.coerceAtMost(6)) {
            val child = try {
                node.getChild(i)
            } catch (_: Exception) {
                null
            } ?: continue
            if (ScreenPrivacyGuard.isSensitiveNode(child)) continue
            val childTxt = child.text?.toString()?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: child.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            if (!childTxt.isNullOrBlank()) return childTxt
        }
        return ""
    }

    fun performBackAction(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun performHomeAction(): Boolean {
        stopAllMotion()
        return performGlobalAction(GLOBAL_ACTION_HOME)
    }

    fun performRecentsAction(): Boolean {
        stopAllMotion()
        return performGlobalAction(GLOBAL_ACTION_RECENTS)
    }

    fun stopAllMotion() {
        continuousScrollJob?.cancel()
        continuousScrollJob = null
        _isContinuousScrolling.value = false
    }

    fun startContinuousScroll(down: Boolean, slow: Boolean) {
        stopAllMotion()
        _isContinuousScrolling.value = true
        val stepIntervalMs = if (slow) 1300L else 520L
        val durationMs = if (slow) 680L else 240L
        val distanceFraction = if (slow) 0.34f else 0.62f

        continuousScrollJob = scope.launch {
            while (true) {
                performSwipeScroll(down = down, durationMs = durationMs, distanceFraction = distanceFraction)
                delay(stepIntervalMs)
            }
        }
    }

    fun performSwipeScroll(down: Boolean, durationMs: Long = 320L, distanceFraction: Float = 0.52f): Boolean {
        val dm = resources.displayMetrics
        val cx = dm.widthPixels * 0.5f
        val startY = if (down) dm.heightPixels * (0.5f + distanceFraction * 0.45f) else dm.heightPixels * (0.5f - distanceFraction * 0.45f)
        val endY = if (down) dm.heightPixels * (0.5f - distanceFraction * 0.45f) else dm.heightPixels * (0.5f + distanceFraction * 0.45f)

        val path = Path().apply {
            moveTo(cx, startY.coerceIn(60f, dm.heightPixels - 60f))
            lineTo(cx, endY.coerceIn(60f, dm.heightPixels - 60f))
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(100L, 1200L))
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun tapByNumber(index: Int): Pair<Boolean, String> {
        val snap = refreshSnapshot() ?: return false to "Screen unavailable."
        val target = snap.elements.firstOrNull { it.index == index }
            ?: return false to "Button number $index was not found on screen."
        if (target.isSensitive) {
            return false to "Safety block: password or OTP controls cannot be tapped automatically."
        }
        val ok = tapCoordinates(target.centerX.toFloat(), target.centerY.toFloat())
        return ok to if (ok) "Tapped #${target.index} (${target.label})." else "Could not tap #${target.index}."
    }

    fun tapByName(query: String): Pair<Boolean, String> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return false to "No button name specified."
        val snap = refreshSnapshot() ?: return false to "Screen unavailable."
        val match = snap.elements.firstOrNull { !it.isSensitive && it.label.lowercase() == q }
            ?: snap.elements.firstOrNull { !it.isSensitive && it.label.lowercase().contains(q) }
            ?: return false to "Could not find \"$query\" on this screen."

        val ok = tapCoordinates(match.centerX.toFloat(), match.centerY.toFloat())
        return ok to if (ok) "Tapped ${match.label}." else "Could not tap ${match.label}."
    }

    fun tapCoordinates(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun typeIntoFocusedOrEditable(text: String, submitSearch: Boolean): Pair<Boolean, String> {
        val root = try {
            rootInActiveWindow
        } catch (_: Exception) {
            null
        } ?: return false to "No active screen available."

        val editableNode = findEditableNode(root)
            ?: return false to "No text input box found on screen."

        if (ScreenPrivacyGuard.isSensitiveNode(editableNode)) {
            return false to "Safety block: I never enter passwords or OTPs."
        }

        editableNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        editableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val setOk = editableNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        if (setOk && submitSearch) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                editableNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            }
            // Fallback: tap a visible "Search" button if present
            scope.launch {
                delay(180L)
                tapByName("Search")
            }
        }
        return setOk to if (setOk) {
            if (submitSearch) "Searched \"$text\"." else "Typed \"$text\"."
        } else {
            "Could not enter text into this field."
        }
    }

    fun deleteTextFromEditable(clearAll: Boolean): Pair<Boolean, String> {
        val root = try {
            rootInActiveWindow
        } catch (_: Exception) {
            null
        } ?: return false to "No active screen available."

        val editableNode = findEditableNode(root)
            ?: return false to "No text field found."

        if (ScreenPrivacyGuard.isSensitiveNode(editableNode)) {
            return false to "Safety block: protected password or OTP field."
        }

        val current = editableNode.text?.toString().orEmpty()
        val updated = if (clearAll) {
            ""
        } else {
            val idx = current.trimEnd().lastIndexOf(' ')
            if (idx > 0) current.substring(0, idx) else ""
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updated)
        }
        val ok = editableNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return ok to if (ok) {
            if (clearAll) "Cleared text." else "Deleted last word."
        } else {
            "Could not modify text."
        }
    }

    private fun findEditableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) return focused

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var guard = 0
        while (queue.isNotEmpty() && guard < 120) {
            guard++
            val cur = queue.removeFirst()
            if (cur.isEditable && cur.isVisibleToUser) return cur
            for (i in 0 until cur.childCount) {
                cur.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    companion object {
        @Volatile
        var instance: RobocoreAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _snapshot = MutableStateFlow<ScreenSnapshot?>(null)
        val snapshot: StateFlow<ScreenSnapshot?> = _snapshot.asStateFlow()

        private val _isContinuousScrolling = MutableStateFlow(false)
        val isContinuousScrolling: StateFlow<Boolean> = _isContinuousScrolling.asStateFlow()

        fun resolveAppLabel(context: Context, packageName: String): String {
            if (packageName.isBlank()) return "Unknown"
            return try {
                val pm = context.packageManager
                val info = pm.getApplicationInfo(packageName, 0)
                pm.getApplicationLabel(info).toString()
            } catch (_: Exception) {
                packageName.substringAfterLast('.')
            }
        }

        fun openAppByName(context: Context, rawName: String): Pair<Boolean, String> {
            val clean = rawName.trim().lowercase()
                .removePrefix("the ").removeSuffix(" app").trim()
            if (clean.isEmpty()) return false to "Please name an app to open."

            val pm = context.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val activities = pm.queryIntentActivities(launcherIntent, 0)

            val aliasMap = mapOf(
                "yt" to "youtube",
                "you tube" to "youtube",
                "wa" to "whatsapp",
                "whats app" to "whatsapp",
                "insta" to "instagram",
                "fb" to "facebook",
                "browser" to "chrome",
                "mail" to "gmail",
                "store" to "play store",
                "robocore" to "robocore"
            )
            val query = aliasMap[clean] ?: clean

            val matched = activities.firstOrNull {
                it.loadLabel(pm).toString().trim().lowercase() == query
            } ?: activities.firstOrNull {
                it.loadLabel(pm).toString().trim().lowercase().contains(query)
            } ?: activities.firstOrNull {
                it.activityInfo.packageName.lowercase().contains(query.replace(" ", ""))
            } ?: return false to "Could not find an installed app named \"$rawName\"."

            val launch = pm.getLaunchIntentForPackage(matched.activityInfo.packageName)
                ?: return false to "App \"${matched.loadLabel(pm)}\" cannot be launched."

            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(launch)
            return true to "Opening ${matched.loadLabel(pm)}."
        }

        fun adjustVolume(context: Context, delta: Int, mute: Boolean = false): String {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return "Audio controller unavailable."
            return if (mute) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                "Volume muted."
            } else if (delta > 0) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                "Volume up."
            } else {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                "Volume down."
            }
        }

        fun sendMediaKey(context: Context, keyCode: Int): String {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return "Media controller unavailable."
            val now = SystemClock.uptimeMillis()
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
            return when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY -> "Playing media."
                KeyEvent.KEYCODE_MEDIA_PAUSE -> "Paused media."
                KeyEvent.KEYCODE_MEDIA_NEXT -> "Next."
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "Previous."
                else -> "Media action sent."
            }
        }
    }
}
