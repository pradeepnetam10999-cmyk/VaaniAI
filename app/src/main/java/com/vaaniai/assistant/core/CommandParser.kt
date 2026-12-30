package com.vaaniai.assistant.core

import com.vaaniai.assistant.data.AssistantCommand

object CommandParser {

    fun parse(rawInput: String): AssistantCommand {
        val text = rawInput.trim()
        val lower = text.lowercase()

        if (lower.isEmpty()) return AssistantCommand.Help

        // 1. Sleep / Wake controls
        if (matchesAny(lower, "सो जाओ", "सो जा", "चुप हो जाओ", "रुक जाओ", "स्लीप मोड", "बंद हो जाओ", "go to sleep", "sleep mode")) {
            return AssistantCommand.SleepMode
        }
        if (matchesAny(lower, "जाग जाओ", "उठ जाओ", "वेक अप", "शुरू हो जाओ", "wake up", "activate")) {
            return AssistantCommand.WakeMode
        }

        // 2. Stop speaking
        if (matchesAny(lower, "चुप रहो", "बोलना बंद करो", "चुप", "स्टॉप", "stop speaking", "quiet", "shut up", "silence")) {
            return AssistantCommand.StopSpeaking
        }

        // 3. Hide translation overlay
        if (matchesAny(
                lower,
                "ओवरले हटाओ", "ओवरले बंद", "अनुवाद हटाओ", "ट्रांसलेशन हटाओ", "ट्रांसलेशन बंद",
                "हिंदी हटाओ", "स्क्रीन साफ करो", "hide overlay", "remove overlay", "clear translation", "stop translation"
            )
        ) {
            return AssistantCommand.HideOverlay
        }

        // 4. OCR translation (for images, games, memes)
        if (matchesAny(
                lower,
                "फोटो अनुवाद", "इमेज अनुवाद", "ओसीआर अनुवाद", "स्क्रीनशॉट अनुवाद",
                "ocr translate", "image translate", "scan screen", "deep translate"
            )
        ) {
            return AssistantCommand.TranslateScreenOcr
        }

        // 5. Explain what is happening on screen & speak Hindi
        if (matchesAny(
                lower,
                "स्क्रीन पर क्या चल रहा है", "स्क्रीन में क्या चल रहा है", "स्क्रीन पर क्या लिखा है",
                "स्क्रीन में क्या लिखा है", "बोलकर बताओ", "बोलकर समझाओ", "समझाओ",
                "क्या लिखा है", "क्या चल रहा है", "स्क्रीन बताओ", "स्क्रीन पढ़ो",
                "explain screen", "what is on screen", "what's on screen", "describe screen", "read screen"
            )
        ) {
            return if (lower.contains("पढ़ो") && !lower.contains("समझा") && !lower.contains("चल रहा")) {
                AssistantCommand.ReadScreenAloud
            } else {
                AssistantCommand.ReadAndExplainScreen
            }
        }

        // 6. On-screen in-place Hindi translation overlay
        if (matchesAny(
                lower,
                "स्क्रीन अनुवाद", "स्क्रीन ट्रांसलेट", "अनुवाद करो", "ट्रांसलेट करो",
                "हिंदी में अनुवाद", "हिंदी में बदलो", "हिंदी में लिखो स्क्रीन", "ऊपर हिंदी लिखो",
                "ऑन स्क्रीन ट्रांसलेशन", "स्क्रीन को हिंदी", "translate screen", "translate this",
                "translate to hindi", "hindi translate", "overlay translate"
            )
        ) {
            return AssistantCommand.TranslateScreenOverlay
        }

        // 7. Type and send
        val typeAndSendPrefix = listOf("लिखकर भेजो", "लिख कर भेजो", "टाइप करके भेजो", "type and send", "write and send", "send message")
        for (p in typeAndSendPrefix) {
            if (lower.startsWith(p)) {
                val content = text.substring(p.length).trim()
                if (content.isNotEmpty()) return AssistantCommand.TypeText(content, sendAfter = true)
            }
        }

        // 8. Type text inside active app
        val typePrefixes = listOf("लिखो", "टाइप करो", "यहाँ लिखो", "यहां लिखो", "ऐप में लिखो", "type ", "write ")
        for (p in typePrefixes) {
            if (lower.startsWith(p)) {
                val content = text.substring(p.length).trim()
                if (content.isNotEmpty()) return AssistantCommand.TypeText(content, sendAfter = false)
            }
        }
        val typeSuffixes = listOf("लिखो", "टाइप करो", "लिख दो", "टाइप कर दो")
        for (s in typeSuffixes) {
            if (lower.endsWith(s) && lower.length > s.length + 1) {
                val content = text.substring(0, text.length - s.length).trim()
                if (content.isNotEmpty()) return AssistantCommand.TypeText(content, sendAfter = false)
            }
        }

        // 9. Tap / click visible text
        val tapPrefixes = listOf("दबाओ", "टैप करो", "क्लिक करो", "tap ", "click ", "press ")
        for (p in tapPrefixes) {
            if (lower.startsWith(p)) {
                val target = text.substring(p.length).trim()
                if (target.isNotEmpty()) return AssistantCommand.TapText(target)
            }
        }
        val tapSuffixes = listOf("पर टैप करो", "पर क्लिक करो", "को दबाओ", "दबाओ", "टैप करो", "क्लिक करो")
        for (s in tapSuffixes) {
            if (lower.endsWith(s) && lower.length > s.length + 1) {
                val target = text.substring(0, text.length - s.length).trim()
                if (target.isNotEmpty()) return AssistantCommand.TapText(target)
            }
        }

        // 10. Open app
        val openPrefixes = listOf("खोलो", "ओपन करो", "ओपन", "चलाओ", "open ", "launch ", "start ")
        for (p in openPrefixes) {
            if (lower.startsWith(p)) {
                val app = cleanAppQuery(text.substring(p.length))
                if (app.isNotEmpty()) return AssistantCommand.OpenApp(app)
            }
        }
        val openSuffixes = listOf("ऐप खोलो", "अप खोलो", "खोलो", "खोल दो", "ओपन करो", "चलाओ", "app kholo", "kholo", "open karo", "open")
        for (s in openSuffixes) {
            if (lower.endsWith(s) && lower.length > s.length + 1) {
                val app = cleanAppQuery(text.substring(0, text.length - s.length))
                if (app.isNotEmpty()) return AssistantCommand.OpenApp(app)
            }
        }

        // 11. Web search
        val searchPrefixes = listOf("सर्च करो", "खोजो", "गूगल करो", "search for ", "search ", "google ")
        for (p in searchPrefixes) {
            if (lower.startsWith(p)) {
                val q = text.substring(p.length).trim()
                if (q.isNotEmpty()) return AssistantCommand.WebSearch(q)
            }
        }
        if (lower.endsWith("सर्च करो") || lower.endsWith("खोजो")) {
            val q = text.replace(Regex("(सर्च करो|खोजो)$"), "").trim()
            if (q.isNotEmpty()) return AssistantCommand.WebSearch(q)
        }

        // 12. Navigation gestures
        if (matchesAny(lower, "नीचे जाओ", "नीचे स्क्रॉल", "स्क्रॉल डाउन", "scroll down", "niche jao")) {
            return AssistantCommand.ScrollDown
        }
        if (matchesAny(lower, "ऊपर जाओ", "ऊपर स्क्रॉल", "स्क्रॉल अप", "scroll up", "upar jao")) {
            return AssistantCommand.ScrollUp
        }
        if (matchesAny(lower, "पीछे जाओ", "बैक जाओ", "वापस जाओ", "go back", "back")) {
            return AssistantCommand.GoBack
        }
        if (matchesAny(lower, "होम स्क्रीन", "होम पर जाओ", "होम जाओ", "go home", "home screen")) {
            return AssistantCommand.GoHome
        }
        if (matchesAny(lower, "रीसेंट ऐप्स", "हाल के ऐप", "recents", "recent apps")) {
            return AssistantCommand.OpenRecents
        }
        if (matchesAny(lower, "नोटिफिकेशन", "नोटिफिकेशन दिखाओ", "notifications")) {
            return AssistantCommand.OpenNotifications
        }

        // 13. Flashlight
        if (matchesAny(lower, "टॉर्च चालू", "फ्लैशलाइट चालू", "लाइट चालू", "torch on", "flashlight on")) {
            return AssistantCommand.ToggleFlashlight(true)
        }
        if (matchesAny(lower, "टॉर्च बंद", "फ्लैशलाइट बंद", "लाइट बंद", "torch off", "flashlight off")) {
            return AssistantCommand.ToggleFlashlight(false)
        }

        // 14. Time & Date
        if (matchesAny(lower, "कितने बजे", "समय क्या", "टाइम क्या", "आज की तारीख", "आज क्या दिन", "what time", "time now", "today date")) {
            return AssistantCommand.TellTimeDate
        }

        // 15. Simple Calculator expression
        val normalizedMath = lower
            .replace("जोड़", "+").replace("प्लस", "+").replace("plus", "+")
            .replace("घटा", "-").replace("माइनस", "-").replace("minus", "-")
            .replace("गुणा", "*").replace("x", "*").replace("×", "*").replace("multiply", "*")
            .replace("भाग", "/").replace("÷", "/").replace("divided by", "/")
            .replace(Regex("[^0-9.+\\-*/()]"), "")
        if (normalizedMath.matches(Regex(".*\\d+.*[+\\-*/].*\\d+.*"))) {
            return AssistantCommand.Calculate(normalizedMath)
        }

        // 16. Help
        if (matchesAny(lower, "मदद", "क्या कर सकते हो", "कमांड", "help")) {
            return AssistantCommand.Help
        }

        // 17. Fallback: Think & Reply (local smart response or Gemini AI)
        return AssistantCommand.ThinkAndReply(text)
    }

    private fun cleanAppQuery(raw: String): String {
        return raw.trim()
            .removeSuffix("ऐप").removeSuffix("अप").removeSuffix("app")
            .removeSuffix("को").removeSuffix("मे").removeSuffix("में")
            .trim()
    }

    private fun matchesAny(lower: String, vararg patterns: String): Boolean {
        return patterns.any { lower.contains(it) }
    }
}
