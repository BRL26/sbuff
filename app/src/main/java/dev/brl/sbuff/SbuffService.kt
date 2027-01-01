package dev.brl.sbuff

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/** Keeps the server alive while the switch is on, with a visible notification. */
class SbuffService : Service() {
    companion object {
        const val ACTION_START = "dev.brl.sbuff.action.START"
        const val ACTION_STOP = "dev.brl.sbuff.action.STOP"
        private const val CHANNEL_ID = "sbuff_server"
        private const val NOTIF_ID = 1001
    }

    private val main = Handler(Looper.getMainLooper())
    private val listener: () -> Unit = { main.post { refresh() } }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL_ID, "sbuff server", NotificationManager.IMPORTANCE_LOW)
        channel.description = "Status of the Freebuff host on this phone"
        nm.createNotificationChannel(channel)
        ServerCore.listener = listener
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return when (intent?.action) {
            ACTION_STOP -> {
                ServerCore.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                START_NOT_STICKY
            }
            else -> {
                startInForeground()
                ServerCore.start(this)
                START_NOT_STICKY
            }
        }
    }

    override fun onDestroy() {
        if (ServerCore.listener === listener) ServerCore.listener = null
        ServerCore.stop()
        super.onDestroy()
    }

    private fun startInForeground() {
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun refresh() {
        if (ServerCore.status == ServerCore.Status.OFF) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } else {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, SbuffService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = when (ServerCore.status) {
            ServerCore.Status.ON -> if (ServerCore.signedIn) {
                "Freebuff Desktop host is running on this phone"
            } else {
                "Waiting for Freebuff sign-in"
            }
            ServerCore.Status.STARTING -> "Starting Freebuff Desktop..."
            ServerCore.Status.STOPPING -> "Stopping..."
            ServerCore.Status.OFF -> "Server is off"
        }
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_sbuff)
            .setContentTitle("sbuff")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Turn off", stop)
            .build()
    }
}
