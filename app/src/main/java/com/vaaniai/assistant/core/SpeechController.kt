package com.vaaniai.assistant.core

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.vaaniai.assistant.VaaniApp

class SpeechController(
    private val context: Context,
    private val onStateChanged: (Boolean) -> Unit,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var isListening = false

    fun startListening(languageTag: String = VaaniApp.instance.prefs.speechLang) {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onError("इस फोन में स्पीच रिकॉग्निशन उपलब्ध नहीं है।")
                return@post
            }
            stopInternal()
            try {
                recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(listener)
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                isListening = true
                onStateChanged(true)
                recognizer?.startListening(intent)
            } catch (_: Exception) {
                isListening = false
                onStateChanged(false)
                onError("माइक शुरू नहीं हो सका। माइक्रोफ़ोन अनुमति जांचें।")
            }
        }
    }

    fun stopListening() {
        mainHandler.post { stopInternal() }
    }

    private fun stopInternal() {
        isListening = false
        onStateChanged(false)
        try {
            recognizer?.stopListening()
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
    }

    fun release() {
        mainHandler.post { stopInternal() }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            onStateChanged(true)
        }

        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            onStateChanged(false)
        }

        override fun onError(error: Int) {
            isListening = false
            onStateChanged(false)
            val msg = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "ऑडियो रिकॉर्ड करने में समस्या हुई।"
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "माइक्रोफ़ोन अनुमति नहीं मिली।"
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    "इंटरनेट या वॉइस सेवा उपलब्ध नहीं है।"
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    "कुछ सुनाई नहीं दिया, फिर से बोलें।"
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "माइक व्यस्त है, कृपया एक सेकंड बाद बोलें।"
                else -> "आवाज़ समझने में दिक्कत हुई।"
            }
            onError(msg)
        }

        override fun onResults(results: Bundle?) {
            isListening = false
            onStateChanged(false)
            val spoken = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotEmpty()) {
                onFinalResult(spoken)
            } else {
                onError("आवाज़ साफ सुनाई नहीं दी।")
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty()) {
                onPartialResult(partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
