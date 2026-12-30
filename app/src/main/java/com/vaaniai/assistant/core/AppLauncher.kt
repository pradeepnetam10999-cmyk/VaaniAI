package com.vaaniai.assistant.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

object AppLauncher {

    private val hindiAliases: Map<String, List<String>> = mapOf(
        "youtube" to listOf("यूट्यूब", "युट्यूब", "यू ट्यूब", "youtube", "yt"),
        "whatsapp" to listOf("व्हाट्सएप", "व्हाट्सऐप", "वाट्सऐप", "वाट्सएप", "व्हॉट्सॲप", "whatsapp", "wa"),
        "instagram" to listOf("इंस्टाग्राम", "इंस्टा", "instagram", "insta"),
        "facebook" to listOf("फेसबुक", "एफबी", "facebook", "fb"),
        "chrome" to listOf("क्रोम", "गूगल क्रोम", "ब्राउज़र", "ब्राउजर", "chrome", "browser"),
        "google" to listOf("गूगल", "google"),
        "gmail" to listOf("जीमेल", "मेल", "ईमेल", "gmail", "email", "mail"),
        "maps" to listOf("मैप", "मैप्स", "गूगल मैप", "गूगल मैप्स", "नक्शा", "maps", "map"),
        "camera" to listOf("कैमरा", "कैम", "camera", "cam"),
        "gallery" to listOf("गैलरी", "फोटो", "फोटोज", "तस्वीरें", "gallery", "photos", "photo"),
        "settings" to listOf("सेटिंग", "सेटिंग्स", "सेटअप", "settings", "setting"),
        "calculator" to listOf("कैलकुलेटर", "कैल्कुलेटर", "हिसाब", "calculator", "calc"),
        "clock" to listOf("घड़ी", "अलार्म", "क्लॉक", "टाइमर", "clock", "alarm"),
        "calendar" to listOf("कैलेंडर", "तारीख", "calendar"),
        "phone" to listOf("फोन", "कॉल", "डायलर", "phone", "dialer", "call"),
        "messages" to listOf("मैसेज", "एसएमएस", "संदेश", "messages", "message", "sms"),
        "contacts" to listOf("कॉन्टैक्ट्स", "कॉन्टैक्ट", "संपर्क", "contacts", "contact"),
        "telegram" to listOf("टेलीग्राम", "telegram"),
        "spotify" to listOf("स्पॉटिफाई", "गाना", "म्यूजिक", "spotify", "music"),
        "netflix" to listOf("नेटफ्लिक्स", "netflix"),
        "amazon" to listOf("अमेजन", "अमेज़न", "amazon"),
        "flipkart" to listOf("फ्लिपकार्ट", "flipkart"),
        "paytm" to listOf("पेटीएम", "paytm"),
        "phonepe" to listOf("फोनपे", "फोन पे", "phonepe", "phone pe"),
        "gpay" to listOf("जीपे", "गूगल पे", "gpay", "google pay", "tez"),
        "play store" to listOf("प्ले स्टोर", "प्लेस्टोर", "स्टोर", "play store", "playstore"),
        "files" to listOf("फाइल", "फाइल्स", "फाइल मैनेजर", "files", "file manager"),
        "notes" to listOf("नोट्स", "नोट", "notes", "note", "keep"),
        "twitter" to listOf("ट्विटर", "एक्स", "twitter", "x"),
        "linkedin" to listOf("लिंक्डइन", "linkedin"),
        "snapchat" to listOf("स्नैपचैट", "snapchat"),
        "zoom" to listOf("जूम", "ज़ूम", "zoom"),
        "meet" to listOf("मीट", "गूगल मीट", "meet"),
        "hotstar" to listOf("हॉटस्टार", "जियोहॉटस्टार", "hotstar", "jiohotstar"),
        "jio" to listOf("जियो", "मायजियो", "myjio", "jio"),
        "zomato" to listOf("जोमैटो", "ज़ोमैटो", "zomato"),
        "swiggy" to listOf("स्विगी", "swiggy"),
        "uber" to listOf("उबर", "ऊबर", "uber"),
        "ola" to listOf("ओला", "ola"),
        "rapido" to listOf("रैपिडो", "rapido"),
        "chatgpt" to listOf("चैटजीपीटी", "chatgpt"),
        "gemini" to listOf("जेमिनी", "जेमिनाई", "gemini")
    )

    data class InstalledApp(val label: String, val packageName: String)

    fun getInstalledApps(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return resolveInfos
            .map {
                InstalledApp(
                    label = it.loadLabel(pm).toString(),
                    packageName = it.activityInfo.packageName
                )
            }
            .distinctBy { it.packageName }
    }

    fun getAppLabel(context: Context, packageName: String): String {
        return try {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            packageName.substringAfterLast('.')
        }
    }

    /**
     * Resolves a Hindi/English app query and launches it.
     * Returns the launched app label on success, or null if not found.
     */
    fun launchApp(context: Context, rawQuery: String): String? {
        val query = rawQuery.trim().lowercase()
        if (query.isEmpty()) return null

        val expandedCandidates = mutableListOf(query)
        for ((canonical, aliases) in hindiAliases) {
            if (aliases.any { query.contains(it) || it == query }) {
                expandedCandidates.add(0, canonical)
                expandedCandidates.addAll(aliases.filter { it.all { ch -> ch.code < 128 } })
            }
        }

        val apps = getInstalledApps(context)
        var bestApp: InstalledApp? = null
        var bestScore = 0

        for (app in apps) {
            val labelLower = app.label.lowercase()
            val pkgLower = app.packageName.lowercase()
            for (cand in expandedCandidates) {
                val score = when {
                    labelLower == cand -> 100
                    labelLower.startsWith(cand) -> 85
                    labelLower.contains(cand) -> 75
                    cand.contains(labelLower) && labelLower.length >= 3 -> 68
                    pkgLower.substringAfterLast('.') == cand -> 62
                    pkgLower.contains(cand) && cand.length >= 4 -> 55
                    else -> {
                        val dist = levenshtein(labelLower, cand)
                        if (cand.length >= 4 && dist <= 2) 50 - dist * 10 else 0
                    }
                }
                if (score > bestScore) {
                    bestScore = score
                    bestApp = app
                }
            }
        }

        val target = bestApp ?: return null
        if (bestScore < 40) return null

        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(target.packageName)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                context.startActivity(launchIntent)
                target.label
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = minOf(curr[j] + 1, prev[j + 1] + 1, prev[j] + cost)
            }
            System.arraycopy(curr, 0, prev, 0, prev.size)
        }
        return prev[b.length]
    }
}
