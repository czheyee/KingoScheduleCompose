package com.kingoschedule.app

import com.kingoschedule.app.export.IcsExporter
import com.kingoschedule.app.model.CourseItem
import com.kingoschedule.app.model.SemesterConfig
import org.junit.Assert.assertTrue
import org.junit.Test

class IcsExporterTest {

    @Test
    fun generateIcs_emitsValidVCalendarEventsAndAlarm() {
        val semester = SemesterConfig(
            termCode = "20260",
            termStartDateIso = "2026-09-07",
            totalWeeks = 18
        )
        val courses = listOf(
            CourseItem(
                id = "c1",
                name = "操作系统原理",
                teacher = "周老师",
                location = "信息楼 A302",
                dayOfWeek = 1,
                startSection = 1,
                endSection = 2,
                weeks = listOf(1, 2)
            )
        )
        val ics = IcsExporter.generateIcs(courses, semester, leadMinutes = 15)
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\n"))
        assertTrue(ics.contains("SUMMARY:操作系统原理\r\n"))
        assertTrue(ics.contains("LOCATION:信息楼 A302\r\n"))
        assertTrue(ics.contains("DTSTART;TZID=Asia/Shanghai:20260907T080000\r\n"))
        assertTrue(ics.contains("DTSTART;TZID=Asia/Shanghai:20260914T080000\r\n"))
        assertTrue(ics.contains("TRIGGER:-PT15M\r\n"))
        assertTrue(ics.trimEnd().endsWith("END:VCALENDAR"))
    }
}
