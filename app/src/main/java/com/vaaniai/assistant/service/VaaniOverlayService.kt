package com.vaaniai.assistant.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.vaaniai.assistant.R
import com.vaaniai.assistant.VaaniApp
import com.vaaniai.assistant.core.AiBrainClient
import com.vaaniai.assistant.core.AppLauncher
import com.vaaniai.assistant.core.CommandParser
import com.vaaniai.assistant.core.MathEvaluator
import com.vaaniai.assistant.core.OcrEngine
import com.vaaniai.assistant.core.ScreenNarrator
import com.vaaniai.assistant.core.SpeakerEngine
import com.vaaniai.assistant.core.SpeechController
import com.vaaniai.assistant.core.TranslatorEngine
import com.vaaniai.assistant.data.AssistantCommand
import com.vaaniai.assistant.data.CommandLogItem
import com.vaaniai.assistant.data.ScreenSnapshot
import com.vaaniai.assistant.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class VaaniOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var speaker: SpeakerEngine
    private lateinit var speech: SpeechController

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var bubbleView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var panelView: View? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var statusView: View? = null
    private var statusTextView: TextView? = null
    private var translationOverlay: TranslationOverlayView? = null

    private var isPanelOpen = false
    private var isOverlayActive = false
    private var isDictationMode = false
    private var isTranslationBusy = false
    private var hideStatusJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        speaker = SpeakerEngine(this)
        speech = SpeechController(
            context = this,
            onStateChanged = { listening -> updateBubbleListeningState(listening) },
            onPartialResult = { partial -> showStatusToast("सुन रहे हैं: $partial", autoHideMs = 0) },
            onFinalResult = { spoken -> handleSpokenInput(spoken) },
            onError = { err ->
                isDictationMode = false
                showStatusToast(err, autoHideMs = 2600)
            }
        )

        startAsForeground()

        if (Settings.canDrawOverlays(this)) {
            setupTranslationOverlay()
            setupStatusPill()
            setupBubble()
        }

        // Hook debounced auto-refresh on scroll when overlay is active
        VaaniAccessibilityService.instance?.onScreenContentChanged = {
            if (isOverlayActive && !VaaniApp.instance.prefs.isSleeping &&
                VaaniApp.instance.prefs.autoRetranslateOnScroll
            ) {
                refreshInPlaceTranslation(useOcr = false, silent = true)
            }
        }

        // Pre-check/warm up ML Kit Hindi model softly
        scope.launch(Dispatchers.IO) {
            TranslatorEngine.isHindiModelDownloaded()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TRANSLATE -> {
                wakeIfSleeping()
                toggleOrRunTranslation(useOcr = VaaniApp.instance.prefs.preferOcrMode)
            }
            ACTION_OCR -> {
                wakeIfSleeping()
                refreshInPlaceTranslation(useOcr = true, silent = false)
            }
            ACTION_SPEAK_LISTEN -> {
                wakeIfSleeping()
                startVoiceCommand(dictation = false)
            }
            ACTION_EXPLAIN_SCREEN -> {
                wakeIfSleeping()
                explainScreenAloud()
            }
            ACTION_RUN_COMMAND -> {
                val cmd = intent.getStringExtra(EXTRA_COMMAND_TEXT).orEmpty()
                if (cmd.isNotBlank()) {
                    wakeIfSleeping()
                    processCommand(cmd)
                }
            }
            ACTION_CLEAR_OVERLAY -> {
                clearTranslationOverlay()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isRunning = false
        VaaniAccessibilityService.instance?.onScreenContentChanged = null
        hideStatusJob?.cancel()
        scope.cancel()
        speech.release()
        speaker.release()
        removeViewSafe(bubbleView)
        removeViewSafe(panelView)
        removeViewSafe(statusView)
        removeViewSafe(translationOverlay)
        super.onDestroy()
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val translateIntent = PendingIntent.getService(
            this, 1,
            Intent(this, VaaniOverlayService::class.java).setAction(ACTION_TRANSLATE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val listenIntent = PendingIntent.getService(
            this, 2,
            Intent(this, VaaniOverlayService::class.java).setAction(ACTION_SPEAK_LISTEN),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 3,
            Intent(this, VaaniOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusLabel = when {
            VaaniApp.instance.prefs.isSleeping -> "स्लीप मोड में — टैप करके जगाएं"
            isOverlayActive -> "लाइव हिंदी अनुवाद चालू है"
            else -> "बैकग्राउंड में तैयार — टैप करें या बोलें"
        }

        return NotificationCompat.Builder(this, VaaniApp.CHANNEL_ASSISTANT)
            .setSmallIcon(R.drawable.ic_vaani_notif)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusLabel)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "बोलें", listenIntent)
            .addAction(0, "हिंदी अनुवाद", translateIntent)
            .addAction(0, "रोकें", stopIntent)
            .build()
    }

    private fun overlayWindowType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun setupTranslationOverlay() {
        val view = TranslationOverlayView(this)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        translationOverlay = view
        try {
            windowManager.addView(view, params)
        } catch (_: Exception) {
        }
    }

    private fun setupStatusPill() {
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_status_toast, null)
        statusTextView = view.findViewById(R.id.tv_overlay_status)
        view.visibility = View.GONE

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(52)
        }
        statusView = view
        try {
            windowManager.addView(view, params)
        } catch (_: Exception) {
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupBubble() {
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_bubble, null)
        val dm = resources.displayMetrics
        val prefs = VaaniApp.instance.prefs
        val startX = if (prefs.lastBubbleX >= 0) prefs.lastBubbleX else dm.widthPixels - dp(68)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = prefs.lastBubbleY.coerceIn(dp(60), dm.heightPixels - dp(180))
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    params.x = (initialX + dx).coerceIn(0, dm.widthPixels - dp(56))
                    params.y = (initialY + dy).coerceIn(dp(36), dm.heightPixels - dp(110))
                    try {
                        windowManager.updateViewLayout(view, params)
                    } catch (_: Exception) {
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        if (VaaniApp.instance.prefs.isSleeping) {
                            wakeIfSleeping()
                            showStatusToast("वाणी जाग गई! बोलें या टैप करें।", 2000)
                        } else {
                            toggleQuickPanel()
                        }
                    } else {
                        // Snap smoothly to nearest edge
                        val snapLeft = params.x < dm.widthPixels / 2
                        params.x = if (snapLeft) dp(6) else dm.widthPixels - dp(62)
                        prefs.lastBubbleX = params.x
                        prefs.lastBubbleY = params.y
                        try {
                            windowManager.updateViewLayout(view, params)
                        } catch (_: Exception) {
                        }
                        if (isPanelOpen) closeQuickPanel()
                    }
                    true
                }
                else -> false
            }
        }

        bubbleView = view
        bubbleParams = params
        applySleepVisual()
        try {
            windowManager.addView(view, params)
        } catch (_: Exception) {
        }
    }

    private fun toggleQuickPanel() {
        if (isPanelOpen) closeQuickPanel() else openQuickPanel()
    }

    private fun openQuickPanel() {
        if (panelView == null) {
            val view = LayoutInflater.from(this).inflate(R.layout.overlay_panel, null)
            view.findViewById<LinearLayout>(R.id.btn_panel_mic).setOnClickListener {
                closeQuickPanel()
                startVoiceCommand(dictation = false)
            }
            view.findViewById<LinearLayout>(R.id.btn_panel_translate).setOnClickListener {
                closeQuickPanel()
                toggleOrRunTranslation(useOcr = false)
            }
            view.findViewById<LinearLayout>(R.id.btn_panel_ocr).setOnClickListener {
                closeQuickPanel()
                refreshInPlaceTranslation(useOcr = true, silent = false)
            }
            view.findViewById<LinearLayout>(R.id.btn_panel_explain).setOnClickListener {
                closeQuickPanel()
                explainScreenAloud()
            }
            view.findViewById<LinearLayout>(R.id.btn_panel_type).setOnClickListener {
                closeQuickPanel()
                startVoiceCommand(dictation = true)
            }
            view.findViewById<LinearLayout>(R.id.btn_panel_sleep).setOnClickListener {
                closeQuickPanel()
                enterSleepMode()
            }
            view.findViewById<ImageButton>(R.id.btn_panel_close).setOnClickListener {
                closeQuickPanel()
            }
            view.findViewById<ImageButton>(R.id.btn_panel_open_app).setOnClickListener {
                closeQuickPanel()
                val intent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(intent)
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
            }
            panelView = view
            panelParams = params
            try {
                windowManager.addView(view, params)
            } catch (_: Exception) {
            }
        } else {
            panelView?.visibility = View.VISIBLE
        }
        // Update translate label dynamically
        panelView?.findViewById<TextView>(R.id.tv_panel_translate_label)?.text =
            if (isOverlayActive) "ओवरले हटाएं" else "हिंदी ओवरले"
        isPanelOpen = true
    }

    private fun closeQuickPanel() {
        panelView?.visibility = View.GONE
        isPanelOpen = false
    }

    private fun updateBubbleListeningState(listening: Boolean) {
        val bubble = bubbleView ?: return
        val bg = bubble.findViewById<View>(R.id.bubble_bg)
        bg?.setBackgroundResource(
            if (listening) R.drawable.bg_bubble_listening
            else if (isOverlayActive) R.drawable.bg_bubble_active
            else R.drawable.bg_bubble_default
        )
    }

    private fun applySleepVisual() {
        val sleeping = VaaniApp.instance.prefs.isSleeping
        bubbleView?.alpha = if (sleeping) 0.42f else 1.0f
        if (sleeping) {
            clearTranslationOverlay()
            closeQuickPanel()
        }
    }

    private fun enterSleepMode() {
        VaaniApp.instance.prefs.isSleeping = true
        speech.stopListening()
        speaker.speak("ठीक है, मैं स्लीप मोड में जा रही हूँ। जगाने के लिए बबल टैप करें।")
        applySleepVisual()
        showStatusToast("स्लीप मोड चालू", 2000)
        updateNotification()
    }

    private fun wakeIfSleeping() {
        if (VaaniApp.instance.prefs.isSleeping) {
            VaaniApp.instance.prefs.isSleeping = false
            applySleepVisual()
            updateNotification()
        }
    }

    private fun updateNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
        nm?.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun showStatusToast(message: String, autoHideMs: Long = 2800L) {
        val view = statusView ?: return
        statusTextView?.text = message
        view.visibility = View.VISIBLE
        hideStatusJob?.cancel()
        if (autoHideMs > 0) {
            hideStatusJob = scope.launch {
                delay(autoHideMs)
                view.visibility = View.GONE
            }
        }
    }

    private fun startVoiceCommand(dictation: Boolean) {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            val msg = "माइक अनुमति देने के लिए वाणी ऐप खोलें।"
            showStatusToast(msg, 3200)
            speaker.speak(msg)
            return
        }
        isDictationMode = dictation
        showStatusToast(
            if (dictation) "बोलिए, मैं ऐप में लिख दूंगी..." else "मैं सुन रही हूँ, बोलिए...",
            autoHideMs = 0
        )
        speech.startListening()
    }

    private fun handleSpokenInput(spoken: String) {
        if (isDictationMode) {
            isDictationMode = false
            val acc = VaaniAccessibilityService.instance
            if (acc == null) {
                replyAndSpeak(spoken, "ऐप में लिखने के लिए Accessibility Service चालू करें।")
                return
            }
            val typed = acc.typeTextIntoActiveField(spoken, sendAfter = false)
            replyAndSpeak(
                spoken,
                if (typed) "लिख दिया: $spoken" else "कोई लिखने की जगह (text box) नहीं मिली।"
            )
            return
        }
        processCommand(spoken)
    }

    private fun toggleOrRunTranslation(useOcr: Boolean) {
        if (isOverlayActive && !useOcr) {
            clearTranslationOverlay()
            showStatusToast("हिंदी ओवरले हटा दिया गया।", 2000)
            return
        }
        refreshInPlaceTranslation(useOcr = useOcr, silent = false)
    }

    private fun clearTranslationOverlay() {
        isOverlayActive = false
        translationOverlay?.clear()
        updateBubbleListeningState(false)
        updateNotification()
    }

    private fun refreshInPlaceTranslation(useOcr: Boolean, silent: Boolean) {
        val acc = VaaniAccessibilityService.instance
        if (acc == null) {
            if (!silent) {
                replyAndSpeak(
                    "स्क्रीन अनुवाद",
                    "स्क्रीन पढ़ने के लिए पहले Accessibility Service चालू करें।"
                )
            }
            return
        }
        if (isTranslationBusy) return
        isTranslationBusy = true

        if (!silent) {
            showStatusToast(
                if (useOcr) "स्क्रीन स्कैन करके हिंदी में बदल रही हूँ..." else "स्क्रीन हिंदी में अनुवाद हो रही है...",
                autoHideMs = 0
            )
        }

        scope.launch {
            try {
                // Re-hook auto-scroll callback if service connected later
                acc.onScreenContentChanged = {
                    if (isOverlayActive && !VaaniApp.instance.prefs.isSleeping &&
                        VaaniApp.instance.prefs.autoRetranslateOnScroll
                    ) {
                        refreshInPlaceTranslation(useOcr = false, silent = true)
                    }
                }

                val blocks = if (useOcr) {
                    // Temporarily hide overlay so OCR reads original screen text cleanly
                    translationOverlay?.visibility = View.INVISIBLE
                    statusView?.visibility = View.INVISIBLE
                    bubbleView?.visibility = View.INVISIBLE
                    delay(140)
                    val bmp = suspendTakeScreenshot(acc)
                    bubbleView?.visibility = View.VISIBLE
                    translationOverlay?.visibility = View.VISIBLE
                    if (bmp == null) {
                        if (!silent) {
                            showStatusToast("OCR स्क्रीनशॉट Android 11+ पर उपलब्ध है।", 3000)
                        }
                        emptyList()
                    } else {
                        val dm = resources.displayMetrics
                        val ocr = withContext(Dispatchers.Default) {
                            OcrEngine.extractBlocks(bmp, dm.widthPixels, dm.heightPixels)
                        }
                        bmp.recycle()
                        ocr
                    }
                } else {
                    withContext(Dispatchers.Default) {
                        acc.captureScreenSnapshot().blocks
                    }
                }

                if (blocks.isEmpty()) {
                    if (!silent) {
                        showStatusToast("अनुवाद के लिए शब्द नहीं मिले। OCR मोड आज़माएं।", 2600)
                    }
                    return@launch
                }

                val translated = withContext(Dispatchers.IO) {
                    TranslatorEngine.translateBlocks(blocks)
                }
                val changedCount = translated.count { it.translatedText != it.originalText }

                translationOverlay?.setTranslatedBlocks(translated)
                isOverlayActive = changedCount > 0
                updateBubbleListeningState(false)
                updateNotification()

                if (!silent) {
                    val msg = if (changedCount > 0) {
                        "$changedCount शब्दों/पंक्तियों का हिंदी अनुवाद स्क्रीन पर लिख दिया।"
                    } else {
                        "स्क्रीन पहले से हिंदी में है या ऑफ़लाइन मॉडल डाउनलोड करें।"
                    }
                    showStatusToast(msg, 2800)
                    if (changedCount > 0) {
                        speaker.speak("$changedCount हिस्सों का हिंदी अनुवाद कर दिया है।")
                    }
                }
            } finally {
                isTranslationBusy = false
            }
        }
    }

    private suspend fun suspendTakeScreenshot(acc: VaaniAccessibilityService): android.graphics.Bitmap? =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            acc.takeScreenshotBitmap { bmp ->
                if (cont.isActive) cont.resumeWith(Result.success(bmp))
            }
        }

    private fun explainScreenAloud() {
        val acc = VaaniAccessibilityService.instance
        if (acc == null) {
            replyAndSpeak("स्क्रीन बताओ", "स्क्रीन पढ़ने के लिए Accessibility Service चालू करें।")
            return
        }
        showStatusToast("स्क्रीन पढ़कर समझ रही हूँ...", 0)
        scope.launch {
            val snapshot: ScreenSnapshot = withContext(Dispatchers.Default) {
                acc.captureScreenSnapshot()
            }
            val summary = withContext(Dispatchers.IO) {
                ScreenNarrator.explainScreen(snapshot)
            }
            replyAndSpeak("स्क्रीन पर क्या चल रहा है?", summary)
        }
    }

    private fun readScreenAloud() {
        val acc = VaaniAccessibilityService.instance
        if (acc == null) {
            replyAndSpeak("स्क्रीन पढ़ो", "पहले Accessibility Service चालू करें।")
            return
        }
        showStatusToast("स्क्रीन का अनुवाद पढ़ रही हूँ...", 0)
        scope.launch {
            val snapshot = withContext(Dispatchers.Default) { acc.captureScreenSnapshot() }
            val text = withContext(Dispatchers.IO) { ScreenNarrator.readRawTranslated(snapshot) }
            replyAndSpeak("स्क्रीन पढ़ो", text)
        }
    }

    private fun processCommand(rawText: String) {
        val command = CommandParser.parse(rawText)
        val acc = VaaniAccessibilityService.instance

        when (command) {
            is AssistantCommand.SleepMode -> {
                enterSleepMode()
                recordLog(rawText, "स्लीप मोड चालू किया गया।")
            }
            is AssistantCommand.WakeMode -> {
                wakeIfSleeping()
                replyAndSpeak(rawText, "मैं तैयार हूँ! बताइए क्या करना है?")
            }
            is AssistantCommand.StopSpeaking -> {
                speaker.stop()
                showStatusToast("बोलना बंद किया।", 1800)
            }
            is AssistantCommand.HideOverlay -> {
                clearTranslationOverlay()
                replyAndSpeak(rawText, "हिंदी ओवरले हटा दिया गया।")
            }
            is AssistantCommand.TranslateScreenOverlay -> {
                refreshInPlaceTranslation(useOcr = false, silent = false)
                recordLog(rawText, "ऑन-स्क्रीन हिंदी अनुवाद चालू किया।")
            }
            is AssistantCommand.TranslateScreenOcr -> {
                refreshInPlaceTranslation(useOcr = true, silent = false)
                recordLog(rawText, "OCR स्क्रीन अनुवाद चालू किया।")
            }
            is AssistantCommand.ReadAndExplainScreen -> {
                explainScreenAloud()
            }
            is AssistantCommand.ReadScreenAloud -> {
                readScreenAloud()
            }
            is AssistantCommand.OpenApp -> {
                val opened = AppLauncher.launchApp(this, command.appQuery)
                if (opened != null) {
                    replyAndSpeak(rawText, "$opened खोल रही हूँ।")
                } else {
                    replyAndSpeak(rawText, "'${command.appQuery}' ऐप फोन में नहीं मिला।")
                }
            }
            is AssistantCommand.TypeText -> {
                if (acc == null) {
                    replyAndSpeak(rawText, "टाइप करने के लिए Accessibility Service चालू करें।")
                } else {
                    val ok = acc.typeTextIntoActiveField(command.text, command.sendAfter)
                    val reply = when {
                        ok && command.sendAfter -> "लिखकर भेज दिया: ${command.text}"
                        ok -> "लिख दिया: ${command.text}"
                        else -> "कोई लिखने वाला बॉक्स नहीं मिला।"
                    }
                    replyAndSpeak(rawText, reply)
                }
            }
            is AssistantCommand.TapText -> {
                if (acc == null) {
                    replyAndSpeak(rawText, "टैप करने के लिए Accessibility Service चालू करें।")
                } else {
                    val ok = acc.clickTextOnScreen(command.target)
                    replyAndSpeak(
                        rawText,
                        if (ok) "${command.target} पर टैप कर दिया।"
                        else "'${command.target}' बटन स्क्रीन पर नहीं मिला।"
                    )
                }
            }
            is AssistantCommand.WebSearch -> {
                try {
                    val uri = Uri.parse("https://www.google.com/search?q=${Uri.encode(command.query)}")
                    val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(intent)
                    replyAndSpeak(rawText, "${command.query} के लिए सर्च कर रही हूँ।")
                } catch (_: Exception) {
                    replyAndSpeak(rawText, "ब्राउज़र खोलने में समस्या आई।")
                }
            }
            is AssistantCommand.ScrollDown -> {
                val ok = acc?.performScroll(scrollDown = true) ?: false
                showStatusToast(if (ok) "नीचे स्क्रॉल किया।" else "Accessibility चालू करें।", 1800)
            }
            is AssistantCommand.ScrollUp -> {
                val ok = acc?.performScroll(scrollDown = false) ?: false
                showStatusToast(if (ok) "ऊपर स्क्रॉल किया।" else "Accessibility चालू करें।", 1800)
            }
            is AssistantCommand.GoBack -> {
                acc?.doBack()
                showStatusToast("पीछे गए।", 1400)
            }
            is AssistantCommand.GoHome -> {
                acc?.doHome()
                showStatusToast("होम स्क्रीन पर गए।", 1400)
            }
            is AssistantCommand.OpenRecents -> {
                acc?.doRecents()
            }
            is AssistantCommand.OpenNotifications -> {
                acc?.doNotifications()
            }
            is AssistantCommand.ToggleFlashlight -> {
                val ok = setTorch(command.turnOn)
                replyAndSpeak(
                    rawText,
                    if (ok) {
                        if (command.turnOn) "टॉर्च चालू कर दी।" else "टॉर्च बंद कर दी।"
                    } else {
                        "टॉर्च नियंत्रण उपलब्ध नहीं है।"
                    }
                )
            }
            is AssistantCommand.TellTimeDate -> {
                val now = Date()
                val timeFmt = SimpleDateFormat("hh:mm a", Locale("hi", "IN")).format(now)
                val dateFmt = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale("hi", "IN")).format(now)
                replyAndSpeak(rawText, "अभी समय है $timeFmt और आज $dateFmt है।")
            }
            is AssistantCommand.Calculate -> {
                val result = MathEvaluator.eval(command.expression)
                if (result != null) {
                    val formatted = DecimalFormat("#.####").format(result)
                    replyAndSpeak(rawText, "उत्तर है: $formatted")
                } else {
                    replyAndSpeak(rawText, "यह हिसाब समझ नहीं आया।")
                }
            }
            is AssistantCommand.Help -> {
                replyAndSpeak(
                    rawText,
                    "आप बोल सकते हैं: यूट्यूब खोलो, लिखो नमस्ते, स्क्रीन अनुवाद करो, स्क्रीन पर क्या चल रहा है, या सो जाओ।"
                )
            }
            is AssistantCommand.ThinkAndReply -> {
                showStatusToast("सोच रही हूँ...", 0)
                scope.launch {
                    val screenCtx = withContext(Dispatchers.Default) {
                        acc?.captureScreenSnapshot()?.blocks?.take(20)
                            ?.joinToString(" | ") { it.originalText }
                    }
                    val aiReply = if (AiBrainClient.isConfigured()) {
                        AiBrainClient.askHindi(command.query, screenCtx)
                    } else null

                    val finalReply = aiReply ?: buildLocalSmartReply(command.query)
                    replyAndSpeak(rawText, finalReply)
                }
            }
        }
    }

    private fun buildLocalSmartReply(query: String): String {
        val lower = query.lowercase()
        return when {
            lower.contains("नमस्ते") || lower.contains("hello") || lower.contains("hi") ->
                "नमस्ते! मैं वाणी हूँ। बताइए, कौन सा ऐप खोलूँ या किस स्क्रीन का हिंदी अनुवाद करूँ?"
            lower.contains("तुम कौन") || lower.contains("आपका नाम") ->
                "मैं वाणी असिस्टेंट हूँ — आपकी आवाज़ और टैप से चलने वाला हिंदी सहायक।"
            lower.contains("धन्यवाद") || lower.contains("thank") ->
                "आपका स्वागत है! जब भी मदद चाहिए, बबल टैप कर दीजिए।"
            else ->
                "मैंने सुना: \"$query\"। गहरे सवालों के जवाब और AI सोचने की शक्ति के लिए सेटिंग्स में Gemini API Key जोड़ें, या अभी बोलें: ऐप खोलो, लिखो, या स्क्रीन अनुवाद करो।"
        }
    }

    private fun setTorch(on: Boolean): Boolean {
        return try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val camId = cm.cameraIdList.firstOrNull() ?: return false
            cm.setTorchMode(camId, on)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun replyAndSpeak(userText: String, reply: String) {
        showStatusToast(reply, 4200)
        speaker.speak(reply)
        recordLog(userText, reply)
    }

    private fun recordLog(userText: String, reply: String) {
        val list = commandHistory.toMutableList()
        list.add(0, CommandLogItem(userText, reply))
        if (list.size > 20) list.removeAt(list.lastIndex)
        commandHistory = list
        onHistoryUpdated?.invoke(list)
    }

    private fun removeViewSafe(view: View?) {
        if (view != null) {
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.vaaniai.assistant.action.STOP"
        const val ACTION_TRANSLATE = "com.vaaniai.assistant.action.TRANSLATE"
        const val ACTION_OCR = "com.vaaniai.assistant.action.OCR"
        const val ACTION_SPEAK_LISTEN = "com.vaaniai.assistant.action.LISTEN"
        const val ACTION_EXPLAIN_SCREEN = "com.vaaniai.assistant.action.EXPLAIN"
        const val ACTION_RUN_COMMAND = "com.vaaniai.assistant.action.RUN_COMMAND"
        const val ACTION_CLEAR_OVERLAY = "com.vaaniai.assistant.action.CLEAR_OVERLAY"
        const val EXTRA_COMMAND_TEXT = "extra_command_text"

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var commandHistory: List<CommandLogItem> = emptyList()
            private set

        var onHistoryUpdated: ((List<CommandLogItem>) -> Unit)? = null

        fun startService(context: Context, action: String? = null, commandText: String? = null) {
            val intent = Intent(context, VaaniOverlayService::class.java).apply {
                if (action != null) this.action = action
                if (commandText != null) putExtra(EXTRA_COMMAND_TEXT, commandText)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
