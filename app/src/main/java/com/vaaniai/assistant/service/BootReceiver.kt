package com.vaaniai.assistant.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.vaaniai.assistant.VaaniApp

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            val prefs = (context.applicationContext as? VaaniApp)?.prefs ?: return
            if (prefs.startOnBoot && Settings.canDrawOverlays(context)) {
                try {
                    VaaniOverlayService.startService(context)
                } catch (_: Exception) {
                    // On Android 14/15 background FGS restrictions may require manual launch
                }
            }
        }
    }
}
