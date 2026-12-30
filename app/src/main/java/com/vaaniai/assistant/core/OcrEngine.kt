package com.vaaniai.assistant.core

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.vaaniai.assistant.data.ScreenTextBlock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

object OcrEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    /**
     * Recognizes visible text inside a screenshot Bitmap (useful for images, memes, videos, games).
     * Scales detected bounding boxes cleanly to the target display dimensions.
     */
    suspend fun extractBlocks(
        bitmap: Bitmap,
        targetWidth: Int,
        targetHeight: Int
    ): List<ScreenTextBlock> = suspendCancellableCoroutine { cont ->
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        val scaleX = if (bitmap.width > 0) targetWidth.toFloat() / bitmap.width else 1f
        val scaleY = if (bitmap.height > 0) targetHeight.toFloat() / bitmap.height else 1f

        recognizer.process(inputImage)
            .addOnSuccessListener { visionText ->
                val results = mutableListOf<ScreenTextBlock>()
                var idx = 0
                for (block in visionText.textBlocks) {
                    for (line in block.lines) {
                        val txt = line.text.trim()
                        val box = line.boundingBox ?: continue
                        if (txt.length < 2) continue
                        val scaled = Rect(
                            (box.left * scaleX).toInt(),
                            (box.top * scaleY).toInt(),
                            (box.right * scaleX).toInt(),
                            (box.bottom * scaleY).toInt()
                        )
                        if (scaled.width() < 16 || scaled.height() < 12) continue
                        results.add(
                            ScreenTextBlock(
                                id = "ocr_${idx++}",
                                originalText = txt,
                                bounds = scaled,
                                isHeading = scaled.height() > 64,
                                fromOcr = true
                            )
                        )
                    }
                }
                if (cont.isActive) cont.resume(results.take(70))
            }
            .addOnFailureListener {
                if (cont.isActive) cont.resume(emptyList())
            }
    }
}
