package com.vaaniai.assistant.data

import android.graphics.Rect

data class ScreenTextBlock(
    val id: String,
    val originalText: String,
    val bounds: Rect,
    val translatedText: String = originalText,
    val isHeading: Boolean = false,
    val isButton: Boolean = false,
    val isEditable: Boolean = false,
    val fromOcr: Boolean = false
)

data class ScreenSnapshot(
    val packageName: String,
    val appLabel: String,
    val blocks: List<ScreenTextBlock>,
    val timestampMs: Long = System.currentTimeMillis(),
    val isOcrMode: Boolean = false
)
