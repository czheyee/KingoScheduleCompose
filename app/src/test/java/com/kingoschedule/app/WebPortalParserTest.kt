package com.kingoschedule.app

import com.kingoschedule.app.protocol.WebPortalParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebPortalParserTest {

    @Test
    fun parsesWeeklyGridTableCourses() {
        val sampleJson = """
            [
              {
                "rows": [
                  [
                    {"text":"节次","rowSpan":1,"colSpan":1},
                    {"text":"星期一","rowSpan":1,"colSpan":1},
                    {"text":"星期二","rowSpan":1,"colSpan":1},
                    {"text":"星期三","rowSpan":1,"colSpan":1},
                    {"text":"星期四","rowSpan":1,"colSpan":1},
                    {"text":"星期五","rowSpan":1,"colSpan":1}
                  ],
                  [
                    {"text":"1-2节","rowSpan":1,"colSpan":1},
                    {"text":"林业生态学\n张老师\n1-16周\n1号教学楼302","rowSpan":1,"colSpan":1},
                    {"text":"","rowSpan":1,"colSpan":1},
                    {"text":"植物学实验\n李老师\n2-14周(双)\n实验楼B201","rowSpan":1,"colSpan":1},
                    {"text":"","rowSpan":1,"colSpan":1},
                    {"text":"","rowSpan":1,"colSpan":1}
                  ]
                ]
              }
            ]
        """.trimIndent()

        val courses = WebPortalParser.parseCoursesFromWebJson(sampleJson)
        assertEquals(2, courses.size)
        assertEquals("林业生态学", courses[0].name)
        assertEquals(1, courses[0].dayOfWeek)
        assertEquals(1, courses[0].startSection)
        assertEquals(2, courses[0].endSection)
        assertEquals("1号教学楼302", courses[0].location)
        assertEquals(listOf(2, 4, 6, 8, 10, 12, 14), courses[1].weeks)
    }

    @Test
    fun parsesGradesTable() {
        val sampleJson = """
            [
              {
                "rows": [
                  [
                    {"text":"课程名称","rowSpan":1,"colSpan":1},
                    {"text":"学分","rowSpan":1,"colSpan":1},
                    {"text":"总评成绩","rowSpan":1,"colSpan":1},
                    {"text":"课程性质","rowSpan":1,"colSpan":1}
                  ],
                  [
                    {"text":"森林培育学","rowSpan":1,"colSpan":1},
                    {"text":"3.5","rowSpan":1,"colSpan":1},
                    {"text":"92","rowSpan":1,"colSpan":1},
                    {"text":"专业必修","rowSpan":1,"colSpan":1}
                  ]
                ]
              }
            ]
        """.trimIndent()
        val grades = WebPortalParser.parseGradesFromWebJson(sampleJson, "20260")
        assertEquals(1, grades.size)
        assertEquals("森林培育学", grades[0].courseName)
        assertEquals("92", grades[0].score)
        assertTrue(grades[0].gpa > 4.0)
    }
}
