package com.bailan.islandright.util

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Posts a small SMS-shaped test notification. The module classifies this
 * package as an SMS island only while the notification is present, so changing
 * the SMS offsets can be checked without waiting for a real message.
 */
object SmsTestNotifier {
    private const val CHANNEL_ID = "island_sms_test"
    private const val PREFS = "island_test_prefs"
    private const val KEY_AUTO = "auto_sms_test"
    private const val BASE_ID = 12000
    private var currentId = BASE_ID
    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null

    fun isAutoEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_AUTO, false)

    fun setAutoEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO, enabled)
            .apply()
    }

    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun triggerNow(context: Context): Boolean {
        if (!canPost(context)) return false
        try {
            val app = context.applicationContext
            val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "短信岛测试",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "用于预览短信岛数字与提示文字的布局"
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
            val notification = Notification.Builder(app, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle("297898")
                .setContentText("验证码")
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setStyle(Notification.BigTextStyle().bigText("验证码"))
                .setAutoCancel(false)
                .setOnlyAlertOnce(false)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis())
                .build()
            val previous = currentId
            currentId = if (currentId >= BASE_ID + 80) BASE_ID else currentId + 1
            manager.cancel(previous)
            manager.notify(currentId, notification)
            return true
        } catch (_: Throwable) {
            return false
        }
    }

    /** Coalesce rapid slider movements into one notification update. */
    fun triggerDebounced(context: Context) {
        if (!canPost(context)) return
        pending?.let { handler.removeCallbacks(it) }
        val app = context.applicationContext
        val runnable = Runnable { triggerNow(app) }
        pending = runnable
        handler.postDelayed(runnable, 140L)
    }
}
