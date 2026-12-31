package com.kingoschedule.app.export

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.kingoschedule.app.model.CourseItem
import com.kingoschedule.app.model.SemesterConfig
import java.io.File
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * 标准 RFC 5545 (.ics) iCalendar 日历文件导出器。
 * 导出后可直接分享至 OPPO ColorOS 系统日历、iOS 日历或 Google Calendar 导入全学期课程与课前提醒。
 */
object IcsExporter {

    private val dtLocalFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun generateIcs(
        courses: List<CourseItem>,
        semester: SemesterConfig,
        leadMinutes: Int = 15,
        calendarName: String = "青果课表 (${semester.termCode})"
    ): String {
        val sb = StringBuilder()
        val nowStamp = LocalDateTime.now().format(dtLocalFormatter)

        sb.appendLine("BEGIN:VCALENDAR")
        sb.appendLine("VERSION:2.0")
        sb.appendLine("PRODID:-//KingoScheduleCompose//ColorOS17//CN")
        sb.appendLine("CALSCALE:GREGORIAN")
        sb.appendLine("METHOD:PUBLISH")
        sb.appendLine("X-WR-CALNAME:${escapeText(calendarName)}")
        sb.appendLine("X-WR-TIMEZONE:Asia/Shanghai")

        for (course in courses) {
            val startClock = semester.sectionTimes.getOrNull(course.startSection - 1)?.startTime ?: "08:00"
            val endClock = semester.sectionTimes.getOrNull(course.endSection - 1)?.endTime ?: "09:40"
            val startLocalTime = runCatching { LocalTime.parse(startClock, timeFormatter) }.getOrElse { LocalTime.of(8, 0) }
            val endLocalTime = runCatching { LocalTime.parse(endClock, timeFormatter) }.getOrElse { LocalTime.of(9, 40) }
            val activeWeeks = course.weeks.ifEmpty { (1..semester.totalWeeks).toList() }

            for (week in activeWeeks) {
                val date = semester.dateFor(week, course.dayOfWeek)
                val dtStart = LocalDateTime.of(date, startLocalTime).format(dtLocalFormatter)
                val dtEnd = LocalDateTime.of(date, endLocalTime).format(dtLocalFormatter)
                val uid = "${course.id}_w${week}_${semester.termCode}@kingoschedule.app"
                val desc = buildString {
                    append("第 $week 周 · 第 ${course.startSection}-${course.endSection} 节")
                    if (course.teacher.isNotBlank()) append("\\n教师：${course.teacher}")
                    if (course.note.isNotBlank()) append("\\n备注：${course.note}")
                }

                sb.appendLine("BEGIN:VEVENT")
                sb.appendLine("UID:$uid")
                sb.appendLine("DTSTAMP:${nowStamp}Z")
                sb.appendLine("DTSTART;TZID=Asia/Shanghai:$dtStart")
                sb.appendLine("DTEND;TZID=Asia/Shanghai:$dtEnd")
                sb.appendLine("SUMMARY:${escapeText(course.name)}")
                if (course.location.isNotBlank()) {
                    sb.appendLine("LOCATION:${escapeText(course.location)}")
                }
                sb.appendLine("DESCRIPTION:${escapeText(desc)}")
                if (leadMinutes > 0) {
                    sb.appendLine("BEGIN:VALARM")
                    sb.appendLine("ACTION:DISPLAY")
                    sb.appendLine("DESCRIPTION:${escapeText("即将上课：${course.name} @${course.location}")}")
                    sb.appendLine("TRIGGER:-PT${leadMinutes}M")
                    sb.appendLine("END:VALARM")
                }
                sb.appendLine("END:VEVENT")
            }
        }

        sb.appendLine("END:VCALENDAR")
        return sb.toString().replace("\n", "\r\n")
    }

    fun shareIcsFile(context: Context, icsContent: String, fileName: String) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeText(icsContent, Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/calendar"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "青果课表日历导出")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "导入系统日历或分享 .ics 文件").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun escapeText(raw: String): String =
        raw.replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace("\r\n", "\\n")
            .replace("\n", "\\n")
}
