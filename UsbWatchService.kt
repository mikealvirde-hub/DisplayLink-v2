package com.mike.displaylinkbridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat

class UsbWatchService : Service() {

    companion object {
        const val CHANNEL_ID = "dl_watch_channel"
        const val NOTIFICATION_ID = 4109

        fun start(context: Context) {
            val intent = Intent(context, UsbWatchService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, UsbWatchService::class.java)
            context.stopService(intent)
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var wasHubConnected = false
    private var wakeLock: PowerManager.WakeLock? = null

    private val pollRunnable = object : Runnable {
        override fun run() {
            checkUsbState()
            handler.postDelayed(this, 1500L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Vigilando hub DisplayLink (ignorando carga pura)..."))

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DisplayLinkPro::UsbWatchLock").apply {
            acquire(24 * 60 * 60 * 1000L)
        }

        handler.post(pollRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(pollRunnable)
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun checkUsbState() {
        val prefs = getSharedPreferences("dl_bridge_prefs", Context.MODE_PRIVATE)
        val autoTrigger = prefs.getBoolean("auto_trigger_usb", true)
        if (!autoTrigger) return

        // Verifica EXCLUSIVAMENTE el chip DisplayLink (VID 0x17E9 / 6121).
        val isHubConnected = ShizukuEngine.isDisplayLinkHubConnected(this)

        if (isHubConnected && !wasHubConnected) {
            wasHubConnected = true
            updateNotification("Hub DisplayLink detectado. Activando 16:9...")
            if (ShizukuEngine.isShizukuReady()) {
                val profileId = prefs.getString("selected_profile", "1080") ?: "1080"
                val profile = ShizukuEngine.profiles.find { it.id == profileId }
                    ?: ShizukuEngine.profiles.first()
                val lockRot = prefs.getBoolean("lock_rot", true)
                val usbStay = prefs.getBoolean("usb_stay", true)
                val hideIme = prefs.getBoolean("hide_ime", true)
                val autoClick = prefs.getBoolean("auto_click_fs", true)

                ShizukuEngine.activateMonitorMode(
                    context = this,
                    profile = profile,
                    lockHorizontal = lockRot,
                    keepUsbAwake = usbStay,
                    hideVirtualKeyboard = hideIme,
                    launchDisplayLink = true,
                    autoClickFullScreen = autoClick
                ) { _ -> }
            }
        } else if (!isHubConnected && wasHubConnected) {
            wasHubConnected = false
            updateNotification("Vigilando hub DisplayLink (ignorando carga pura)...")
            if (ShizukuEngine.isShizukuReady()) {
                ShizukuEngine.restoreTabletDefaults { _ -> }
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Vigilante DisplayLink 16:9",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Mantiene activo el detector automático del hub USB DisplayLink"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("DisplayLink Pro 16:9")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }
}
