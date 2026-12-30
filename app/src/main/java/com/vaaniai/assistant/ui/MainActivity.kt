package com.vaaniai.assistant.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.vaaniai.assistant.R
import com.vaaniai.assistant.core.TranslatorEngine
import com.vaaniai.assistant.data.CommandLogItem
import com.vaaniai.assistant.databinding.ActivityMainBinding
import com.vaaniai.assistant.service.VaaniAccessibilityService
import com.vaaniai.assistant.service.VaaniOverlayService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshStatusUi()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupClicks()
        checkHindiModelStatus()

        VaaniOverlayService.onHistoryUpdated = { list ->
            runOnUiThread { renderHistory(list) }
        }
        renderHistory(VaaniOverlayService.commandHistory)
    }

    override fun onResume() {
        super.onResume()
        refreshStatusUi()
    }

    override fun onDestroy() {
        VaaniOverlayService.onHistoryUpdated = null
        super.onDestroy()
    }

    private fun setupClicks() {
        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.btnGuide.setOnClickListener {
            startActivity(Intent(this, GuideActivity::class.java))
        }

        binding.btnToggleService.setOnClickListener {
            if (VaaniOverlayService.isRunning) {
                VaaniOverlayService.startService(this, VaaniOverlayService.ACTION_STOP)
                binding.root.postDelayed({ refreshStatusUi() }, 250)
            } else {
                ensureAndStartService()
            }
        }

        binding.btnTestMic.setOnClickListener {
            if (!hasAudioPerm()) {
                requestAudioAndNotifPerms()
                return@setOnClickListener
            }
            if (!Settings.canDrawOverlays(this)) {
                openOverlayPermissionSettings()
                return@setOnClickListener
            }
            VaaniOverlayService.startService(this, VaaniOverlayService.ACTION_SPEAK_LISTEN)
            binding.root.postDelayed({ refreshStatusUi() }, 250)
        }

        binding.btnRunTextCmd.setOnClickListener { submitTypedCommand() }
        binding.etCommandInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                submitTypedCommand()
                true
            } else {
                false
            }
        }

        binding.chipTranslate.setOnClickListener {
            runServiceAction(VaaniOverlayService.ACTION_TRANSLATE)
        }
        binding.chipExplain.setOnClickListener {
            runServiceAction(VaaniOverlayService.ACTION_EXPLAIN_SCREEN)
        }
        binding.chipOcr.setOnClickListener {
            runServiceAction(VaaniOverlayService.ACTION_OCR)
        }
        binding.chipClear.setOnClickListener {
            if (VaaniOverlayService.isRunning) {
                VaaniOverlayService.startService(this, VaaniOverlayService.ACTION_CLEAR_OVERLAY)
            }
        }

        binding.rowPermMic.setOnClickListener { requestAudioAndNotifPerms() }
        binding.rowPermOverlay.setOnClickListener { openOverlayPermissionSettings() }
        binding.rowPermAccessibility.setOnClickListener { openAccessibilitySettings() }
        binding.rowHindiModel.setOnClickListener { downloadHindiModel() }
    }

    private fun submitTypedCommand() {
        val text = binding.etCommandInput.text.toString().trim()
        if (text.isEmpty()) return
        binding.etCommandInput.setText("")
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "कृपया पहले Display Over Apps अनुमति दें।", Toast.LENGTH_SHORT).show()
            openOverlayPermissionSettings()
            return
        }
        VaaniOverlayService.startService(
            this,
            action = VaaniOverlayService.ACTION_RUN_COMMAND,
            commandText = text
        )
        binding.root.postDelayed({ refreshStatusUi() }, 300)
    }

    private fun runServiceAction(action: String) {
        if (!Settings.canDrawOverlays(this)) {
            openOverlayPermissionSettings()
            return
        }
        if (!isAccessibilityReady()) {
            Toast.makeText(this, "कृपया पहले Accessibility Service चालू करें।", Toast.LENGTH_SHORT).show()
            openAccessibilitySettings()
            return
        }
        VaaniOverlayService.startService(this, action)
        binding.root.postDelayed({ refreshStatusUi() }, 250)
    }

    private fun ensureAndStartService() {
        if (!hasAudioPerm()) {
            requestAudioAndNotifPerms()
            Toast.makeText(this, "पहले माइक्रोफ़ोन अनुमति दें।", Toast.LENGTH_SHORT).show()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "फ्लोटिंग बबल के लिए Display Over Apps चालू करें।", Toast.LENGTH_LONG).show()
            openOverlayPermissionSettings()
            return
        }
        VaaniOverlayService.startService(this)
        Toast.makeText(this, "वाणी चालू हो गई! फ्लोटिंग बबल किसी भी ऐप में उपलब्ध है।", Toast.LENGTH_SHORT).show()
        binding.root.postDelayed({ refreshStatusUi() }, 300)
    }

    private fun requestAudioAndNotifPerms() {
        val list = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(list.toTypedArray())
    }

    private fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun hasAudioPerm(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun isAccessibilityReady(): Boolean {
        if (VaaniAccessibilityService.isConnected()) return true
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return enabled.contains(packageName)
    }

    private fun refreshStatusUi() {
        val running = VaaniOverlayService.isRunning
        binding.tvServiceDot.setTextColor(
            ContextCompat.getColor(
                this,
                if (running) R.color.vaani_emerald else R.color.vaani_rose
            )
        )
        binding.tvServiceStatus.text = if (running) {
            "बैकग्राउंड असिस्टेंट चालू है"
        } else {
            "बैकग्राउंड असिस्टेंट बंद है"
        }
        binding.btnToggleService.text = if (running) "वाणी रोकें" else "वाणी चालू करें"
        binding.btnToggleService.backgroundTintList = ContextCompat.getColorStateList(
            this,
            if (running) R.color.vaani_surface_elevated else R.color.vaani_saffron
        )
        binding.btnToggleService.setTextColor(
            ContextCompat.getColor(
                this,
                if (running) R.color.vaani_text_primary else R.color.vaani_text_dark
            )
        )

        setBadge(binding.tvPermMicBadge, hasAudioPerm())
        setBadge(binding.tvPermOverlayBadge, Settings.canDrawOverlays(this))
        setBadge(binding.tvPermAccessibilityBadge, isAccessibilityReady())
    }

    private fun setBadge(view: android.widget.TextView, ok: Boolean) {
        view.text = if (ok) "चालू ✓" else "चालू करें ›"
        view.setTextColor(
            ContextCompat.getColor(
                this,
                if (ok) R.color.vaani_emerald else R.color.vaani_saffron
            )
        )
    }

    private fun checkHindiModelStatus() {
        lifecycleScope.launch {
            val ready = withContext(Dispatchers.IO) { TranslatorEngine.isHindiModelDownloaded() }
            binding.tvModelBadge.text = if (ready) "तैयार ✓" else "डाउनलोड ›"
            binding.tvModelBadge.setTextColor(
                ContextCompat.getColor(
                    this@MainActivity,
                    if (ready) R.color.vaani_emerald else R.color.vaani_sky
                )
            )
        }
    }

    private fun downloadHindiModel() {
        binding.tvModelBadge.text = "डाउनलोड..."
        binding.tvModelBadge.setTextColor(ContextCompat.getColor(this, R.color.vaani_saffron))
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                TranslatorEngine.ensureEnglishToHindiModel(requireWifi = false)
            }
            if (ok) {
                binding.tvModelBadge.text = "तैयार ✓"
                binding.tvModelBadge.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.vaani_emerald))
                Toast.makeText(this@MainActivity, "ऑफ़लाइन हिंदी अनुवाद मॉडल तैयार है!", Toast.LENGTH_SHORT).show()
            } else {
                binding.tvModelBadge.text = "पुनः प्रयास ›"
                binding.tvModelBadge.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.vaani_rose))
                Toast.makeText(this@MainActivity, "मॉडल डाउनलोड नहीं हो सका। इंटरनेट जांचें।", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun renderHistory(items: List<CommandLogItem>) {
        if (items.isEmpty()) return
        val fmt = SimpleDateFormat("hh:mm a", Locale("hi", "IN"))
        val text = items.take(8).joinToString("\n\n") { item ->
            val time = fmt.format(Date(item.timestamp))
            "[$time] आप: ${item.userInput}\nवाणी: ${item.reply}"
        }
        binding.tvHistory.text = text
        binding.tvHistory.setTextColor(ContextCompat.getColor(this, R.color.vaani_text_primary))
    }
}
