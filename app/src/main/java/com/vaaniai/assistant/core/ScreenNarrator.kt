package com.vaaniai.assistant.core

import com.vaaniai.assistant.data.ScreenSnapshot

object ScreenNarrator {

    /**
     * Explains what app is open and what is written/happening on the screen in natural Hindi.
     * Uses optional Gemini AI when configured; otherwise creates a smart structured offline summary.
     */
    suspend fun explainScreen(snapshot: ScreenSnapshot): String {
        if (snapshot.blocks.isEmpty()) {
            return "अभी ${snapshot.appLabel} खुला है, लेकिन स्क्रीन पर पढ़ने लायक शब्द नहीं मिले। फोटो या गेम के लिए OCR अनुवाद चलाएं।"
        }

        val translatedBlocks = TranslatorEngine.translateBlocks(snapshot.blocks.take(35))
        val joinedContext = buildString {
            appendLine("ऐप: ${snapshot.appLabel}")
            translatedBlocks.forEach {
                val tag = when {
                    it.isHeading -> "[शीर्षक]"
                    it.isButton -> "[बटन]"
                    it.isEditable -> "[लिखने की जगह]"
                    else -> ""
                }
                appendLine("$tag ${it.originalText} -> ${it.translatedText}".trim())
            }
        }

        if (AiBrainClient.isConfigured()) {
            val aiSummary = AiBrainClient.askHindi(
                prompt = "सरल हिंदी में बताओ कि इस स्क्रीन पर क्या लिखा है और क्या चल रहा है, और मुख्य बटन क्या हैं।",
                screenContext = joinedContext.take(3500)
            )
            if (!aiSummary.isNullOrBlank()) return aiSummary
        }

        val headings = translatedBlocks.filter { it.isHeading }.map { it.translatedText }.distinct().take(2)
        val mainLines = translatedBlocks
            .filter { !it.isButton && !it.isHeading && it.translatedText.length >= 4 }
            .map { it.translatedText }
            .distinct()
            .take(5)
        val buttons = translatedBlocks
            .filter { it.isButton && it.translatedText.length in 2..22 }
            .map { it.translatedText }
            .distinct()
            .take(4)

        return buildString {
            append("अभी ${snapshot.appLabel} खुला है। ")
            if (headings.isNotEmpty()) {
                append("ऊपर लिखा है: ${headings.joinToString(", ")}। ")
            }
            if (mainLines.isNotEmpty()) {
                append("स्क्रीन पर मुख्य जानकारी है: ${mainLines.joinToString("। ")}। ")
            }
            if (buttons.isNotEmpty()) {
                append("यहाँ बटन हैं: ${buttons.joinToString(", ")}।")
            }
        }.trim()
    }

    suspend fun readRawTranslated(snapshot: ScreenSnapshot): String {
        if (snapshot.blocks.isEmpty()) {
            return "स्क्रीन पर कोई शब्द नहीं मिला।"
        }
        val translated = TranslatorEngine.translateBlocks(snapshot.blocks.take(20))
        return translated
            .map { it.translatedText.trim() }
            .filter { it.length >= 2 }
            .distinct()
            .joinToString("। ")
            .take(650)
    }
}
