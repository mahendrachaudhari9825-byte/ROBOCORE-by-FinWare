package com.example.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.model.SpeechOutputState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "TtsEngine"

enum class TtsInitStatus(val label: String) {
    INITIALIZING("Initializing"),
    READY("Ready"),
    UNAVAILABLE("Unavailable"),
    ERROR("Error")
}

class TtsEngine(private val context: Context) {

    private var tts: TextToSpeech? = null
    private var lastSpokenText: String = ""

    private val _initStatus = MutableStateFlow(TtsInitStatus.INITIALIZING)
    val initStatus: StateFlow<TtsInitStatus> = _initStatus.asStateFlow()

    private val _speechState = MutableStateFlow(SpeechOutputState.IDLE)
    val speechState: StateFlow<SpeechOutputState> = _speechState.asStateFlow()

    private val _statusDetail = MutableStateFlow("Starting Text-to-Speech engine...")
    val statusDetail: StateFlow<String> = _statusDetail.asStateFlow()

    private val _utteranceCompletedFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val utteranceCompletedFlow: SharedFlow<Unit> = _utteranceCompletedFlow.asSharedFlow()

    private var currentRate: Float = 1.0f
    private var currentPitch: Float = 1.0f
    private var currentLanguageTag: String = "en-US"
    private var voiceMuted: Boolean = false

    fun initialize() {
        if (tts != null) return
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts
                    if (engine != null) {
                        configureListener(engine)
                        applyLanguage(currentLanguageTag)
                        engine.setSpeechRate(currentRate)
                        engine.setPitch(currentPitch)
                        _initStatus.value = TtsInitStatus.READY
                        _statusDetail.value = "TTS Ready (${currentLanguageTag})"
                    }
                } else {
                    _initStatus.value = TtsInitStatus.UNAVAILABLE
                    _speechState.value = SpeechOutputState.UNAVAILABLE
                    _statusDetail.value = "Android TTS initialization failed (code $status)."
                    Log.e(TAG, "TTS init failed with code $status")
                }
            }
        } catch (e: Exception) {
            _initStatus.value = TtsInitStatus.ERROR
            _speechState.value = SpeechOutputState.UNAVAILABLE
            _statusDetail.value = e.localizedMessage ?: "TTS service unavailable"
            Log.e(TAG, "TTS creation error", e)
        }
    }

    private fun configureListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _speechState.value = SpeechOutputState.SPEAKING
            }

            override fun onDone(utteranceId: String?) {
                _speechState.value = if (voiceMuted) SpeechOutputState.MUTED else SpeechOutputState.IDLE
                _utteranceCompletedFlow.tryEmit(Unit)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _speechState.value = if (voiceMuted) SpeechOutputState.MUTED else SpeechOutputState.IDLE
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                _speechState.value = if (voiceMuted) SpeechOutputState.MUTED else SpeechOutputState.IDLE
                Log.e(TAG, "TTS utterance error code: $errorCode")
            }
        })
    }

    fun updateSettings(rate: Float, pitch: Float, languageTag: String, muted: Boolean) {
        currentRate = rate.coerceIn(0.5f, 1.8f)
        currentPitch = pitch.coerceIn(0.6f, 1.6f)
        voiceMuted = muted
        tts?.setSpeechRate(currentRate)
        tts?.setPitch(currentPitch)
        if (currentLanguageTag != languageTag) {
            currentLanguageTag = languageTag
            applyLanguage(languageTag)
        }
        if (muted) {
            stop()
            _speechState.value = SpeechOutputState.MUTED
        } else if (_initStatus.value == TtsInitStatus.READY && _speechState.value == SpeechOutputState.MUTED) {
            _speechState.value = SpeechOutputState.IDLE
        }
    }

    private fun applyLanguage(languageTag: String) {
        val engine = tts ?: return
        val locale = Locale.forLanguageTag(languageTag)
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
            _statusDetail.value = "Language $languageTag unsupported on device; using en-US"
        } else {
            _statusDetail.value = "TTS Ready (${locale.toLanguageTag()})"
        }
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        lastSpokenText = text
        if (voiceMuted || _initStatus.value != TtsInitStatus.READY) {
            return
        }
        val engine = tts ?: return
        val utteranceId = UUID.randomUUID().toString()
        val params = Bundle()
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
    }

    fun repeatLast(): Boolean {
        if (lastSpokenText.isBlank()) return false
        speak(lastSpokenText)
        return true
    }

    fun stop() {
        tts?.stop()
        _speechState.value = when {
            _initStatus.value != TtsInitStatus.READY -> SpeechOutputState.UNAVAILABLE
            voiceMuted -> SpeechOutputState.MUTED
            else -> SpeechOutputState.IDLE
        }
    }

    fun shutdown() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
    }
}
