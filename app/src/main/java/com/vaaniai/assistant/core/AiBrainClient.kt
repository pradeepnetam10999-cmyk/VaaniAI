package com.vaaniai.assistant.core

import com.vaaniai.assistant.VaaniApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object AiBrainClient {

    fun isConfigured(): Boolean {
        return VaaniApp.instance.prefs.geminiApiKey.isNotBlank()
    }

    suspend fun askHindi(
        prompt: String,
        screenContext: String? = null
    ): String? = withContext(Dispatchers.IO) {
        val prefs = VaaniApp.instance.prefs
        val apiKey = prefs.geminiApiKey
        if (apiKey.isBlank()) return@withContext null

        val model = prefs.geminiModel.ifBlank { "gemini-2.0-flash" }
        val endpoint =
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"

        val systemInstruction = buildString {
            append("तुम 'वाणी' हो — एक समझदार, मददगार हिंदी एंड्रॉयड फोन असिस्टेंट। ")
            append("जवाब सरल, साफ़, बोलचाल की हिंदी में और छोटा (2 से 4 वाक्य) दो ताकि उसे बोलकर सुनाया जा सके। ")
            append("Markdown सिंबल (*, #, _) का उपयोग मत करो।")
        }

        val fullPrompt = if (!screenContext.isNullOrBlank()) {
            "उपयोगकर्ता के फोन की स्क्रीन पर यह लिखा है:\n$screenContext\n\nउपयोगकर्ता का सवाल/निर्देश: $prompt"
        } else {
            prompt
        }

        val payload = JSONObject().apply {
            put(
                "system_instruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemInstruction))
                )
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", fullPrompt))
                    )
                )
            )
            put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.5)
                    .put("maxOutputTokens", 320)
            )
        }

        var conn: HttpURLConnection? = null
        try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 9000
                readTimeout = 14000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }

            if (code !in 200..299) return@withContext null

            val json = JSONObject(body)
            val candidates = json.optJSONArray("candidates") ?: return@withContext null
            if (candidates.length() == 0) return@withContext null
            val text = candidates.getJSONObject(0)
                .optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text")
                ?.trim()

            text?.replace("*", "")?.replace("#", "")?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
