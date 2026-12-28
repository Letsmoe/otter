package com.letsmoe.otter.televisions

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.letsmoe.otter.MainActivity
import com.letsmoe.otter.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the app and its backend running for the paired TVs, with a permanent
 * notification. The CPU and Wi-Fi are only held awake while a TV streams:
 * waiting for one costs next to nothing.
 */
class TelevisionStreamService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var following = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android requires the notification within seconds of every start.
        startForegroundWith(notification(PairedTelevisions.state.value))
        if (!following) {
            following = true
            scope.launch { PairedTelevisions.state.collect { state -> follow(state) } }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        releaseLocks()
        super.onDestroy()
    }

    private fun follow(state: PairedTelevisionsState) {
        if (!state.needsService) {
            stopSelf()
            return
        }
        if (state.streaming) {
            acquireLocks()
        } else {
            releaseLocks()
        }
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(state))
    }

    private fun startForegroundWith(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            return
        }
        startForeground(NOTIFICATION_ID, notification)
    }

    private fun acquireLocks() {
        if (wakeLock == null) {
            val power = getSystemService(PowerManager::class.java)
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "otter:television").apply { acquire() }
        }
        if (wifiLock == null) {
            wifiLock = createWifiLock().apply { acquire() }
        }
    }

    // The low-latency mode that replaces this one only works while the screen is on.
    @Suppress("DEPRECATION")
    private fun createWifiLock(): WifiManager.WifiLock {
        val wifi = applicationContext.getSystemService(WifiManager::class.java)
        return wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "otter:television")
    }

    private fun releaseLocks() {
        wakeLock?.release()
        wifiLock?.release()
        wakeLock = null
        wifiLock = null
    }

    private fun notification(state: PairedTelevisionsState): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "TVs streaming through this phone", NotificationManager.IMPORTANCE_LOW))
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_television)
            .setContentTitle(notificationTitle(state))
            .setContentText("Turn this off in Otter under Settings, TVs")
            .setContentIntent(openApp)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }

    companion object {
        private const val TAG = "OtterTelevisions"
        private const val CHANNEL_ID = "televisions"
        private const val NOTIFICATION_ID = 4712

        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, TelevisionStreamService::class.java))
            } catch (error: IllegalStateException) {
                // Not allowed from the background (Android 12+); the next time the app opens it starts.
                Log.w(TAG, "starting the TV service was refused", error)
            }
        }
    }
}

internal fun notificationTitle(state: PairedTelevisionsState): String {
    var televisionName = "your TV"
    if (state.televisions.size == 1) {
        televisionName = state.televisions.single().name
    }
    if (state.streaming) {
        return "Streaming for $televisionName"
    }
    return "Ready for $televisionName"
}
