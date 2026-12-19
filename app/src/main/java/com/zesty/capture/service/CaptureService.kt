package com.zesty.capture.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.zesty.capture.R
import com.zesty.capture.core.CaptureEngine
import com.zesty.capture.core.SessionStore
import com.zesty.capture.model.HttpSession
import com.zesty.capture.ui.MainActivity

class CaptureService : Service() {

    companion object {
        const val CHANNEL_ID = "zesty_capture"
        const val NOTIF_ID = 7101
        const val ACTION_STOP = "com.zesty.capture.STOP"
        const val EXTRA_PACKAGE = "package"
        const val EXTRA_UID = "uid"
    }

    private val binder = LocalBinder()
    lateinit var store: SessionStore
        private set
    private var targetPackage: String = ""
    private var targetUid: Int = -1

    inner class LocalBinder : Binder() {
        fun getService(): CaptureService = this@CaptureService
    }

    override fun onCreate() {
        super.onCreate()
        store = SessionStore(this)
        createChannel()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopCapture()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        targetPackage = intent?.getStringExtra(EXTRA_PACKAGE) ?: ""
        targetUid = intent?.getIntExtra(EXTRA_UID, -1) ?: -1
        startForeground(NOTIF_ID, buildNotification("Starting…"))
        val r = CaptureEngine.start(targetPackage, targetUid) { session ->
            store.add(session)
            sendBroadcast(Intent("com.zesty.capture.SESSION").setPackage(packageName))
        }
        val msg = if (r.ok) "Capturing ${targetPackage.ifEmpty { "all" }}" else "Error: ${r.err.ifEmpty { r.out }}"
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification(msg))
        return START_STICKY
    }

    fun stopCapture() {
        CaptureEngine.stop()
    }

    fun isCapturing(): Boolean = CaptureEngine.isRunning()

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "Zesty Capture", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, CaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(text)
            .setSmallIcon(R.drawable.logo)
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .build()
    }
}
