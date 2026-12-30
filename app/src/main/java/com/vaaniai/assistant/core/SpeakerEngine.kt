package com.vaaniai.assistant.core

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.vaaniai.assistant.VaaniApp
import java.util.Locale
import java.util.UUID

class SpeakerEngine(
    context: Context,
    private val onDone: (() -> Unit)? = null
) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var ready = false
    private var pendingText: String? = null

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val engine = tts ?: return
            val hindi = Locale("hi", "IN")
            val res = engine.setLanguage(hindi)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale("en", "IN"))
            } else {
                // Prefer best local Hindi voice if present
                engine.voices?.firstOrNull {
                    it.locale.language == "hi" && !it.isNetworkConnectionRequired
                }?.let { engine.voice = it }
            }
            engine.setSpeechRate(VaaniApp.instance.prefs.speechRate)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    onDone?.invoke()
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    onDone?.invoke()
                }
            })
            ready = true
            pendingText?.let {
                pendingText = null
                speak(it)
            }
        }
    }

    fun speak(text: String, force: Boolean = false) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (!force && !VaaniApp.instance.prefs.speakResponses) return
        if (!ready) {
            pendingText = clean
            return
        }
        val engine = tts ?: return
        engine.setSpeechRate(VaaniApp.instance.prefs.speechRate)
        engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
    }

    fun stop() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    fun release() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        ready = false
    }
}
