package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.BackgroundStyle
import com.example.model.CalibrationPreferences
import com.example.model.DashboardDensity
import com.example.model.DisplayPreferences
import com.example.model.DisplayProfile
import com.example.model.EyeStyle
import com.example.model.FacePreferences
import com.example.model.IntelligenceMode
import com.example.model.IntelligencePreferences
import com.example.model.OrientationPreference
import com.example.model.RobocorePreferences
import com.example.model.SpeakingStyle
import com.example.model.StudioPalette
import com.example.model.ThemeAccent
import com.example.model.ThemePolarity
import com.example.model.VoicePreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.robocoreDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "robocore_preferences"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val EYE_STYLE = stringPreferencesKey("eye_style")
        val EYE_COLOR = longPreferencesKey("eye_color")
        val EYE_SIZE = floatPreferencesKey("eye_size")
        val EYE_SPACING = floatPreferencesKey("eye_spacing")
        val BLINK_SPEED = floatPreferencesKey("blink_speed")
        val EXPRESSION_INTENSITY = floatPreferencesKey("expression_intensity")
        val ANIMATIONS_ENABLED = booleanPreferencesKey("animations_enabled")
        val EYES_CLOSED = booleanPreferencesKey("eyes_closed")

        val THEME_POLARITY = stringPreferencesKey("theme_polarity")
        val THEME_ACCENT = stringPreferencesKey("theme_accent")
        val STUDIO_PALETTE = stringPreferencesKey("studio_palette")
        val CHROMATIC_GRADIENTS = booleanPreferencesKey("chromatic_gradients")
        val BG_STYLE = stringPreferencesKey("bg_style")
        val APP_BRIGHTNESS = floatPreferencesKey("app_brightness")
        val ORIENTATION = stringPreferencesKey("orientation")
        val FULLSCREEN_DEFAULT = booleanPreferencesKey("fullscreen_default")
        val KEEP_AWAKE = booleanPreferencesKey("keep_awake")
        val DEFAULT_PROFILE = stringPreferencesKey("default_profile")
        val DASHBOARD_DENSITY = stringPreferencesKey("dashboard_density")
        val HIDE_LABELS = booleanPreferencesKey("hide_labels")

        val VOICE_ENABLED = booleanPreferencesKey("voice_enabled")
        val SPEAK_RESPONSES = booleanPreferencesKey("speak_responses")
        val SHOW_TEXT_RESPONSE = booleanPreferencesKey("show_text_response")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val VOICE_LANG = stringPreferencesKey("voice_lang")
        val SPEAKING_STYLE = stringPreferencesKey("speaking_style")
        val HANDS_FREE_LOOP = booleanPreferencesKey("hands_free_loop")
        val CHIMES_ENABLED = booleanPreferencesKey("chimes_enabled")

        val INTELLIGENCE_MODE = stringPreferencesKey("intelligence_mode")
        val SAVE_CONVO = booleanPreferencesKey("save_convo")
        val SAVE_COMMANDS = booleanPreferencesKey("save_commands")
        val PROACTIVE_SENSORS = booleanPreferencesKey("proactive_sensors")
        val AMBIENT_LIGHT_ADAPTIVE = booleanPreferencesKey("ambient_light_adaptive")

        val FACE_OFFSET_X = floatPreferencesKey("face_offset_x")
        val FACE_OFFSET_Y = floatPreferencesKey("face_offset_y")
        val DASHBOARD_PADDING = intPreferencesKey("dashboard_padding")
        val UI_SCALE = floatPreferencesKey("ui_scale")
        val SAFE_MARGIN = intPreferencesKey("safe_margin")
    }

    val preferencesFlow: Flow<RobocorePreferences> = context.robocoreDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            RobocorePreferences(
                face = FacePreferences(
                    eyeStyle = EyeStyle.entries.find { it.id == prefs[Keys.EYE_STYLE] }
                        ?: EyeStyle.SOFT_EXPRESSIVE,
                    eyeColorHex = prefs[Keys.EYE_COLOR] ?: 0xFF00E5FF,
                    eyeSizeScale = (prefs[Keys.EYE_SIZE] ?: 1.0f).coerceIn(0.6f, 1.5f),
                    eyeSpacingScale = (prefs[Keys.EYE_SPACING] ?: 1.0f).coerceIn(0.7f, 1.4f),
                    blinkSpeedMultiplier = (prefs[Keys.BLINK_SPEED] ?: 1.0f).coerceIn(0.5f, 2.0f),
                    expressionIntensity = (prefs[Keys.EXPRESSION_INTENSITY] ?: 1.0f).coerceIn(0.4f, 1.4f),
                    animationsEnabled = prefs[Keys.ANIMATIONS_ENABLED] ?: true,
                    eyesClosedManually = prefs[Keys.EYES_CLOSED] ?: false
                ),
                display = DisplayPreferences(
                    polarity = ThemePolarity.entries.find { it.id == prefs[Keys.THEME_POLARITY] }
                        ?: ThemePolarity.DARK,
                    accent = ThemeAccent.entries.find { it.id == prefs[Keys.THEME_ACCENT] }
                        ?: ThemeAccent.CYAN,
                    studioPalette = StudioPalette.entries.find { it.id == prefs[Keys.STUDIO_PALETTE] }
                        ?: StudioPalette.CYBER_STUDIO,
                    chromaticGradientsEnabled = prefs[Keys.CHROMATIC_GRADIENTS] ?: true,
                    backgroundStyle = BackgroundStyle.entries.find { it.id == prefs[Keys.BG_STYLE] }
                        ?: BackgroundStyle.DEEP_CHARCOAL,
                    appBrightness = (prefs[Keys.APP_BRIGHTNESS] ?: 0.75f).coerceIn(0.05f, 1.0f),
                    orientation = OrientationPreference.entries.find { it.id == prefs[Keys.ORIENTATION] }
                        ?: OrientationPreference.LANDSCAPE,
                    fullScreenDefault = prefs[Keys.FULLSCREEN_DEFAULT] ?: false,
                    keepScreenAwake = prefs[Keys.KEEP_AWAKE] ?: true,
                    defaultProfile = DisplayProfile.entries.find { it.id == prefs[Keys.DEFAULT_PROFILE] }
                        ?: DisplayProfile.NORMAL,
                    dashboardDensity = DashboardDensity.entries.find { it.id == prefs[Keys.DASHBOARD_DENSITY] }
                        ?: DashboardDensity.STANDARD,
                    hideDashboardLabels = prefs[Keys.HIDE_LABELS] ?: false
                ),
                voice = VoicePreferences(
                    voiceEnabled = prefs[Keys.VOICE_ENABLED] ?: true,
                    speakResponses = prefs[Keys.SPEAK_RESPONSES] ?: true,
                    showTextResponse = prefs[Keys.SHOW_TEXT_RESPONSE] ?: true,
                    speechRate = (prefs[Keys.SPEECH_RATE] ?: 1.0f).coerceIn(0.5f, 1.8f),
                    speechPitch = (prefs[Keys.SPEECH_PITCH] ?: 1.0f).coerceIn(0.6f, 1.6f),
                    languageTag = prefs[Keys.VOICE_LANG] ?: "en-US",
                    speakingStyle = SpeakingStyle.entries.find { it.id == prefs[Keys.SPEAKING_STYLE] }
                        ?: SpeakingStyle.STANDARD,
                    handsFreeLoopEnabled = prefs[Keys.HANDS_FREE_LOOP] ?: false,
                    chimesEnabled = prefs[Keys.CHIMES_ENABLED] ?: true
                ),
                intelligence = IntelligencePreferences(
                    mode = IntelligenceMode.entries.find { it.id == prefs[Keys.INTELLIGENCE_MODE] }
                        ?: IntelligenceMode.HYBRID,
                    saveConversationHistory = prefs[Keys.SAVE_CONVO] ?: true,
                    saveCommandHistory = prefs[Keys.SAVE_COMMANDS] ?: true,
                    proactiveSensorsEnabled = prefs[Keys.PROACTIVE_SENSORS] ?: true,
                    ambientLightAdaptiveEnabled = prefs[Keys.AMBIENT_LIGHT_ADAPTIVE] ?: true
                ),
                calibration = CalibrationPreferences(
                    faceOffsetX = (prefs[Keys.FACE_OFFSET_X] ?: 0f).coerceIn(-120f, 120f),
                    faceOffsetY = (prefs[Keys.FACE_OFFSET_Y] ?: 0f).coerceIn(-80f, 80f),
                    dashboardPaddingDp = (prefs[Keys.DASHBOARD_PADDING] ?: 8).coerceIn(0, 32),
                    uiScale = (prefs[Keys.UI_SCALE] ?: 1.0f).coerceIn(0.8f, 1.2f),
                    safeMarginDp = (prefs[Keys.SAFE_MARGIN] ?: 4).coerceIn(0, 48)
                )
            )
        }

    suspend fun updateFace(transform: (FacePreferences) -> FacePreferences) {
        context.robocoreDataStore.edit { prefs ->
            val current = readFace(prefs)
            val updated = transform(current)
            prefs[Keys.EYE_STYLE] = updated.eyeStyle.id
            prefs[Keys.EYE_COLOR] = updated.eyeColorHex
            prefs[Keys.EYE_SIZE] = updated.eyeSizeScale.coerceIn(0.6f, 1.5f)
            prefs[Keys.EYE_SPACING] = updated.eyeSpacingScale.coerceIn(0.7f, 1.4f)
            prefs[Keys.BLINK_SPEED] = updated.blinkSpeedMultiplier.coerceIn(0.5f, 2.0f)
            prefs[Keys.EXPRESSION_INTENSITY] = updated.expressionIntensity.coerceIn(0.4f, 1.4f)
            prefs[Keys.ANIMATIONS_ENABLED] = updated.animationsEnabled
            prefs[Keys.EYES_CLOSED] = updated.eyesClosedManually
        }
    }

    suspend fun updateDisplay(transform: (DisplayPreferences) -> DisplayPreferences) {
        context.robocoreDataStore.edit { prefs ->
            val current = readDisplay(prefs)
            val updated = transform(current)
            prefs[Keys.THEME_POLARITY] = updated.polarity.id
            prefs[Keys.THEME_ACCENT] = updated.accent.id
            prefs[Keys.STUDIO_PALETTE] = updated.studioPalette.id
            prefs[Keys.CHROMATIC_GRADIENTS] = updated.chromaticGradientsEnabled
            prefs[Keys.BG_STYLE] = updated.backgroundStyle.id
            prefs[Keys.APP_BRIGHTNESS] = updated.appBrightness.coerceIn(0.05f, 1.0f)
            prefs[Keys.ORIENTATION] = updated.orientation.id
            prefs[Keys.FULLSCREEN_DEFAULT] = updated.fullScreenDefault
            prefs[Keys.KEEP_AWAKE] = updated.keepScreenAwake
            prefs[Keys.DEFAULT_PROFILE] = updated.defaultProfile.id
            prefs[Keys.DASHBOARD_DENSITY] = updated.dashboardDensity.id
            prefs[Keys.HIDE_LABELS] = updated.hideDashboardLabels
        }
    }

    suspend fun updateVoice(transform: (VoicePreferences) -> VoicePreferences) {
        context.robocoreDataStore.edit { prefs ->
            val current = VoicePreferences(
                voiceEnabled = prefs[Keys.VOICE_ENABLED] ?: true,
                speakResponses = prefs[Keys.SPEAK_RESPONSES] ?: true,
                showTextResponse = prefs[Keys.SHOW_TEXT_RESPONSE] ?: true,
                speechRate = prefs[Keys.SPEECH_RATE] ?: 1.0f,
                speechPitch = prefs[Keys.SPEECH_PITCH] ?: 1.0f,
                languageTag = prefs[Keys.VOICE_LANG] ?: "en-US",
                speakingStyle = SpeakingStyle.entries.find { it.id == prefs[Keys.SPEAKING_STYLE] }
                    ?: SpeakingStyle.STANDARD,
                handsFreeLoopEnabled = prefs[Keys.HANDS_FREE_LOOP] ?: false,
                chimesEnabled = prefs[Keys.CHIMES_ENABLED] ?: true
            )
            val updated = transform(current)
            prefs[Keys.VOICE_ENABLED] = updated.voiceEnabled
            prefs[Keys.SPEAK_RESPONSES] = updated.speakResponses
            prefs[Keys.SHOW_TEXT_RESPONSE] = updated.showTextResponse
            prefs[Keys.SPEECH_RATE] = updated.speechRate.coerceIn(0.5f, 1.8f)
            prefs[Keys.SPEECH_PITCH] = updated.speechPitch.coerceIn(0.6f, 1.6f)
            prefs[Keys.VOICE_LANG] = updated.languageTag
            prefs[Keys.SPEAKING_STYLE] = updated.speakingStyle.id
            prefs[Keys.HANDS_FREE_LOOP] = updated.handsFreeLoopEnabled
            prefs[Keys.CHIMES_ENABLED] = updated.chimesEnabled
        }
    }

    suspend fun updateIntelligence(transform: (IntelligencePreferences) -> IntelligencePreferences) {
        context.robocoreDataStore.edit { prefs ->
            val current = IntelligencePreferences(
                mode = IntelligenceMode.entries.find { it.id == prefs[Keys.INTELLIGENCE_MODE] }
                    ?: IntelligenceMode.HYBRID,
                saveConversationHistory = prefs[Keys.SAVE_CONVO] ?: true,
                saveCommandHistory = prefs[Keys.SAVE_COMMANDS] ?: true,
                proactiveSensorsEnabled = prefs[Keys.PROACTIVE_SENSORS] ?: true,
                ambientLightAdaptiveEnabled = prefs[Keys.AMBIENT_LIGHT_ADAPTIVE] ?: true
            )
            val updated = transform(current)
            prefs[Keys.INTELLIGENCE_MODE] = updated.mode.id
            prefs[Keys.SAVE_CONVO] = updated.saveConversationHistory
            prefs[Keys.SAVE_COMMANDS] = updated.saveCommandHistory
            prefs[Keys.PROACTIVE_SENSORS] = updated.proactiveSensorsEnabled
            prefs[Keys.AMBIENT_LIGHT_ADAPTIVE] = updated.ambientLightAdaptiveEnabled
        }
    }

    suspend fun updateCalibration(transform: (CalibrationPreferences) -> CalibrationPreferences) {
        context.robocoreDataStore.edit { prefs ->
            val current = CalibrationPreferences(
                faceOffsetX = prefs[Keys.FACE_OFFSET_X] ?: 0f,
                faceOffsetY = prefs[Keys.FACE_OFFSET_Y] ?: 0f,
                dashboardPaddingDp = prefs[Keys.DASHBOARD_PADDING] ?: 8,
                uiScale = prefs[Keys.UI_SCALE] ?: 1.0f,
                safeMarginDp = prefs[Keys.SAFE_MARGIN] ?: 4
            )
            val updated = transform(current)
            prefs[Keys.FACE_OFFSET_X] = updated.faceOffsetX.coerceIn(-120f, 120f)
            prefs[Keys.FACE_OFFSET_Y] = updated.faceOffsetY.coerceIn(-80f, 80f)
            prefs[Keys.DASHBOARD_PADDING] = updated.dashboardPaddingDp.coerceIn(0, 32)
            prefs[Keys.UI_SCALE] = updated.uiScale.coerceIn(0.8f, 1.2f)
            prefs[Keys.SAFE_MARGIN] = updated.safeMarginDp.coerceIn(0, 48)
        }
    }

    suspend fun resetDisplayDefaults() {
        updateDisplay { DisplayPreferences() }
    }

    suspend fun resetCalibrationDefaults() {
        updateCalibration { CalibrationPreferences() }
    }

    private fun readFace(prefs: Preferences) = FacePreferences(
        eyeStyle = EyeStyle.entries.find { it.id == prefs[Keys.EYE_STYLE] } ?: EyeStyle.SOFT_EXPRESSIVE,
        eyeColorHex = prefs[Keys.EYE_COLOR] ?: 0xFF00E5FF,
        eyeSizeScale = prefs[Keys.EYE_SIZE] ?: 1.0f,
        eyeSpacingScale = prefs[Keys.EYE_SPACING] ?: 1.0f,
        blinkSpeedMultiplier = prefs[Keys.BLINK_SPEED] ?: 1.0f,
        expressionIntensity = prefs[Keys.EXPRESSION_INTENSITY] ?: 1.0f,
        animationsEnabled = prefs[Keys.ANIMATIONS_ENABLED] ?: true,
        eyesClosedManually = prefs[Keys.EYES_CLOSED] ?: false
    )

    private fun readDisplay(prefs: Preferences) = DisplayPreferences(
        polarity = ThemePolarity.entries.find { it.id == prefs[Keys.THEME_POLARITY] } ?: ThemePolarity.DARK,
        accent = ThemeAccent.entries.find { it.id == prefs[Keys.THEME_ACCENT] } ?: ThemeAccent.CYAN,
        studioPalette = StudioPalette.entries.find { it.id == prefs[Keys.STUDIO_PALETTE] } ?: StudioPalette.CYBER_STUDIO,
        chromaticGradientsEnabled = prefs[Keys.CHROMATIC_GRADIENTS] ?: true,
        backgroundStyle = BackgroundStyle.entries.find { it.id == prefs[Keys.BG_STYLE] }
            ?: BackgroundStyle.DEEP_CHARCOAL,
        appBrightness = prefs[Keys.APP_BRIGHTNESS] ?: 0.75f,
        orientation = OrientationPreference.entries.find { it.id == prefs[Keys.ORIENTATION] }
            ?: OrientationPreference.LANDSCAPE,
        fullScreenDefault = prefs[Keys.FULLSCREEN_DEFAULT] ?: false,
        keepScreenAwake = prefs[Keys.KEEP_AWAKE] ?: true,
        defaultProfile = DisplayProfile.entries.find { it.id == prefs[Keys.DEFAULT_PROFILE] }
            ?: DisplayProfile.NORMAL,
        dashboardDensity = DashboardDensity.entries.find { it.id == prefs[Keys.DASHBOARD_DENSITY] }
            ?: DashboardDensity.STANDARD,
        hideDashboardLabels = prefs[Keys.HIDE_LABELS] ?: false
    )
}
