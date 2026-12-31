package com.kingoschedule.app.model

import com.kingoschedule.app.protocol.XiqueerConstants
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

@Serializable
data class ApiEndpointConfig(
    val baseUrl: String = "https://api.xiqueer.com/manager",
    val appVer: String = "2.6.455",
    val encodeKey: String = "yt6n78",
    val portalUrl: String = "https://www.hnfvc.edu.cn"
) {
    val wapControllerUrl: String
        get() = "${baseUrl.trimEnd('/')}/wap/wapController.jsp"

    val jwApiUrl: String
        get() = "${baseUrl.trimEnd('/')}/wap/jwApi.jsp"
}

@Serializable
data class SchoolItem(
    val xxdm: String,
    val xxmc: String,
    val pinyin: String = "",
    val serviceUrl: String = ""
)

@Serializable
data class UserSession(
    val userId: String,
    val uuid: String,
    val token: String,
    val xxdm: String,
    val xxmc: String,
    val xm: String,
    val studentId: String,
    val userType: String = "STU",
    val isDemo: Boolean = false,
    val loginId: String = "",
    val jwt: String = "",
    val serviceUrl: String = "",
    val loginMode: String = "0",
    val appleKey: String = XiqueerConstants.APPLE_KEY_DEFAULT
)

@Serializable
data class AcademicSemester(
    val code: String,
    val name: String,
    val current: Boolean = false
)

data class TimetableFetchResult(
    val courses: List<CourseItem>,
    val semesterCode: String,
    val currentWeek: Int? = null,
    val totalWeeks: Int? = null,
    val firstWeek: Int = 1,
    val startDateIso: String? = null
)

@Serializable
data class CourseItem(
    val id: String,
    val name: String,
    val teacher: String = "",
    val location: String = "",
    val dayOfWeek: Int, // 1 = 周一 ... 7 = 周日
    val startSection: Int, // 1..12
    val endSection: Int, // 1..12
    val weeks: List<Int>, // e.g. [1, 2, 3, ..., 16]
    val weekSummary: String = "",
    val colorIndex: Int = 0,
    val note: String = ""
) {
    fun isScheduledInWeek(week: Int): Boolean = weeks.isEmpty() || week in weeks

    fun formattedWeekRange(): String {
        if (weekSummary.isNotBlank()) return weekSummary
        if (weeks.isEmpty()) return "全学期"
        val sorted = weeks.distinct().sorted()
        if (sorted.size == 1) return "第${sorted.first()}周"
        val isContiguous = sorted.zipWithNext().all { (a, b) -> b - a == 1 }
        if (isContiguous) return "${sorted.first()}-${sorted.last()}周"
        val isOdd = sorted.zipWithNext().all { (a, b) -> b - a == 2 } && sorted.first() % 2 == 1
        if (isOdd) return "${sorted.first()}-${sorted.last()}周(单)"
        val isEven = sorted.zipWithNext().all { (a, b) -> b - a == 2 } && sorted.first() % 2 == 0
        if (isEven) return "${sorted.first()}-${sorted.last()}周(双)"
        return sorted.joinToString(",") + "周"
    }
}

@Serializable
data class SectionTime(
    val section: Int,
    val startTime: String, // HH:mm
    val endTime: String    // HH:mm
)

@Serializable
data class SemesterConfig(
    val termCode: String = defaultTermCode(),
    val termStartDateIso: String = defaultTermStartMonday().toString(),
    val totalWeeks: Int = 20,
    val sectionTimes: List<SectionTime> = defaultSectionTimes()
) {
    fun termStartMonday(): LocalDate {
        val parsed = runCatching { LocalDate.parse(termStartDateIso) }.getOrElse { defaultTermStartMonday() }
        return parsed.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }

    fun computeCurrentWeek(today: LocalDate = LocalDate.now()): Int {
        val startMonday = termStartMonday()
        val diffWeeks = ChronoUnit.WEEKS.between(startMonday, today).toInt() + 1
        return diffWeeks.coerceIn(1, totalWeeks)
    }

    fun dateFor(week: Int, dayOfWeek: Int): LocalDate {
        return termStartMonday()
            .plusWeeks((week - 1).toLong())
            .plusDays((dayOfWeek - 1).coerceIn(0, 6).toLong())
    }

    companion object {
        fun defaultTermCode(today: LocalDate = LocalDate.now()): String {
            // 青果 / 喜鹊儿学期编码：2025-2026-1 / 2025-2026-2
            val startYear = if (today.monthValue >= 8) today.year else today.year - 1
            val term = if (today.monthValue >= 8 || today.monthValue == 1) 1 else 2
            return "$startYear-${startYear + 1}-$term"
        }

        fun defaultTermStartMonday(today: LocalDate = LocalDate.now()): LocalDate {
            val approxStart = when {
                today.monthValue >= 8 -> LocalDate.of(today.year, 9, 1)
                today.monthValue == 1 -> LocalDate.of(today.year - 1, 9, 1)
                else -> LocalDate.of(today.year, 2, 24)
            }
            return approxStart.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        }

        fun defaultSectionTimes(): List<SectionTime> = listOf(
            SectionTime(1, "08:00", "08:45"),
            SectionTime(2, "08:55", "09:40"),
            SectionTime(3, "10:00", "10:45"),
            SectionTime(4, "10:55", "11:40"),
            SectionTime(5, "14:00", "14:45"),
            SectionTime(6, "14:55", "15:40"),
            SectionTime(7, "16:00", "16:45"),
            SectionTime(8, "16:55", "17:40"),
            SectionTime(9, "19:00", "19:45"),
            SectionTime(10, "19:55", "20:40"),
            SectionTime(11, "20:50", "21:35"),
            SectionTime(12, "21:45", "22:30")
        )
    }
}

@Serializable
data class GradeItem(
    val id: String,
    val term: String,
    val courseName: String,
    val score: String,
    val credit: Double = 0.0,
    val gpa: Double = 0.0,
    val category: String = "",
    val isEffective: Boolean = true
) {
    val numericScore: Double?
        get() = score.toDoubleOrNull() ?: when (score.trim()) {
            "优秀", "优" -> 95.0
            "良好", "良" -> 85.0
            "中等", "中" -> 75.0
            "及格", "合格", "通过" -> 65.0
            "不及格", "不合格" -> 50.0
            else -> null
        }
}

@Serializable
data class ExamItem(
    val id: String,
    val term: String,
    val courseName: String,
    val date: String,      // YYYY-MM-DD or raw text
    val timeRange: String, // e.g. 09:00-11:00
    val location: String,
    val seatNumber: String = "",
    val examType: String = "期末考试"
)

@Serializable
data class ReminderConfig(
    val enabled: Boolean = false,
    val leadMinutes: Int = 15,
    val lastNotifiedKey: String = ""
)

@Serializable
enum class WaterMode(val label: String, val pricePerSec: Double) {
    HOT("开水 98°C", 0.015),
    WARM("温水 45°C", 0.012),
    COLD("常温直饮", 0.008)
}

@Serializable
data class IlifeDevice(
    val id: String,
    val name: String,
    val deviceCode: String,
    val statusText: String = "空闲",
    val isDefault: Boolean = false,
    val online: Boolean = true,
    val running: Boolean = false,
    val address: String = "",
    val endpointName: String = "",
    val bmac: String = ""
)

@Serializable
data class IlifeOrder(
    val id: String,
    val deviceName: String,
    val timeLabel: String,
    val detail: String,
    val amountYuan: Double
)

@Serializable
data class IlifeState(
    val accountPhone: String = "",
    val token: String = "",
    val uid: String = "",
    val userName: String = "",
    val balanceYuan: Double = 0.0,
    val bluetoothReady: Boolean = true,
    val selectedMode: WaterMode = WaterMode.HOT,
    val devices: List<IlifeDevice> = emptyList(),
    val recentOrders: List<IlifeOrder> = emptyList(),
    val lastSyncTime: String = ""
) {
    val isLoggedIn: Boolean
        get() = token.isNotBlank()
}

