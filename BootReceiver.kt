package com.mike.displaylinkbridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            val prefs = context.getSharedPreferences("dl_bridge_prefs", Context.MODE_PRIVATE)
            if (prefs.getBoolean("auto_trigger_usb", true)) {
                UsbWatchService.start(context)
            }
        }
    }
}
