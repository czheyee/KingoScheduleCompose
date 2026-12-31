package com.kingoschedule.app.reminder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.kingoschedule.app.MainActivity
import com.kingoschedule.app.debug.AppLogger

/**
 * Android 16 / ColorOS 17 原生系统流体云（Promoted Ongoing Notifications / Live Updates）通知管理器：
 * 在 ColorOS 16 / 17 (Android 16+) 机型上调用 setRequestPromotedOngoing(true) + setShortCriticalText(...)，
 * 让「正在出水实时计费」与「课前倒计时」直接登上系统顶部状态栏与锁屏流体云胶囊。
 */
object FluidCloudNotifier {

    const val ACTION_STOP_WATER_FROM_CLOUD = "com.kingoschedule.app.ACTION_STOP_WATER_FROM_CLOUD"
    const val EXTRA_DEVICE_ID = "extra_device_id"

    private const val CHANNEL_ID = "kingo_fluid_cloud_live_channel"
    private const val WATER_NOTIFICATION_ID = 17101
    private const val CLASS_NOTIFICATION_ID = 17102

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "流体云实时状态",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "在系统状态栏流体云胶囊展示饮水机实时计费与即将上课提醒"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun canPostPromoted(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return if (Build.VERSION.SDK_INT >= 36) {
            runCatching {
                val method = nm.javaClass.getMethod("canPostPromotedNotifications")
                method.invoke(nm) as? Boolean ?: false
            }.getOrDefault(false)
        } else {
            nm.areNotificationsEnabled()
        }
    }

    private fun applyPromotedOngoing(builder: Notification.Builder, shortChip: String) {
        runCatching {
            builder.javaClass.getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType)
                .invoke(builder, true)
        }
        runCatching {
            builder.javaClass.getMethod("setShortCriticalText", CharSequence::class.java)
                .invoke(builder, shortChip)
        }
    }

    fun showWaterDispensingCapsule(
        context: Context,
        deviceId: String,
        deviceName: String,
        elapsedSeconds: Int,
        costYuan: Double
    ) {
        ensureChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openPending = PendingIntent.getActivity(
            context,
            101,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPending = PendingIntent.getBroadcast(
            context,
            102,
            Intent(context, CourseReminderReceiver::class.java).apply {
                action = ACTION_STOP_WATER_FROM_CLOUD
                putExtra(EXTRA_DEVICE_ID, deviceId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val mm = "%02d".format(elapsedSeconds / 60)
        val ss = "%02d".format(elapsedSeconds % 60)
        val shortChip = "出水 $mm:$ss"
        val title = "正在出水 · ¥${"%.2f".format(costYuan)}"
        val subtitle = "$deviceName · 已持续 $mm:$ss"

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }

        builder
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setColor(0xFF2D7EFC.toInt())
            .setContentIntent(openPending)
            .addAction(
                Notification.Action.Builder(
                    null,
                    "立即关水",
                    stopPending
                ).build()
            )

        if (Build.VERSION.SDK_INT >= 36) {
            applyPromotedOngoing(builder, shortChip)
        }

        runCatching { nm.notify(WATER_NOTIFICATION_ID, builder.build()) }
            .onFailure { AppLogger.e("CLOUD", "water capsule notify failed", it) }
    }

    fun cancelWaterDispensingCapsule(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(WATER_NOTIFICATION_ID)
    }

    fun showUpcomingClassCapsule(
        context: Context,
        courseName: String,
        location: String,
        startTime: String,
        minutesUntil: Long
    ) {
        ensureChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openPending = PendingIntent.getActivity(
            context,
            201,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val shortChip = if (minutesUntil <= 1) "即将上课" else "${minutesUntil}分后上课"
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }

        builder
            .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
            .setContentTitle("$shortChip · $courseName")
            .setContentText("$startTime · ${location.ifBlank { "查看课表教室" }}")
            .setOngoing(false)
            .setAutoCancel(true)
            .setColor(0xFF2D7EFC.toInt())
            .setContentIntent(openPending)

        if (Build.VERSION.SDK_INT >= 36) {
            applyPromotedOngoing(builder, shortChip)
        }

        AppLogger.i("CLOUD", "post class capsule sdk=${Build.VERSION.SDK_INT} course=$courseName")
        runCatching { nm.notify(CLASS_NOTIFICATION_ID, builder.build()) }
            .onFailure { AppLogger.e("CLOUD", "class capsule notify failed", it) }
    }
}
