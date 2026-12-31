package com.kingoschedule.app

import com.kingoschedule.app.model.CourseItem
import com.kingoschedule.app.protocol.KingoAcademicParser
import com.kingoschedule.app.protocol.KingoApiException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class KingoAcademicParserTest {

    @Test
    fun timetableParsesWeekDaysMetadataAndCleansClassroom() {
        val raw = """
            {
              "flag": "0",
              "zc": "8",
              "maxzc": "20",
              "minzc": "2",
              "qssj": "2026/8/31",
              "week1": [
                {"kcmc":"数据结构","rkjs":"张老师","skdd":"五号楼[[龙]五号楼5102]","jcdm":"03,04","skzs":"1-16周","dsz":"单周","sftk":"0"},
                {"kcmc":"","jcdm":"01,02"}
              ],
              "week2": [],
              "week3": [
                {"kcmc":"英语","jcxx":"5-6","skdd":"实验楼S3[[龙]2号机房S3-F101]","skzs":"2-8双","sftk":"1"}
              ],
              "week4": [],
              "week5": [],
              "week6": [],
              "week7": [{"kcmc":"体育","jcdm":"09,10","skdd":"操场","skzs":"1-8"}]
            }
        """.trimIndent()

        val result = KingoAcademicParser.parseTimetable(raw, "2026-2027-1")
        assertEquals("2026-2027-1", result.semesterCode)
        assertEquals(8, result.currentWeek)
        assertEquals(20, result.totalWeeks)
        assertEquals(2, result.firstWeek)
        assertEquals("2026-08-31", result.startDateIso)
        assertEquals(3, result.courses.size)

        val first = result.courses[0]
        assertEquals("数据结构", first.name)
        assertEquals("张老师", first.teacher)
        assertEquals("五号楼 5102", first.location)
        assertEquals(1, first.dayOfWeek)
        assertEquals(3, first.startSection)
        assertEquals(4, first.endSection)
        assertEquals((1..16).toList(), first.weeks)
        assertEquals("1-16周", first.weekSummary)
        assertEquals("单周", first.note)

        val second = result.courses[1]
        assertEquals("英语", second.name)
        assertEquals("实验楼S3 2号机房S3-F101", second.location)
        assertEquals(3, second.dayOfWeek)
        assertEquals(5, second.startSection)
        assertEquals(6, second.endSection)
        assertEquals(listOf(2, 4, 6, 8), second.weeks)
        assertTrue(second.note.contains("停课"))

        val third = result.courses[2]
        assertEquals("体育", third.name)
        assertEquals(7, third.dayOfWeek)
        assertEquals(9, third.startSection)
        assertEquals(10, third.endSection)
    }

    @Test
    fun timetableSupportsNestedAndFlatPayloadsAndRequestedWeek() {
        val nested = """
            {"flag":0,"data":{"kb":{"week2":[
              {"kcmc":"高数","jcdm":"01,02","skzs":"1-8"}
            ]}}}
        """.trimIndent()
        val nestedResult = KingoAcademicParser.parseTimetable(nested, "s")
        assertEquals("高数", nestedResult.courses.single().name)
        assertEquals(2, nestedResult.courses.single().dayOfWeek)
        assertEquals((1..8).toList(), nestedResult.courses.single().weeks)
        assertNull(nestedResult.currentWeek)

        val flat = """
            {"flag":"0","zc":"3","maxzc":"18","qssj":"20260302","kbList":[
              {"kcmc":"线性代数","rkjs":"李老师","skdd":"A101","xq":"2","jcdm":"0304","skzs":"1-18","bz":"备注"}
            ]}
        """.trimIndent()
        val flatResult = KingoAcademicParser.parseTimetable(flat, "s")
        assertEquals(3, flatResult.currentWeek)
        assertEquals(18, flatResult.totalWeeks)
        assertEquals("2026-03-02", flatResult.startDateIso)
        val flatCourse = flatResult.courses.single()
        assertEquals("线性代数", flatCourse.name)
        assertEquals(2, flatCourse.dayOfWeek)
        assertEquals(3, flatCourse.startSection)
        assertEquals(4, flatCourse.endSection)
        assertEquals("备注", flatCourse.note)

        val weekRaw = """{"flag":"0","zc":"8","maxzc":"20","week1":[{"kcmc":"数据结构","jcdm":"01,02","skzs":"1-16"}]}"""
        val requested = KingoAcademicParser.parseTimetable(weekRaw, "s", requestedWeek = 12)
        assertNull(requested.currentWeek)
        assertEquals(20, requested.totalWeeks)
        assertEquals("数据结构", requested.courses.single().name)
    }

    @Test
    fun timetableBusinessErrorAndMissingTableKeepRawResponse() {
        val flagRaw = """{"flag":"2","msg":"课表未开放"}"""
        val flagError = assertThrows(KingoApiException::class.java) {
            KingoAcademicParser.parseTimetable(flagRaw, "s")
        }
        assertEquals("课表未开放", flagError.message)
        assertEquals(flagRaw, flagError.raw)

        val emptyRaw = """{"flag":"0"}"""
        val missing = assertThrows(KingoApiException::class.java) {
            KingoAcademicParser.parseTimetable(emptyRaw, "s")
        }
        assertEquals("未找到课表数据", missing.message)
        assertEquals(emptyRaw, missing.raw)
    }

    @Test
    fun schoolsParseArrayAndWrappedContainersAndRejectEmpty() {
        val arrayRaw = """[{"xxdm":"10078","xxmc":"测试大学","pinyin":"csdx","serviceUrl":"https://example.test"}]"""
        val arraySchool = KingoAcademicParser.parseSchools(arrayRaw).single()
        assertEquals("10078", arraySchool.xxdm)
        assertEquals("测试大学", arraySchool.xxmc)
        assertEquals("csdx", arraySchool.pinyin)
        assertEquals("https://example.test", arraySchool.serviceUrl)

        for (key in listOf("resultSet", "data", "list", "schools")) {
            val raw = """{"$key":[{"xxdm":"10078","xxmc":"测试大学"}]}"""
            assertEquals("测试大学", KingoAcademicParser.parseSchools(raw).single().xxmc)
        }

        val emptyRaw = """{"resultSet":[]}"""
        val empty = assertThrows(KingoApiException::class.java) {
            KingoAcademicParser.parseSchools(emptyRaw)
        }
        assertEquals("学校列表为空", empty.message)
        assertEquals(emptyRaw, empty.raw)

        val badRaw = "not-json"
        val malformed = assertThrows(KingoApiException::class.java) {
            KingoAcademicParser.parseSchools(badRaw)
        }
        assertEquals(badRaw, malformed.raw)
    }

    @Test
    fun semestersParseWrappedArraysAndFlagError() {
        val raw = """
            {"flag":"0","xnxq":[
              {"dm":"2025-2026-2","mc":"第二学期"},
              {"dm":"2025-2026-1","mc":"第一学期","dqxq":"1"},
              {"dm":"2025-2026-2","mc":"重复"}
            ]}
        """.trimIndent()
        val list = KingoAcademicParser.parseSemesters(raw)
        assertEquals(listOf("2025-2026-2", "2025-2026-1"), list.map { it.code })
        assertEquals(listOf(false, true), list.map { it.current })
        assertEquals("第二学期", list[0].name)

        val nestedRaw = """{"flag":"0","data":{"resultSet":[{"dm":"old","mc":"旧学期","dqxq":"0"}]}}"""
        assertEquals("old", KingoAcademicParser.parseSemesters(nestedRaw).single().code)

        val flagRaw = """{"flag":"1","msg":"请先登录"}"""
        val error = assertThrows(KingoApiException::class.java) {
            KingoAcademicParser.parseSemesters(flagRaw)
        }
        assertEquals("请先登录", error.message)
        assertEquals(flagRaw, error.raw)

        val missingRaw = """{"flag":"0"}"""
        val missing = assertThrows(KingoApiException::class.java) {
            KingoAcademicParser.parseSemesters(missingRaw)
        }
        assertEquals("未找到学期列表", missing.message)
        assertEquals(missingRaw, missing.raw)
    }

    @Test
    fun gradesUseScoreGpaPriorityAndFallbackTerm() {
        val raw = """
            {"flag":"0","xscj":[
              {"kcmc":"高数","xf":"5","qmcj":"99","qzcj":"92","kscj":"80","f18837jd":"4.2","jd":"4.0","kclb":"必修","xnxq":"2025-2026-1"},
              {"kcmc":"英语","xf":"3","qzcj":"88","kscj":"70","jd":"3.3","kcsx":"选修"},
              {"kcmc":"物理","xf":"2","zpcj":"77","cj":"66","jdd":"2.5"},
              {"kcmc":"化学","xf":"1","cj":"76","kscj":"55"},
              {"kcmc":"体育","xf":"1","kscj":"优秀"}
            ]}
        """.trimIndent()
        val grades = KingoAcademicParser.parseGrades(raw, fallbackTerm = "2025-2026-2", isEffective = true)
        assertEquals(5, grades.size)

        val first = grades[0]
        assertEquals("高数", first.courseName)
        assertEquals("99", first.score)
        assertEquals(5.0, first.credit, 0.0)
        assertEquals(4.2, first.gpa, 0.0)
        assertEquals("必修", first.category)
        assertEquals("2025-2026-1", first.term)
        assertTrue(first.isEffective)

        val second = grades[1]
        assertEquals("88", second.score)
        assertEquals(3.3, second.gpa, 0.0)
        assertEquals("选修", second.category)
        assertEquals("2025-2026-2", second.term)

        assertEquals("77", grades[2].score)
        assertEquals(2.5, grades[2].gpa, 0.0)
        assertEquals("76", grades[3].score)
        assertEquals(2.6, grades[3].gpa, 0.0)
        assertEquals("优秀", grades[4].score)
        assertEquals(4.5, grades[4].gpa, 0.0)
    }

    @Test
    fun gradesEmptyTsxxFlagAndMalformedResponses() {
        assertTrue(KingoAcademicParser.parseGrades("""{"flag":"0","xscj":[]}""", "s").isEmpty())

        val noticeRaw = """{"flag":"0","tsxx":"请完成评教后查询成绩","xscj":[{"kcmc":"不应显示","kscj":"90"}]}"""
        val notice = assertThrows(KingoApiException::class.java) {
            KingoAcademicParser.parseGrades(noticeRaw, "s")
        }
        assertEquals("请完成评教后查询成绩", notice.message)
        assertEquals(noticeRaw, notice.raw)

        val flagRaw = """{"flag":"2","msg":"成绩未开放"}"""
        val flagError = assertThrows(KingoApiException::class.java) {
            KingoAcademicParser.parseGrades(flagRaw, "s")
        }
        assertEquals("成绩未开放", flagError.message)
        assertEquals(flagRaw, flagError.raw)

        val missingRaw = """{"flag":"0"}"""
        val missing = assertThrows(KingoApiException::class.java) {
            KingoAcademicParser.parseGrades(missingRaw, "s")
        }
        assertEquals("未找到成绩数据", missing.message)
        assertEquals(missingRaw, missing.raw)
    }

    @Test
    fun gradesHtmlTableFallback() {
        val html = """
            <table>
              <tr><th>课程名称</th><th>成绩</th><th>学分</th><th>类别</th></tr>
              <tr><td>高数</td><td>92</td><td>5</td><td>必修</td></tr>
            </table>
        """.trimIndent()
        val grades = KingoAcademicParser.parseGrades(html, "2025-2026-1", isEffective = false)
        assertEquals(1, grades.size)
        assertEquals("高数", grades.single().courseName)
        assertEquals("92", grades.single().score)
        assertEquals(5.0, grades.single().credit, 0.0)
        assertEquals(4.2, grades.single().gpa, 0.0)
        assertEquals("必修", grades.single().category)
        assertEquals("2025-2026-1", grades.single().term)
        assertTrue(!grades.single().isEffective)
    }

    @Test
    fun examsParseNestedStructuresWithAliasesAndFallbackTime() {
        val raw = """
            {
              "customer":{"result":[
                {"kcmc":"高数","kssj":"2025-06-15 09:00-11:00","ksdd":"A101","zwh":"12","khfs":"闭卷"},
                {"kcmc":"英语","kssjqs":"2025-06-16 14:00","kssjjs":"2025-06-16 16:00","jsmc":"B202","seat":"7","ksfs":"开卷"}
              ]},
              "sys":{"result":[
                {"kcmc":"物理","Starttime":"2025-06-17","kssjqs":"2025-06-17 09:00","kssjjs":"2025-06-17 10:30","ksdd":"C303","zwh":"3","kslb":"机考"}
              ]}
            }
        """.trimIndent()
        val exams = KingoAcademicParser.parseExams(raw, "2025-2026-2")
        assertEquals(3, exams.size)

        val first = exams[0]
        assertEquals("高数", first.courseName)
        assertEquals("2025-06-15", first.date)
        assertEquals("09:00-11:00", first.timeRange)
        assertEquals("A101", first.location)
        assertEquals("12", first.seatNumber)
        assertEquals("闭卷", first.examType)
        assertEquals("2025-2026-2", first.term)

        val second = exams[1]
        assertEquals("英语", second.courseName)
        assertEquals("2025-06-16", second.date)
        assertEquals("14:00-16:00", second.timeRange)
        assertEquals("B202", second.location)
        assertEquals("7", second.seatNumber)
        assertEquals("开卷", second.examType)

        val third = exams[2]
        assertEquals("物理", third.courseName)
        assertEquals("2025-06-17", third.date)
        assertEquals("09:00-10:30", third.timeRange)
        assertEquals("C303", third.location)
        assertEquals("3", third.seatNumber)
        assertEquals("机考", third.examType)
    }

    @Test
    fun examsHtmlTableFallbackAndFlagError() {
        val html = """
            <table>
              <tr><td>高数</td><td>2025-06-15 09:00-11:00</td><td>A101</td><td>12</td></tr>
            </table>
        """.trimIndent()
        val exams = KingoAcademicParser.parseExams(html, "2025-2026-2")
        assertEquals(1, exams.size)
        assertEquals("高数", exams.single().courseName)
        assertEquals("2025-06-15", exams.single().date)
        assertEquals("09:00-11:00", exams.single().timeRange)
        assertEquals("A101", exams.single().location)
        assertEquals("12", exams.single().seatNumber)

        val flagRaw = """{"flag":"2","msg":"考试未发布"}"""
        val error = assertThrows(KingoApiException::class.java) {
            KingoAcademicParser.parseExams(flagRaw, "s")
        }
        assertEquals("考试未发布", error.message)
        assertEquals(flagRaw, error.raw)
    }

    @Test
    fun cleanClassroomStripsBracketTagsAndDuplicateBuilding() {
        assertEquals("五号楼 5102", KingoAcademicParser.cleanClassroom("五号楼[[龙]五号楼5102]"))
        assertEquals("实验楼S3 2号机房S3-F101", KingoAcademicParser.cleanClassroom("实验楼S3[[龙]2号机房S3-F101]"))
        assertEquals("A101", KingoAcademicParser.cleanClassroom("A101"))
        assertEquals("A101", KingoAcademicParser.cleanClassroom("[龙]A101"))
        assertEquals("五号楼5102", KingoAcademicParser.cleanClassroom("五号楼[东]5102"))
        assertEquals("", KingoAcademicParser.cleanClassroom("  "))
    }

    @Test
    fun parseWeekExpressionHandlesRangesOddEvenAndLists() {
        assertEquals((1..8).toList(), KingoAcademicParser.parseWeekExpression("1-8周"))
        assertEquals(listOf(1, 3, 5), KingoAcademicParser.parseWeekExpression("1-5单周"))
        assertEquals(listOf(2, 4, 6, 8), KingoAcademicParser.parseWeekExpression("2-8双"))
        assertEquals(listOf(1, 2, 5, 6, 7, 8), KingoAcademicParser.parseWeekExpression("1,2,5-8"))
        assertTrue(KingoAcademicParser.parseWeekExpression("").isEmpty())
    }

    @Test
    fun mergeCoursesUnionsWeeksAndSortsByDayAndPeriod() {
        val monday = CourseItem(
            id = "a",
            name = "高数",
            teacher = "张老师",
            location = "A101",
            dayOfWeek = 1,
            startSection = 1,
            endSection = 2,
            weeks = listOf(1, 3),
            weekSummary = "1,3"
        )
        val mondayLater = monday.copy(id = "b", weeks = listOf(2, 3), weekSummary = "2,3")
        val tuesday = CourseItem(
            id = "c",
            name = "英语",
            teacher = "李老师",
            location = "B202",
            dayOfWeek = 2,
            startSection = 3,
            endSection = 4,
            weeks = listOf(1),
            weekSummary = "1"
        )
        val merged = KingoAcademicParser.mergeCourses(listOf(tuesday, monday, mondayLater))
        assertEquals(2, merged.size)
        assertEquals("高数", merged[0].name)
        assertEquals(1, merged[0].dayOfWeek)
        assertEquals(listOf(1, 2, 3), merged[0].weeks)
        assertEquals("", merged[0].weekSummary)
        assertEquals("英语", merged[1].name)
        assertEquals(2, merged[1].dayOfWeek)
        assertEquals("1", merged[1].weekSummary)
        assertNotNull(merged[0].id)
    }
}
