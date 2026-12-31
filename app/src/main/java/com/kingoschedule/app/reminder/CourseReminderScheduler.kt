package com.kingoschedule.app.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kingoschedule.app.MainActivity
import com.kingoschedule.app.data.ScheduleRepository
import com.kingoschedule.app.protocol.Ilife798ApiClient
import com.kingoschedule.app.widget.CourseAppWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

object CourseReminderScheduler {

    private const val WORK_NAME = "kingo_course_reminder_periodic"
    private const val CHANNEL_ID = "kingo_class_reminder_channel"
    private const val NOTIFICATION_ID = 17001

    fun schedulePeriodicChecks(context: Context) {
        ensureChannel(context)
        val request = PeriodicWorkRequestBuilder<CourseReminderWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun cancelChecks(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "上课前实时提醒",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "在上课前提前提醒课程名称、节次与教室地点"
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun postNotification(context: Context, title: String, body: String) {
        ensureChannel(context)
        val openIntent = Intent(context, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notif)
        }
    }
}

class CourseReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = ScheduleRepository(applicationContext)
        val reminder = repo.loadReminderConfig()
        CourseAppWidgetProvider.updateAllWidgets(applicationContext)
        if (!reminder.enabled) return Result.success()

        val semester = repo.loadSemesterConfig()
        val today = LocalDate.now()
        val now = LocalTime.now()
        val week = semester.computeCurrentWeek(today)
        val dayOfWeek = today.dayOfWeek.value
        val fmt = DateTimeFormatter.ofPattern("HH:mm")

        val upcoming = repo.loadCourses()
            .filter { it.dayOfWeek == dayOfWeek && it.isScheduledInWeek(week) }
            .sortedBy { it.startSection }
            .firstOrNull { course ->
                val startStr = semester.sectionTimes.getOrNull(course.startSection - 1)?.startTime ?: return@firstOrNull false
                val startTime = runCatching { LocalTime.parse(startStr, fmt) }.getOrNull() ?: return@firstOrNull false
                val minsUntil = Duration.between(now, startTime).toMinutes()
                minsUntil in 0..reminder.leadMinutes.toLong()
            }

        if (upcoming != null) {
            val notifyKey = "${today}_${upcoming.id}_${upcoming.startSection}"
            if (reminder.lastNotifiedKey != notifyKey) {
                val startStr = semester.sectionTimes.getOrNull(upcoming.startSection - 1)?.startTime.orEmpty()
                val startTime = runCatching { LocalTime.parse(startStr, fmt) }.getOrNull()
                val minsUntil = if (startTime != null) Duration.between(now, startTime).toMinutes().coerceAtLeast(0L) else reminder.leadMinutes.toLong()
                FluidCloudNotifier.showUpcomingClassCapsule(
                    context = applicationContext,
                    courseName = upcoming.name,
                    location = upcoming.location,
                    startTime = startStr,
                    minutesUntil = minsUntil
                )
                repo.saveReminderConfig(reminder.copy(lastNotifiedKey = notifyKey))
            }
        }
        return Result.success()
    }
}

class CourseReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == FluidCloudNotifier.ACTION_STOP_WATER_FROM_CLOUD) {
            FluidCloudNotifier.cancelWaterDispensingCapsule(context)
            val deviceId = intent.getStringExtra(FluidCloudNotifier.EXTRA_DEVICE_ID).orEmpty()
            val repo = ScheduleRepository(context)
            val token = repo.loadIlifeState().token
            if (token.isNotBlank() && deviceId.isNotBlank()) {
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    runCatching { Ilife798ApiClient().stopDevice(token, deviceId) }
                    pendingResult.finish()
                }
            }
            onCloudStopWaterRequested?.invoke()
            return
        }
        val repo = ScheduleRepository(context)
        if (repo.loadReminderConfig().enabled) {
            CourseReminderScheduler.schedulePeriodicChecks(context)
        }
        CourseAppWidgetProvider.updateAllWidgets(context)
    }

    companion object {
        @Volatile
        var onCloudStopWaterRequested: (() -> Unit)? = null
    }
}
