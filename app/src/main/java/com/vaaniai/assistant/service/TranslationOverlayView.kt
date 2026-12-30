package com.vaaniai.assistant.service

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import com.vaaniai.assistant.VaaniApp
import com.vaaniai.assistant.data.ScreenTextBlock

/**
 * Click-through full-screen Canvas view that paints translated Hindi text pills
 * directly over the original words' exact on-screen coordinates.
 */
class TranslationOverlayView(context: Context) : View(context) {

    private var blocks: List<ScreenTextBlock> = emptyList()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        isSubpixelText = true
    }
    private val drawRect = RectF()
    private val winLocation = IntArray(2)

    fun setTranslatedBlocks(newBlocks: List<ScreenTextBlock>) {
        // Only overlay blocks that actually changed into Hindi (skip identical symbols/already-Hindi)
        blocks = newBlocks.filter {
            it.translatedText.isNotBlank() &&
                it.translatedText != it.originalText &&
                it.bounds.width() > 20 &&
                it.bounds.height() > 14
        }
        invalidate()
    }

    fun clear() {
        blocks = emptyList()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (blocks.isEmpty()) return

        getLocationOnScreen(winLocation)
        val offsetX = winLocation[0].toFloat()
        val offsetY = winLocation[1].toFloat()

        val prefs = VaaniApp.instance.prefs
        val alphaInt = ((prefs.overlayAlphaPercent / 100f) * 255).toInt().coerceIn(115, 255)
        val dark = prefs.overlayDarkTheme

        if (dark) {
            bgPaint.color = Color.argb(alphaInt, 15, 23, 42)          // Deep slate navy
            borderPaint.color = Color.argb(145, 245, 158, 11)         // Soft amber glow
            textPaint.color = Color.rgb(248, 250, 252)                // Crisp off-white
        } else {
            bgPaint.color = Color.argb(alphaInt, 255, 251, 235)       // Warm ivory
            borderPaint.color = Color.argb(165, 20, 184, 166)         // Soft teal border
            textPaint.color = Color.rgb(15, 23, 42)                   // Deep ink
        }

        val padH = dp(4f)
        val padV = dp(2f)
        val corner = dp(6f)
        val maxWidthLimit = width - dp(12f)

        for (block in blocks) {
            val left = (block.bounds.left - offsetX - padH).coerceAtLeast(dp(2f))
            val top = (block.bounds.top - offsetY - padV).coerceAtLeast(dp(2f))
            val right = (block.bounds.right - offsetX + padH)
                .coerceAtLeast(left + dp(38f))
                .coerceAtMost(maxWidthLimit)
            val bottom = (block.bounds.bottom - offsetY + padV)
                .coerceAtLeast(top + dp(18f))
                .coerceAtMost(height - dp(2f))

            val availW = (right - left - padH * 2f).toInt().coerceAtLeast(24)
            val availH = (bottom - top - padV * 2f).coerceAtLeast(16f)

            val fitSize = computeFittingTextSize(block.translatedText, availW, availH, block.isHeading)
            textPaint.textSize = fitSize

            val layout = buildStaticLayout(block.translatedText, availW)
            val neededH = layout.height + padV * 2f
            val finalBottom = maxOf(bottom, top + neededH).coerceAtMost(height - dp(2f))

            drawRect.set(left, top, right, finalBottom)
            canvas.drawRoundRect(drawRect, corner, corner, bgPaint)
            canvas.drawRoundRect(drawRect, corner, corner, borderPaint)

            canvas.save()
            val textTop = top + ((finalBottom - top) - layout.height) / 2f
            canvas.translate(left + padH, textTop.coerceAtLeast(top + padV))
            layout.draw(canvas)
            canvas.restore()
        }
    }

    private fun computeFittingTextSize(
        text: String,
        maxWidth: Int,
        maxHeight: Float,
        isHeading: Boolean
    ): Float {
        val startSp = if (isHeading) 17f else 13.5f
        val minSp = 9.5f
        var sp = startSp
        while (sp > minSp) {
            textPaint.textSize = spToPx(sp)
            val layout = buildStaticLayout(text, maxWidth)
            if (layout.height <= maxHeight * 1.25f) {
                return textPaint.textSize
            }
            sp -= 1f
        }
        return spToPx(minSp)
    }

    private fun buildStaticLayout(text: String, widthPx: Int): StaticLayout {
        return StaticLayout.Builder
            .obtain(text, 0, text.length, textPaint, widthPx)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .setMaxLines(4)
            .build()
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    private fun spToPx(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
