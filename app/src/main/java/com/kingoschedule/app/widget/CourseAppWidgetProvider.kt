package com.kingoschedule.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.kingoschedule.app.MainActivity
import com.kingoschedule.app.R
import com.kingoschedule.app.data.ScheduleRepository
import java.time.LocalDate

/**
 * ColorOS 17 白色光场风格桌面「今日课表」小组件。
 */
class CourseAppWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (widgetId in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, widgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_WIDGET) {
            updateAllWidgets(context)
        }
    }

    companion object {
        const val ACTION_REFRESH_WIDGET = "com.kingoschedule.app.ACTION_REFRESH_WIDGET"
        private val WEEKDAY_CN = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, CourseAppWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isNotEmpty()) {
                for (id in ids) {
                    updateSingleWidget(context, manager, id)
                }
            }
        }

        private fun updateSingleWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val repo = ScheduleRepository(context)
            val semester = repo.loadSemesterConfig()
            val courses = repo.loadCourses()
            val today = LocalDate.now()
            val week = semester.computeCurrentWeek(today)
            val dayOfWeek = today.dayOfWeek.value

            val todayCourses = courses
                .filter { it.dayOfWeek == dayOfWeek && it.isScheduledInWeek(week) }
                .sortedBy { it.startSection }

            val bodyText = if (todayCourses.isEmpty()) {
                "今日无排课，祝学习愉快"
            } else {
                todayCourses.take(4).joinToString("\n") { c ->
                    val startClock = semester.sectionTimes.getOrNull(c.startSection - 1)?.startTime ?: "${c.startSection}节"
                    val loc = if (c.location.isNotBlank()) " · ${c.location}" else ""
                    "$startClock  ${c.name}$loc"
                }
            }

            val openIntent = Intent(context, MainActivity::class.java)
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val views = RemoteViews(context.packageName, R.layout.widget_today_courses).apply {
                setTextViewText(R.id.widget_title, "今日课表 · ${WEEKDAY_CN[dayOfWeek - 1]}")
                setTextViewText(R.id.widget_subtitle, "第 $week 周")
                setTextViewText(R.id.widget_body, bodyText)
                setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            }
            manager.updateAppWidget(widgetId, views)
        }
    }
}
