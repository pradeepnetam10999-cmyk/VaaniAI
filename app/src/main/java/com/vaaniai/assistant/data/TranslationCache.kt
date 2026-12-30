package com.vaaniai.assistant.data

import android.util.LruCache

object TranslationCache {
    private val cache = LruCache<String, String>(600)

    fun get(key: String): String? = cache.get(normalize(key))

    fun put(key: String, translated: String) {
        val norm = normalize(key)
        if (norm.isNotEmpty() && translated.isNotBlank()) {
            cache.put(norm, translated)
        }
    }

    fun clear() = cache.evictAll()

    private fun normalize(input: String): String =
        input.trim().replace(Regex("\\s+"), " ").lowercase()
}
