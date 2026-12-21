package com.personal.aivideostudio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.ProgressHolder
import androidx.core.app.NotificationCompat

@UnstableApi
class ExportService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val progressTask = object : Runnable {
        override fun run() {
            val transformer = ExportCoordinator.transformer
            if (transformer == null) {
                stopSelfAndRemove()
                return
            }
            val holder = ProgressHolder()
            val progress = if (transformer.getProgress(holder) == androidx.media3.transformer.Transformer.PROGRESS_STATE_AVAILABLE) holder.progress else 0
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(progress))
            handler.postDelayed(this, 700L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Video export", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                ExportCoordinator.requestCancel()
                ExportCoordinator.transformer?.cancel()
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(0, "Cancelling export…"))
            }
            ACTION_FINISH -> {
                if (intent.getBooleanExtra(EXTRA_COMPLETED, false)) {
                    val open = PendingIntent.getActivity(this, 8108, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                    val done = NotificationCompat.Builder(this, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_projects)
                        .setContentTitle("Export complete")
                        .setContentText("Your video is saved in Movies/VisionCraftStudio.")
                        .setContentIntent(open)
                        .setAutoCancel(true)
                        .build()
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID + 1, done)
                }
                stopSelfAndRemove()
            }
            else -> {
                val notification = buildNotification(0, "Preparing export…")
                if (Build.VERSION.SDK_INT >= 35) {
                    startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
                } else if (Build.VERSION.SDK_INT >= 34) {
                    startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                handler.removeCallbacks(progressTask)
                handler.post(progressTask)
            }
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(progress: Int, message: String? = null): Notification {
        val cancelIntent = PendingIntent.getService(
            this, 8107, Intent(this, ExportService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_projects)
            .setContentTitle("Vision Craft Studio export")
            .setContentText(message ?: "Rendering video: $progress%")
            .setProgress(100, progress.coerceIn(0, 100), message != null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(R.drawable.ic_projects, "Cancel", cancelIntent)
            .build()
    }

    private fun stopSelfAndRemove() {
        handler.removeCallbacks(progressTask)
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(progressTask)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "vcs_export"
        private const val NOTIFICATION_ID = 8107
        const val ACTION_START = "com.personal.aivideostudio.action.EXPORT_START"
        const val ACTION_CANCEL = "com.personal.aivideostudio.action.EXPORT_CANCEL"
        const val ACTION_FINISH = "com.personal.aivideostudio.action.EXPORT_FINISH"

        fun start(context: Context) {
            val intent = Intent(context, ExportService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
        }

        fun finish(context: Context) {
            context.stopService(Intent(context, ExportService::class.java))
        }

        fun complete(context: Context) {
            runCatching {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Video export", NotificationManager.IMPORTANCE_LOW))
                val open = PendingIntent.getActivity(context, 8108, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                val done = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_projects)
                    .setContentTitle("Export complete")
                    .setContentText("Your video is saved in Movies/VisionCraftStudio.")
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
                manager.notify(NOTIFICATION_ID + 1, done)
            }
            context.stopService(Intent(context, ExportService::class.java))
        }

        private const val EXTRA_COMPLETED = "export_completed"
    }
}
