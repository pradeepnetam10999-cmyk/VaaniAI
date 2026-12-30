package com.vaaniai.assistant.core

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.vaaniai.assistant.data.ScreenTextBlock
import com.vaaniai.assistant.data.TranslationCache
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

object TranslatorEngine {

    private val translators = ConcurrentHashMap<String, Translator>()
    private val langIdentifier by lazy { LanguageIdentification.getClient() }
    private val modelManager by lazy { RemoteModelManager.getInstance() }

    // Instant offline dictionary for common Android UI words so overlays feel responsive immediately
    private val quickUiDict = mapOf(
        "send" to "भेजें",
        "search" to "खोजें",
        "search..." to "खोजें...",
        "cancel" to "रद्द करें",
        "ok" to "ठीक है",
        "okay" to "ठीक है",
        "done" to "हो गया",
        "next" to "आगे",
        "back" to "पीछे",
        "home" to "होम",
        "skip" to "छोड़ें",
        "save" to "सहेजें",
        "delete" to "हटाएं",
        "remove" to "हटाएं",
        "edit" to "संपादित करें",
        "copy" to "कॉपी करें",
        "paste" to "पेस्ट करें",
        "share" to "शेयर करें",
        "download" to "डाउनलोड करें",
        "upload" to "अपलोड करें",
        "settings" to "सेटिंग्स",
        "notifications" to "सूचनाएं",
        "notification" to "सूचना",
        "messages" to "संदेश",
        "message" to "संदेश",
        "reply" to "जवाब दें",
        "call" to "कॉल करें",
        "video call" to "वीडियो कॉल",
        "like" to "पसंद",
        "comment" to "टिप्पणी",
        "follow" to "फ़ॉलो करें",
        "following" to "फ़ॉलो कर रहे हैं",
        "subscribe" to "सब्सक्राइब करें",
        "subscribed" to "सब्सक्राइब्ड",
        "login" to "लॉग इन करें",
        "log in" to "लॉग इन करें",
        "sign in" to "साइन इन करें",
        "sign up" to "साइन अप करें",
        "logout" to "लॉग आउट",
        "password" to "पासवर्ड",
        "email" to "ईमेल",
        "open" to "खोलें",
        "close" to "बंद करें",
        "allow" to "अनुमति दें",
        "deny" to "मना करें",
        "accept" to "स्वीकार करें",
        "decline" to "अस्वीकार करें",
        "retry" to "पुनः प्रयास करें",
        "try again" to "फिर से कोशिश करें",
        "loading" to "लोड हो रहा है",
        "loading..." to "लोड हो रहा है...",
        "profile" to "प्रोफ़ाइल",
        "account" to "खाता",
        "privacy" to "गोपनीयता",
        "security" to "सुरक्षा",
        "language" to "भाषा",
        "display" to "डिस्प्ले",
        "sound" to "ध्वनि",
        "battery" to "बैटरी",
        "storage" to "स्टोरेज",
        "network" to "नेटवर्क",
        "wi-fi" to "वाई-फाई",
        "bluetooth" to "ब्लूटूथ",
        "update" to "अपडेट करें",
        "install" to "इंस्टॉल करें",
        "uninstall" to "हटाएं",
        "play" to "चलाएं",
        "pause" to "रोकें",
        "stop" to "रोकें",
        "more" to "और देखें",
        "see more" to "और देखें",
        "read more" to "आगे पढ़ें",
        "view all" to "सभी देखें",
        "today" to "आज",
        "yesterday" to "कल",
        "now" to "अभी",
        "help" to "मदद",
        "about" to "जानकारी",
        "menu" to "मेन्यू",
        "filter" to "फ़िल्टर",
        "sort" to "क्रमबद्ध करें",
        "buy now" to "अभी खरीदें",
        "add to cart" to "कार्ट में जोड़ें",
        "free" to "मुफ़्त",
        "new" to "नया",
        "continue" to "जारी रखें",
        "submit" to "जमा करें",
        "confirm" to "पुष्टि करें",
        "refresh" to "ताज़ा करें",
        "type a message" to "संदेश लिखें",
        "write a comment" to "टिप्पणी लिखें",
        "add a comment..." to "टिप्पणी जोड़ें...",
        "what's on your mind?" to "आपके मन में क्या है?"
    )

    @Volatile
    private var hindiModelReady: Boolean = false

    fun isAlreadyHindi(text: String): Boolean {
        val letters = text.filter { it.isLetter() }
        if (letters.isEmpty()) return true
        val devanagariCount = letters.count { it in '\u0900'..'\u097F' }
        return devanagariCount.toFloat() / letters.length >= 0.45f
    }

    suspend fun isHindiModelDownloaded(): Boolean = suspendCancellableCoroutine { cont ->
        val hiModel = TranslateRemoteModel.Builder(TranslateLanguage.HINDI).build()
        modelManager.isModelDownloaded(hiModel)
            .addOnSuccessListener { ready ->
                hindiModelReady = ready
                if (cont.isActive) cont.resume(ready)
            }
            .addOnFailureListener {
                if (cont.isActive) cont.resume(false)
            }
    }

    suspend fun ensureEnglishToHindiModel(requireWifi: Boolean = false): Boolean =
        suspendCancellableCoroutine { cont ->
            val translator = getTranslator(TranslateLanguage.ENGLISH)
            val conditions = DownloadConditions.Builder().apply {
                if (requireWifi) requireWifi()
            }.build()
            translator.downloadModelIfNeeded(conditions)
                .addOnSuccessListener {
                    hindiModelReady = true
                    if (cont.isActive) cont.resume(true)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(false)
                }
        }

    suspend fun translateToHindi(input: String): String {
        val clean = input.trim()
        if (clean.length < 2) return clean
        if (isAlreadyHindi(clean)) return clean
        // Skip pure numbers, timestamps, URLs
        if (clean.matches(Regex("^[0-9:+\\-.,/%₹$€\\s]+$"))) return clean

        TranslationCache.get(clean)?.let { return it }

        val dictHit = quickUiDict[clean.lowercase()]
        if (dictHit != null) {
            TranslationCache.put(clean, dictHit)
            return dictHit
        }

        val sourceLang = detectLanguageOrDefault(clean)
        if (sourceLang == TranslateLanguage.HINDI) return clean

        val translator = getTranslator(sourceLang)
        val mlResult = if (hindiModelReady || sourceLang == TranslateLanguage.ENGLISH) {
            translateWithMlKit(translator, clean)
        } else {
            null
        }

        val finalText = when {
            !mlResult.isNullOrBlank() && mlResult != clean -> mlResult
            else -> wordByWordFallback(clean)
        }

        if (finalText != clean) {
            TranslationCache.put(clean, finalText)
        }
        return finalText
    }

    suspend fun translateBlocks(blocks: List<ScreenTextBlock>): List<ScreenTextBlock> {
        return blocks.map { block ->
            if (isAlreadyHindi(block.originalText)) {
                block.copy(translatedText = block.originalText)
            } else {
                val translated = translateToHindi(block.originalText)
                block.copy(translatedText = translated)
            }
        }
    }

    private fun getTranslator(sourceLang: String): Translator {
        return translators.getOrPut(sourceLang) {
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(sourceLang)
                .setTargetLanguage(TranslateLanguage.HINDI)
                .build()
            Translation.getClient(options)
        }
    }

    private suspend fun detectLanguageOrDefault(text: String): String =
        suspendCancellableCoroutine { cont ->
            langIdentifier.identifyLanguage(text.take(160))
                .addOnSuccessListener { langCode ->
                    val mapped = if (langCode == "und") {
                        TranslateLanguage.ENGLISH
                    } else {
                        TranslateLanguage.fromLanguageTag(langCode) ?: TranslateLanguage.ENGLISH
                    }
                    if (cont.isActive) cont.resume(mapped)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(TranslateLanguage.ENGLISH)
                }
        }

    private suspend fun translateWithMlKit(translator: Translator, text: String): String? =
        suspendCancellableCoroutine { cont ->
            translator.translate(text)
                .addOnSuccessListener { result ->
                    hindiModelReady = true
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }

    private fun wordByWordFallback(text: String): String {
        val exact = quickUiDict[text.lowercase().trimEnd('.', '!', '?')]
        if (exact != null) return exact
        return text
    }

    fun release() {
        translators.values.forEach { it.close() }
        translators.clear()
        langIdentifier.close()
    }
}
