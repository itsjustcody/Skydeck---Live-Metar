package com.example.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.model.VoicePlaybackState
import com.example.model.VoiceSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.UUID

class VoiceBriefingSpeaker(context: Context) {
    private val _state = MutableStateFlow(VoicePlaybackState())
    val state: StateFlow<VoicePlaybackState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private var pendingUtterance: Triple<String, VoiceSource, Float>? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts
                val langResult = engine?.setLanguage(Locale.US)
                if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine?.setLanguage(Locale.getDefault())
                }
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _state.update { it.copy(isSpeaking = true, errorMessage = null) }
                    }

                    override fun onDone(utteranceId: String?) {
                        _state.update { it.copy(isSpeaking = false, activeSource = VoiceSource.NONE) }
                    }

                    @Deprecated("Deprecated in Android API")
                    override fun onError(utteranceId: String?) {
                        _state.update {
                            it.copy(
                                isSpeaking = false,
                                activeSource = VoiceSource.NONE,
                                errorMessage = "Unable to play voice briefing on this device.",
                            )
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _state.update {
                            it.copy(
                                isSpeaking = false,
                                activeSource = VoiceSource.NONE,
                                errorMessage = "Voice playback error (code $errorCode).",
                            )
                        }
                    }
                })
                isInitialized = true
                _state.update { it.copy(isReady = true, errorMessage = null) }
                pendingUtterance?.let { (text, source, rate) ->
                    pendingUtterance = null
                    speakInternal(text, source, rate)
                }
            } else {
                isInitialized = false
                _state.update {
                    it.copy(
                        isReady = false,
                        isSpeaking = false,
                        activeSource = VoiceSource.NONE,
                        errorMessage = "Device text-to-speech engine is unavailable.",
                    )
                }
            }
        }
    }

    fun speak(text: String, source: VoiceSource, speechRate: Float) {
        if (text.isBlank()) return
        if (!isInitialized) {
            if (_state.value.errorMessage != null) return
            pendingUtterance = Triple(text, source, speechRate)
            return
        }
        speakInternal(text, source, speechRate)
    }

    private fun speakInternal(text: String, source: VoiceSource, speechRate: Float) {
        val engine = tts ?: return
        engine.stop()
        engine.setSpeechRate(speechRate.coerceIn(0.75f, 1.35f))
        _state.update { it.copy(isSpeaking = true, activeSource = source, errorMessage = null) }
        val utteranceId = "skydeck_${UUID.randomUUID()}"
        val res = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (res == TextToSpeech.ERROR) {
            _state.update {
                it.copy(
                    isSpeaking = false,
                    activeSource = VoiceSource.NONE,
                    errorMessage = "Unable to start voice briefing.",
                )
            }
        }
    }

    fun stop() {
        pendingUtterance = null
        tts?.stop()
        _state.update { it.copy(isSpeaking = false, activeSource = VoiceSource.NONE) }
    }

    fun shutdown() {
        pendingUtterance = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        isInitialized = false
    }
}
