package com.example.core

import android.content.Context
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

class VoiceAlertManager(context: Context) {

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _hindiAvailable = MutableStateFlow(false)
    val hindiAvailable: StateFlow<Boolean> = _hindiAvailable.asStateFlow()

    private var tts: TextToSpeech? = null
    private var lastSpokenTimeMs: Long = 0L
    private var lastSpokenLabel: String = ""

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                val hiResult = engine.isLanguageAvailable(Locale("hi", "IN"))
                _hindiAvailable.value = hiResult >= TextToSpeech.LANG_AVAILABLE
                val enResult = engine.setLanguage(Locale("en", "IN"))
                if (enResult == TextToSpeech.LANG_MISSING_DATA || enResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.setLanguage(Locale.US)
                }
                engine.setSpeechRate(0.95f)
                _isReady.value = true
            }
        }
    }

    fun speakDetection(label: String, location: String, languageMode: String, force: Boolean = false) {
        val engine = tts ?: return
        if (!_isReady.value) return

        val now = System.currentTimeMillis()
        if (!force && label == lastSpokenLabel && (now - lastSpokenTimeMs) < COOLDOWN_MS) {
            return
        }
        lastSpokenTimeMs = now
        lastSpokenLabel = label

        val englishMsg = buildEnglishAlert(label, location)
        val hindiMsg = buildHindiAlert(label, location)

        when (languageMode) {
            "HI" -> speakWithLocale(engine, hindiMsg, Locale("hi", "IN"), TextToSpeech.QUEUE_FLUSH)
            "EN" -> speakWithLocale(engine, englishMsg, Locale("en", "IN"), TextToSpeech.QUEUE_FLUSH)
            else -> {
                // BOTH: Hindi first for local clarity, followed by English
                speakWithLocale(engine, hindiMsg, Locale("hi", "IN"), TextToSpeech.QUEUE_FLUSH)
                speakWithLocale(engine, englishMsg, Locale("en", "IN"), TextToSpeech.QUEUE_ADD)
            }
        }
    }

    private fun speakWithLocale(
        engine: TextToSpeech,
        message: String,
        preferredLocale: Locale,
        queueMode: Int
    ) {
        val availability = engine.isLanguageAvailable(preferredLocale)
        if (availability >= TextToSpeech.LANG_AVAILABLE) {
            engine.language = preferredLocale
        } else {
            engine.language = Locale.US
        }
        engine.speak(message, queueMode, null, "pw_${System.nanoTime()}")
    }

    fun buildEnglishAlert(label: String, location: String): String {
        val loc = location.ifBlank { "parking zone" }
        return when (label.uppercase()) {
            "VEHICLE" -> "Alert. Vehicle detected at $loc."
            "PERSON" -> "Alert. Person detected at $loc."
            "ANIMAL" -> "Alert. Animal detected at $loc."
            else -> "Alert. Motion detected at $loc."
        }
    }

    fun buildHindiAlert(label: String, location: String): String {
        val loc = location.ifBlank { "पार्किंग क्षेत्र" }
        return when (label.uppercase()) {
            "VEHICLE" -> "सावधान! $loc में वाहन देखा गया है।"
            "PERSON" -> "सावधान! $loc में व्यक्ति देखा गया है।"
            "ANIMAL" -> "सावधान! $loc में जानवर देखा गया है।"
            else -> "सावधान! $loc में गतिविधि हुई है।"
        }
    }

    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        _isReady.value = false
    }

    companion object {
        private const val COOLDOWN_MS = 6500L
    }
}
