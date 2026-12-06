package com.example.nothingisland.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.nothingisland.settings.SettingsRepository
import com.example.nothingisland.util.PermissionHelper

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        SettingsRepository.init(context)
        val settings = SettingsRepository.settings.value
        if (settings.enabled && settings.startOnBoot) {
            runCatching {
                PermissionHelper.startOverlayServiceIfPermitted(context)
            }
        }
    }
}
