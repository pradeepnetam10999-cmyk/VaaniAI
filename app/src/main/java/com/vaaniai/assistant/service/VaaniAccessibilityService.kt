package com.vaaniai.assistant.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.vaaniai.assistant.BuildConfig
import com.vaaniai.assistant.core.AppLauncher
import com.vaaniai.assistant.data.ScreenSnapshot
import com.vaaniai.assistant.data.ScreenTextBlock
import java.util.concurrent.atomic.AtomicBoolean

class VaaniAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val screenshotBusy = AtomicBoolean(false)
    private var changeRunnable: Runnable? = null

    var onScreenContentChanged: (() -> Unit)? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == BuildConfig.APPLICATION_ID) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                scheduleScreenChangedCallback()
            }
        }
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        changeRunnable?.let { mainHandler.removeCallbacks(it) }
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun scheduleScreenChangedCallback() {
        val cb = onScreenContentChanged ?: return
        changeRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable { cb.invoke() }
        changeRunnable = r
        mainHandler.postDelayed(r, 420L)
    }

    /**
     * Captures all visible text nodes and their exact screen coordinates from the active app.
     */
    fun captureScreenSnapshot(): ScreenSnapshot {
        val root = rootInActiveWindow
            ?: return ScreenSnapshot(
                packageName = "",
                appLabel = "स्क्रीन",
                blocks = emptyList()
            )

        val pkg = root.packageName?.toString().orEmpty()
        if (pkg == BuildConfig.APPLICATION_ID) {
            return ScreenSnapshot(pkg, "VaaniAI", emptyList())
        }

        val dm = resources.displayMetrics
        val screenRect = Rect(0, 0, dm.widthPixels, dm.heightPixels)
        val collected = mutableListOf<ScreenTextBlock>()
        val seenKeys = HashSet<String>()

        traverseNodes(root, screenRect, collected, seenKeys, depth = 0)

        // Filter out huge parent containers that overlap smaller text leaves
        val refined = collected.filter { candidate ->
            val area = candidate.bounds.width().toLong() * candidate.bounds.height().toLong()
            val screenArea = dm.widthPixels.toLong() * dm.heightPixels.toLong()
            area < (screenArea * 0.45f)
        }.take(75)

        val appLabel = if (pkg.isNotEmpty()) AppLauncher.getAppLabel(this, pkg) else "ऐप"
        return ScreenSnapshot(
            packageName = pkg,
            appLabel = appLabel,
            blocks = refined
        )
    }

    private fun traverseNodes(
        node: AccessibilityNodeInfo?,
        screenBounds: Rect,
        out: MutableList<ScreenTextBlock>,
        seen: HashSet<String>,
        depth: Int
    ) {
        if (node == null || depth > 28 || out.size >= 110) return
        if (!node.isVisibleToUser) return

        val rect = Rect()
        node.getBoundsInScreen(rect)

        val onScreen = rect.width() >= 18 && rect.height() >= 16 &&
            Rect.intersects(rect, screenBounds) &&
            rect.bottom > 24

        val rawText = node.text?.toString()?.trim()
            ?.takeIf { it.length >= 2 }
            ?: if (node.childCount == 0) {
                node.contentDescription?.toString()?.trim()?.takeIf { it.length >= 2 }
            } else {
                null
            }

        val hasTextChildren = node.childCount > 0 && hasDescendantText(node)

        if (onScreen && !rawText.isNullOrBlank() && (!hasTextChildren || node.isEditable)) {
            val clipped = Rect(
                rect.left.coerceAtLeast(0),
                rect.top.coerceAtLeast(0),
                rect.right.coerceAtMost(screenBounds.right),
                rect.bottom.coerceAtMost(screenBounds.bottom)
            )
            val dedupeKey = "${rawText.take(24)}@${clipped.left / 12},${clipped.top / 12}"
            if (seen.add(dedupeKey)) {
                val cls = node.className?.toString().orEmpty()
                val isBtn = node.isClickable || cls.contains("Button", ignoreCase = true)
                val isHeading = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    node.isHeading || (clipped.height() in 64..170 && rawText.length < 70)
                } else {
                    clipped.height() in 64..170 && rawText.length < 70
                }
                out.add(
                    ScreenTextBlock(
                        id = "n_${out.size}",
                        originalText = rawText.take(260),
                        bounds = clipped,
                        isHeading = isHeading,
                        isButton = isBtn,
                        isEditable = node.isEditable
                    )
                )
            }
        }

        for (i in 0 until node.childCount) {
            traverseNodes(node.getChild(i), screenBounds, out, seen, depth + 1)
        }
    }

    private fun hasDescendantText(node: AccessibilityNodeInfo): Boolean {
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (!child.text.isNullOrBlank()) return true
        }
        return false
    }

    /**
     * Captures a software Bitmap screenshot on Android 11+ (API 30+) for ML Kit OCR on images/games.
     */
    fun takeScreenshotBitmap(callback: (Bitmap?) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            callback(null)
            return
        }
        if (!screenshotBusy.compareAndSet(false, true)) {
            callback(null)
            return
        }
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val bmp = try {
                            val hw = Bitmap.wrapHardwareBuffer(
                                screenshot.hardwareBuffer,
                                screenshot.colorSpace
                            )
                            val copy = hw?.copy(Bitmap.Config.ARGB_8888, false)
                            hw?.recycle()
                            screenshot.hardwareBuffer.close()
                            copy
                        } catch (_: Exception) {
                            null
                        }
                        screenshotBusy.set(false)
                        callback(bmp)
                    }

                    override fun onFailure(errorCode: Int) {
                        screenshotBusy.set(false)
                        callback(null)
                    }
                }
            )
        } catch (_: Exception) {
            screenshotBusy.set(false)
            callback(null)
        }
    }

    /**
     * Types text into the currently focused or first visible editable field in ANY app.
     */
    fun typeTextIntoActiveField(text: String, sendAfter: Boolean = false): Boolean {
        val root = rootInActiveWindow ?: return false
        var target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (target == null || !target.isEditable) {
            target = findFirstEditable(root)
        }
        if (target == null) return false

        target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        var ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        if (!ok) {
            // Clipboard fallback for WebViews and custom chat inputs
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("vaani_text", text))
            ok = target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }

        if (ok && sendAfter) {
            mainHandler.postDelayed({
                clickFirstMatching(listOf("send", "भेजें", "search", "खोजें", "post", "submit", "enter"))
            }, 300L)
        }
        return ok
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isVisibleToUser && node.isEditable) return node
        for (i in 0 until node.childCount) {
            val found = findFirstEditable(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    fun clickFirstMatching(queries: List<String>): Boolean {
        val root = rootInActiveWindow ?: return false
        for (q in queries) {
            if (clickNodeByText(root, q.lowercase())) return true
        }
        return false
    }

    fun clickTextOnScreen(targetText: String): Boolean {
        val root = rootInActiveWindow ?: return false
        return clickNodeByText(root, targetText.trim().lowercase())
    }

    private fun clickNodeByText(node: AccessibilityNodeInfo?, targetLower: String): Boolean {
        if (node == null || targetLower.isEmpty()) return false
        if (node.isVisibleToUser) {
            val t = node.text?.toString()?.lowercase().orEmpty()
            val d = node.contentDescription?.toString()?.lowercase().orEmpty()
            if (t.contains(targetLower) || d.contains(targetLower)) {
                var clickable: AccessibilityNodeInfo? = node
                while (clickable != null && !clickable.isClickable) {
                    clickable = clickable.parent
                }
                if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
            }
        }
        for (i in 0 until node.childCount) {
            if (clickNodeByText(node.getChild(i), targetLower)) return true
        }
        return false
    }

    fun performScroll(scrollDown: Boolean): Boolean {
        val dm = resources.displayMetrics
        val x = dm.widthPixels * 0.5f
        val startY = if (scrollDown) dm.heightPixels * 0.74f else dm.heightPixels * 0.30f
        val endY = if (scrollDown) dm.heightPixels * 0.28f else dm.heightPixels * 0.74f
        val path = Path().apply {
            moveTo(x, startY)
            lineTo(x, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 260))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun doBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun doHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun doRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun doNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

    companion object {
        @Volatile
        var instance: VaaniAccessibilityService? = null
            private set

        fun isConnected(): Boolean = instance != null
    }
}
