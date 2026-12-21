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
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer

@UnstableApi
class ExportService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val progressTask = object : Runnable {
        override fun run() {
            try {
                val transformer = ExportCoordinator.transformer
                if (transformer == null) {
                    stopSelfAndRemove()
                    return
                }
                val holder = ProgressHolder()
                val progress = if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) holder.progress else 0
                notifySafely(NOTIFICATION_ID, buildNotification(progress))
                handler.postDelayed(this, 700L)
            } catch (failure: Throwable) {
                recordFailure("EXPORT SERVICE PROGRESS", failure)
                runCatching { ExportCoordinator.requestCancel(); ExportCoordinator.transformer?.cancel() }
                stopSelfAndRemove()
            }
        }
    }

    private fun notificationManagerOrNull(): NotificationManager? =
        getSystemService(NotificationManager::class.java)

    private fun canPostNotifications(): Boolean = try {
        Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
    } catch (failure: Throwable) {
        recordFailure("EXPORT NOTIFICATION PERMISSION CHECK", failure)
        false
    }

    private fun notifySafely(id: Int, notification: Notification) {
        if (canPostNotifications()) notificationManagerOrNull()?.notify(id, notification)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            notificationManagerOrNull()?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Video export", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        try {
            ensureNotificationChannel()
        } catch (failure: Throwable) {
            recordFailure("EXPORT SERVICE NOTIFICATION CHANNEL", failure)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            when (intent?.action) {
                ACTION_CANCEL -> {
                    ExportCoordinator.requestCancel()
                    ExportCoordinator.transformer?.cancel()
                    notifySafely(NOTIFICATION_ID, buildNotification(0, "Cancelling export…"))
                }
                ACTION_FINISH -> {
                    if (intent.getBooleanExtra(EXTRA_COMPLETED, false)) {
                        showCompletionNotification()
                    }
                    stopSelfAndRemove()
                }
                else -> {
                    // Enter foreground immediately. Android may hide the notification if permission is denied,
                    // but the service still needs its foreground notification for lifecycle compliance.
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
        } catch (failure: Throwable) {
            recordFailure("EXPORT SERVICE START COMMAND", failure)
            runCatching { ExportCoordinator.requestCancel(); ExportCoordinator.transformer?.cancel() }
            runCatching { stopSelfAndRemove() }
        }
        return START_NOT_STICKY
    }

    private fun showCompletionNotification() {
        try {
            ensureNotificationChannel()
            val open = PendingIntent.getActivity(
                this, 8108, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val done = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_projects)
                .setContentTitle("Export complete")
                .setContentText("Your video is saved in Movies/VisionCraftStudio.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            notifySafely(NOTIFICATION_ID + 1, done)
        } catch (failure: Throwable) {
            recordFailure("EXPORT COMPLETION NOTIFICATION", failure)
        }
    }

    private fun buildNotification(progress: Int, message: String? = null): Notification {
        val cancelIntent = PendingIntent.getService(
            this, 8107, Intent(this, ExportService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_projects)
            .setContentTitle("Vision Craft Studio export")
            .setContentText(message ?: "Rendering video: ${progress.coerceIn(0, 100)}%")
            .setProgress(100, progress.coerceIn(0, 100), message != null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(R.drawable.ic_projects, "Cancel", cancelIntent)
            .build()
    }

    private fun recordFailure(stage: String, failure: Throwable) {
        try { ExportDiagnostics.write(applicationContext, stage, failure) } catch (_: Throwable) { }
    }

    private fun stopSelfAndRemove() {
        handler.removeCallbacks(progressTask)
        try {
            if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE)
            else @Suppress("DEPRECATION") stopForeground(true)
        } catch (failure: Throwable) {
            recordFailure("EXPORT SERVICE STOP FOREGROUND", failure)
        }
        stopSelf()
    }

    override fun onDestroy() {
        try { handler.removeCallbacks(progressTask) }
        catch (failure: Throwable) { recordFailure("EXPORT SERVICE DESTROY", failure) }
        try {
            if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE)
            else @Suppress("DEPRECATION") stopForeground(true)
        } catch (failure: Throwable) { recordFailure("EXPORT SERVICE DESTROY FOREGROUND", failure) }
        try { super.onDestroy() }
        catch (failure: Throwable) { recordFailure("EXPORT SERVICE SUPER DESTROY", failure) }
    }

    override fun onBind(intent: Intent?): IBinder? = try { null }
    catch (failure: Throwable) {
        recordFailure("EXPORT SERVICE BIND", failure)
        null
    }

    companion object {
        private const val CHANNEL_ID = "vcs_export"
        private const val NOTIFICATION_ID = 8107
        const val ACTION_START = "com.personal.aivideostudio.action.EXPORT_START"
        const val ACTION_CANCEL = "com.personal.aivideostudio.action.EXPORT_CANCEL"
        const val ACTION_FINISH = "com.personal.aivideostudio.action.EXPORT_FINISH"
        private const val EXTRA_COMPLETED = "export_completed"

        fun start(context: Context) {
            try {
                val intent = Intent(context, ExportService::class.java).setAction(ACTION_START)
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
            } catch (failure: Throwable) {
                try { ExportDiagnostics.write(context, "EXPORT SERVICE START", failure) } catch (_: Throwable) { }
                throw failure
            }
        }

        fun finish(context: Context) {
            try { context.stopService(Intent(context, ExportService::class.java)) }
            catch (failure: Throwable) {
                try { ExportDiagnostics.write(context, "EXPORT SERVICE FINISH", failure) } catch (_: Throwable) { }
            }
        }

        fun complete(context: Context) {
            try {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (Build.VERSION.SDK_INT >= 26) {
                    manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Video export", NotificationManager.IMPORTANCE_LOW))
                }
                val open = PendingIntent.getActivity(
                    context, 8108, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val done = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_projects)
                    .setContentTitle("Export complete")
                    .setContentText("Your video is saved in Movies/VisionCraftStudio.")
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
                val canNotify = Build.VERSION.SDK_INT < 33 ||
                    context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (canNotify) manager.notify(NOTIFICATION_ID + 1, done)
            } catch (failure: Throwable) {
                try { ExportDiagnostics.write(context, "EXPORT COMPLETE NOTIFICATION", failure) } catch (_: Throwable) { }
            }
            finish(context)
        }
    }
}
