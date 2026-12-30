package com.vaaniai.assistant.data

import android.content.Context
import android.content.SharedPreferences

class AppPrefs(context: Context) {

    private val sp: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var speechLang: String
        get() = sp.getString(KEY_SPEECH_LANG, "hi-IN") ?: "hi-IN"
        set(value) = sp.edit().putString(KEY_SPEECH_LANG, value).apply()

    var speechRate: Float
        get() = sp.getFloat(KEY_SPEECH_RATE, 0.98f)
        set(value) = sp.edit().putFloat(KEY_SPEECH_RATE, value).apply()

    var autoRetranslateOnScroll: Boolean
        get() = sp.getBoolean(KEY_AUTO_RETRANSLATE, true)
        set(value) = sp.edit().putBoolean(KEY_AUTO_RETRANSLATE, value).apply()

    var preferOcrMode: Boolean
        get() = sp.getBoolean(KEY_PREFER_OCR, false)
        set(value) = sp.edit().putBoolean(KEY_PREFER_OCR, value).apply()

    var overlayAlphaPercent: Int
        get() = sp.getInt(KEY_OVERLAY_ALPHA, 92)
        set(value) = sp.edit().putInt(KEY_OVERLAY_ALPHA, value.coerceIn(45, 100)).apply()

    var overlayDarkTheme: Boolean
        get() = sp.getBoolean(KEY_OVERLAY_DARK, true)
        set(value) = sp.edit().putBoolean(KEY_OVERLAY_DARK, value).apply()

    var speakResponses: Boolean
        get() = sp.getBoolean(KEY_SPEAK_RESPONSES, true)
        set(value) = sp.edit().putBoolean(KEY_SPEAK_RESPONSES, value).apply()

    var continuousListen: Boolean
        get() = sp.getBoolean(KEY_CONTINUOUS_LISTEN, false)
        set(value) = sp.edit().putBoolean(KEY_CONTINUOUS_LISTEN, value).apply()

    var startOnBoot: Boolean
        get() = sp.getBoolean(KEY_START_ON_BOOT, false)
        set(value) = sp.edit().putBoolean(KEY_START_ON_BOOT, value).apply()

    var geminiApiKey: String
        get() = sp.getString(KEY_GEMINI_API_KEY, "") ?: ""
        set(value) = sp.edit().putString(KEY_GEMINI_API_KEY, value.trim()).apply()

    var geminiModel: String
        get() = sp.getString(KEY_GEMINI_MODEL, "gemini-2.0-flash") ?: "gemini-2.0-flash"
        set(value) = sp.edit().putString(KEY_GEMINI_MODEL, value.trim().ifEmpty { "gemini-2.0-flash" }).apply()

    var lastBubbleX: Int
        get() = sp.getInt(KEY_BUBBLE_X, -1)
        set(value) = sp.edit().putInt(KEY_BUBBLE_X, value).apply()

    var lastBubbleY: Int
        get() = sp.getInt(KEY_BUBBLE_Y, 320)
        set(value) = sp.edit().putInt(KEY_BUBBLE_Y, value).apply()

    var isSleeping: Boolean
        get() = sp.getBoolean(KEY_SLEEPING, false)
        set(value) = sp.edit().putBoolean(KEY_SLEEPING, value).apply()

    companion object {
        const val PREFS_NAME = "vaani_prefs"
        private const val KEY_SPEECH_LANG = "speech_lang"
        private const val KEY_SPEECH_RATE = "speech_rate"
        private const val KEY_AUTO_RETRANSLATE = "auto_retranslate"
        private const val KEY_PREFER_OCR = "prefer_ocr"
        private const val KEY_OVERLAY_ALPHA = "overlay_alpha"
        private const val KEY_OVERLAY_DARK = "overlay_dark"
        private const val KEY_SPEAK_RESPONSES = "speak_responses"
        private const val KEY_CONTINUOUS_LISTEN = "continuous_listen"
        private const val KEY_START_ON_BOOT = "start_on_boot"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_BUBBLE_X = "bubble_x"
        private const val KEY_BUBBLE_Y = "bubble_y"
        private const val KEY_SLEEPING = "is_sleeping"
    }
}
