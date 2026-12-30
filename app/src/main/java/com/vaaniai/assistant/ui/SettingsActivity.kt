package com.vaaniai.assistant.ui

import android.os.Bundle
import android.widget.SeekBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.vaaniai.assistant.VaaniApp
import com.vaaniai.assistant.databinding.ActivitySettingsBinding
import java.util.Locale

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val prefs = VaaniApp.instance.prefs

        binding.btnBackSettings.setOnClickListener { finish() }

        binding.swSpeakResponses.isChecked = prefs.speakResponses
        binding.swAutoRetranslate.isChecked = prefs.autoRetranslateOnScroll
        binding.swPreferOcr.isChecked = prefs.preferOcrMode
        binding.swOverlayDark.isChecked = prefs.overlayDarkTheme
        binding.swStartBoot.isChecked = prefs.startOnBoot

        if (prefs.speechLang.startsWith("en")) {
            binding.rbEnIn.isChecked = true
        } else {
            binding.rbHi.isChecked = true
        }

        val initialRateProgress = ((prefs.speechRate - 0.5f) * 100f).toInt().coerceIn(0, 120)
        binding.seekSpeechRate.progress = initialRateProgress
        binding.tvSpeechRateLabel.text =
            "बोलने की गति: ${String.format(Locale.US, "%.2f", prefs.speechRate)}x"

        binding.seekSpeechRate.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val rate = 0.5f + (progress / 100f)
                binding.tvSpeechRateLabel.text =
                    "बोलने की गति: ${String.format(Locale.US, "%.2f", rate)}x"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        val initialAlphaProgress = (prefs.overlayAlphaPercent - 45).coerceIn(0, 55)
        binding.seekOverlayAlpha.progress = initialAlphaProgress
        binding.tvAlphaLabel.text = "ओवरले गाढ़ापन (Opacity): ${prefs.overlayAlphaPercent}%"

        binding.seekOverlayAlpha.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val pct = 45 + progress
                binding.tvAlphaLabel.text = "ओवरले गाढ़ापन (Opacity): $pct%"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.etGeminiKey.setText(prefs.geminiApiKey)
        binding.etGeminiModel.setText(prefs.geminiModel)

        binding.btnSaveSettings.setOnClickListener {
            prefs.speakResponses = binding.swSpeakResponses.isChecked
            prefs.autoRetranslateOnScroll = binding.swAutoRetranslate.isChecked
            prefs.preferOcrMode = binding.swPreferOcr.isChecked
            prefs.overlayDarkTheme = binding.swOverlayDark.isChecked
            prefs.startOnBoot = binding.swStartBoot.isChecked
            prefs.speechLang = if (binding.rbEnIn.isChecked) "en-IN" else "hi-IN"
            prefs.speechRate = 0.5f + (binding.seekSpeechRate.progress / 100f)
            prefs.overlayAlphaPercent = 45 + binding.seekOverlayAlpha.progress
            prefs.geminiApiKey = binding.etGeminiKey.text.toString().trim()
            prefs.geminiModel = binding.etGeminiModel.text.toString().trim()

            Toast.makeText(this, "सेटिंग्स सुरक्षित हो गईं!", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
