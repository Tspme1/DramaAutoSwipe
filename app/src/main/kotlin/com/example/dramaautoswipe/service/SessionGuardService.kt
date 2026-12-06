package com.example.dramaautoswipe.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.dramaautoswipe.MainActivity
import com.example.dramaautoswipe.R

class SessionGuardService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_MONITORING) {
            AppSessionController.stopMonitoring(applicationContext)
            return START_NOT_STICKY
        }

        ensureNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        AppSessionController.stopMonitoring(applicationContext, logMessage = null)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "短剧自动翻页运行状态",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "观看短剧期间保持识别稳定，关闭应用后立即停止"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPending = PendingIntent.getActivity(
            this,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, SessionGuardService::class.java).apply {
            action = ACTION_STOP_MONITORING
        }
        val stopPending = PendingIntent.getService(
            this,
            101,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val largeIcon = BitmapFactory.decodeResource(resources, R.drawable.ic_app_logo_preview)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_auto_swipe)
            .setLargeIcon(largeIcon)
            .setColor(0xFF6128FB.toInt())
            .setContentTitle("短剧自动翻页运行中")
            .setContentText("横/竖屏广告倒计时结束后自动上滑 · 划掉应用即停止")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppPending)
            .addAction(0, "关闭翻页", stopPending)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "drama_auto_swipe_session"
        private const val NOTIFICATION_ID = 2026
        const val ACTION_START = "com.example.dramaautoswipe.ACTION_START"
        const val ACTION_STOP_MONITORING = "com.example.dramaautoswipe.ACTION_STOP_MONITORING"

        fun start(context: Context) {
            val intent = Intent(context, SessionGuardService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SessionGuardService::class.java))
        }
    }
}

object AppSessionController {

    fun stopMonitoring(context: Context, logMessage: String? = "已关闭自动翻页") {
        DramaAccessibilityService.stop(logMessage)
        SessionGuardService.stop(context.applicationContext)
    }

    fun closeApp(context: Context, activity: Activity) {
        stopMonitoring(context, logMessage = null)
        activity.finishAndRemoveTask()
    }
}
