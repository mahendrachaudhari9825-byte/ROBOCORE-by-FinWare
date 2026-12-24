package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.example.model.ListeningState
import com.example.model.RobocoreError
import com.example.model.SpeechRecognitionResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "VoiceInputEngine"

class VoiceInputEngine(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null

    private val _listeningState = MutableStateFlow(ListeningState.IDLE)
    val listeningState: StateFlow<ListeningState> = _listeningState.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _isAvailable = MutableStateFlow(isRecognitionSupported())
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private fun isRecognitionSupported(): Boolean = try {
        SpeechRecognizer.isRecognitionAvailable(context)
    } catch (_: Exception) {
        false
    }

    fun checkAvailability(): Boolean {
        val available = isRecognitionSupported()
        _isAvailable.value = available
        return available
    }

    fun startListening(
        languageTag: String,
        onResult: (SpeechRecognitionResult) -> Unit,
        onError: (RobocoreError) -> Unit
    ) {
        if (!checkAvailability()) {
            _listeningState.value = ListeningState.UNAVAILABLE
            onError(RobocoreError.SpeechRecognitionUnavailable)
            return
        }

        stopListening()
        try {
            val instance = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = instance
            instance.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _listeningState.value = ListeningState.LISTENING
                    _partialText.value = ""
                }

                override fun onBeginningOfSpeech() {
                    _listeningState.value = ListeningState.LISTENING
                }

                override fun onRmsChanged(rmsdB: Float) {
                    // Android SpeechRecognizer typically reports -2 dB (silence) to +10 dB (loud)
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    _audioLevel.value = normalized
                }
                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _audioLevel.value = 0f
                    _listeningState.value = ListeningState.PROCESSING
                }

                override fun onError(error: Int) {
                    _audioLevel.value = 0f
                    _listeningState.value = ListeningState.IDLE
                    val mapped = when (error) {
                        SpeechRecognizer.ERROR_AUDIO ->
                            RobocoreError.SpeechRecognitionTimeout("Audio recording error.")
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                            RobocoreError.MicrophonePermissionDenied
                        SpeechRecognizer.ERROR_NO_MATCH ->
                            RobocoreError.SpeechRecognitionTimeout("No matching speech detected.")
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                            RobocoreError.SpeechRecognitionTimeout("Speech input timed out.")
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                            RobocoreError.SpeechRecognitionTimeout("Speech engine is busy.")
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            RobocoreError.SpeechRecognitionTimeout("Recognition network unavailable; use manual input or offline voice pack.")
                        else ->
                            RobocoreError.SpeechRecognitionTimeout("Recognition error code $error.")
                    }
                    onError(mapped)
                }

                override fun onResults(results: Bundle?) {
                    _audioLevel.value = 0f
                    _listeningState.value = ListeningState.IDLE
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val scores = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                    val bestText = matches?.firstOrNull().orEmpty().trim()
                    val confidence = scores?.firstOrNull()?.takeIf { it >= 0f } ?: 0.85f
                    _partialText.value = bestText
                    if (bestText.isBlank()) {
                        onError(RobocoreError.SpeechRecognitionTimeout("No words recognized."))
                    } else {
                        onResult(
                            SpeechRecognitionResult(
                                transcript = bestText,
                                confidence = confidence,
                                isFinal = true
                            )
                        )
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull().orEmpty()
                    if (partial.isNotBlank()) {
                        _partialText.value = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            _listeningState.value = ListeningState.LISTENING
            instance.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start SpeechRecognizer", e)
            _listeningState.value = ListeningState.UNAVAILABLE
            onError(RobocoreError.SpeechRecognitionUnavailable)
        }
    }

    fun stopListening() {
        try {
            recognizer?.stopListening()
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
        _audioLevel.value = 0f
        if (_listeningState.value == ListeningState.LISTENING || _listeningState.value == ListeningState.PROCESSING) {
            _listeningState.value = ListeningState.IDLE
        }
    }
}
