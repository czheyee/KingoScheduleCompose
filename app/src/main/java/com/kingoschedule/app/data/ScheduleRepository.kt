package com.kingoschedule.app.data

import android.content.Context
import com.kingoschedule.app.model.ApiEndpointConfig
import com.kingoschedule.app.model.CourseItem
import com.kingoschedule.app.model.ExamItem
import com.kingoschedule.app.model.GradeItem
import com.kingoschedule.app.model.IlifeDevice
import com.kingoschedule.app.model.IlifeOrder
import com.kingoschedule.app.model.IlifeState
import com.kingoschedule.app.model.ReminderConfig
import com.kingoschedule.app.model.SchoolItem
import com.kingoschedule.app.model.SemesterConfig
import com.kingoschedule.app.model.UserSession
import com.kingoschedule.app.model.WaterMode
import com.kingoschedule.app.protocol.XiqueerConstants
import com.kingoschedule.app.security.AesApp
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * 本地持久化与业务仓库层：保存学校列表缓存、登录会话、课表、成绩、考试、学期周次配置及上课提醒配置，
 * 并内置完整演示数据集以便离线预览所有功能。
 */
class ScheduleRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun loadEndpointConfig(): ApiEndpointConfig {
        val loaded = readJson(KEY_ENDPOINT_CONFIG) ?: ApiEndpointConfig()
        return if (loaded.appVer == "android2.5.101" || loaded.encodeKey == "op5nb9") {
            loaded.copy(
                appVer = XiqueerConstants.APP_VERSION,
                encodeKey = XiqueerConstants.APPLE_KEY_DEFAULT
            )
        } else loaded
    }

    fun saveEndpointConfig(config: ApiEndpointConfig) =
        writeJson(KEY_ENDPOINT_CONFIG, config)

    fun loadSession(): UserSession? =
        readJson(KEY_SESSION)

    fun saveSession(session: UserSession?) {
        if (session == null) {
            prefs.edit().remove(KEY_SESSION).apply()
        } else {
            writeJson(KEY_SESSION, session)
        }
    }

    fun savePassword(password: String) {
        if (password.isBlank()) {
            prefs.edit().remove(KEY_PASSWORD).apply()
        } else {
            prefs.edit().putString(KEY_PASSWORD, AesApp.encrypt(password)).apply()
        }
    }

    fun loadPassword(): String? {
        val encrypted = prefs.getString(KEY_PASSWORD, null)?.takeIf { it.isNotBlank() } ?: return null
        return runCatching { AesApp.decryptRaw(encrypted) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun clearPassword() {
        prefs.edit().remove(KEY_PASSWORD).apply()
    }

    fun loadCachedSchools(): List<SchoolItem> =
        readJson<List<SchoolItem>>(KEY_SCHOOLS).orEmpty()

    fun saveCachedSchools(schools: List<SchoolItem>) =
        writeJson(KEY_SCHOOLS, schools)

    fun loadSemesterConfig(): SemesterConfig =
        readJson(KEY_SEMESTER_CONFIG) ?: SemesterConfig()

    fun saveSemesterConfig(config: SemesterConfig) =
        writeJson(KEY_SEMESTER_CONFIG, config)

    fun loadCourses(): List<CourseItem> =
        readJson<List<CourseItem>>(KEY_COURSES).orEmpty()

    fun saveCourses(courses: List<CourseItem>) =
        writeJson(KEY_COURSES, courses)

    fun loadGrades(): List<GradeItem> =
        readJson<List<GradeItem>>(KEY_GRADES).orEmpty()

    fun saveGrades(grades: List<GradeItem>) =
        writeJson(KEY_GRADES, grades)

    fun loadExams(): List<ExamItem> =
        readJson<List<ExamItem>>(KEY_EXAMS).orEmpty()

    fun saveExams(exams: List<ExamItem>) =
        writeJson(KEY_EXAMS, exams)

    fun loadReminderConfig(): ReminderConfig =
        readJson(KEY_REMINDER) ?: ReminderConfig()

    fun saveReminderConfig(config: ReminderConfig) =
        writeJson(KEY_REMINDER, config)

    fun loadIlifeState(): IlifeState =
        readJson(KEY_ILIFE) ?: IlifeState()

    fun saveIlifeState(state: IlifeState) =
        writeJson(KEY_ILIFE, state)

    fun clearAccountData() {
        prefs.edit()
            .remove(KEY_SESSION)
            .remove(KEY_COURSES)
            .remove(KEY_GRADES)
            .remove(KEY_EXAMS)
            .remove(KEY_ILIFE)
            .remove(KEY_PASSWORD)
            .apply()
    }

    /**
     * 一键载入演示账号与真实感课表/成绩/考试数据，方便无账号或离线环境下完整测试周/日视图、ICS导出、桌面小组件与通知提醒。
     */
    fun activateDemoMode(today: LocalDate = LocalDate.now()): UserSession {
        val currentMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        // 设定当前为第 8 周
        val startMonday = currentMonday.minusWeeks(7)
        val termCode = SemesterConfig.defaultTermCode(today)

        val semester = loadSemesterConfig().copy(
            termCode = termCode,
            termStartDateIso = startMonday.toString(),
            totalWeeks = 20
        )
        saveSemesterConfig(semester)

        val session = UserSession(
            userId = "10001_2024080101",
            uuid = "demo-uuid-kingosoft-compose",
            token = "demo-token",
            xxdm = "10001",
            xxmc = "青果示范大学（演示模式）",
            xm = "演示同学",
            studentId = "2024080101",
            userType = "STU",
            isDemo = true
        )
        saveSession(session)

        val demoCourses = listOf(
            CourseItem(
                id = "demo_1",
                name = "操作系统原理",
                teacher = "周老师",
                location = "信息楼 A302",
                dayOfWeek = 1,
                startSection = 1,
                endSection = 2,
                weeks = (1..16).toList(),
                colorIndex = 0,
                note = "含内核实验课"
            ),
            CourseItem(
                id = "demo_2",
                name = "计算机网络",
                teacher = "林教授",
                location = "教二 B205",
                dayOfWeek = 1,
                startSection = 5,
                endSection = 6,
                weeks = (1..16).toList(),
                colorIndex = 1
            ),
            CourseItem(
                id = "demo_3",
                name = "编译原理与实践",
                teacher = "陈副教授",
                location = "信息楼 C410",
                dayOfWeek = 2,
                startSection = 3,
                endSection = 4,
                weeks = (1..16).toList(),
                colorIndex = 2
            ),
            CourseItem(
                id = "demo_4",
                name = "算法设计与分析",
                teacher = "王教授",
                location = "理学楼 108",
                dayOfWeek = 3,
                startSection = 1,
                endSection = 2,
                weeks = (1..16).toList(),
                colorIndex = 3
            ),
            CourseItem(
                id = "demo_5",
                name = "移动应用架构（Compose）",
                teacher = "许老师",
                location = "创新实验室 502",
                dayOfWeek = 4,
                startSection = 5,
                endSection = 7,
                weeks = (1..16).filter { it % 2 == 0 },
                colorIndex = 4,
                note = "双周实验连上3节"
            ),
            CourseItem(
                id = "demo_6",
                name = "软件逆向与安全分析",
                teacher = "赵老师",
                location = "网安楼 204",
                dayOfWeek = 5,
                startSection = 3,
                endSection = 4,
                weeks = (1..16).toList(),
                colorIndex = 5
            ),
            CourseItem(
                id = "demo_7",
                name = "大学体育（羽毛球）",
                teacher = "刘教练",
                location = "综合体育馆 1号场",
                dayOfWeek = today.dayOfWeek.value,
                startSection = 7,
                endSection = 8,
                weeks = (1..16).toList(),
                colorIndex = 6,
                note = "今日示范课程，可在桌面小组件直接预览"
            )
        )
        saveCourses(demoCourses)

        val demoGrades = listOf(
            GradeItem("g1", termCode, "数据结构与算法", "94", 4.0, 4.4, "专业必修", true),
            GradeItem("g2", termCode, "计算机组成原理", "89", 3.5, 3.9, "专业必修", true),
            GradeItem("g3", termCode, "概率论与数理统计", "91", 3.0, 4.1, "公共必修", true),
            GradeItem("g4", termCode, "Kotlin 现代软件工程", "96", 2.5, 4.6, "专业选修", true),
            GradeItem("g5", termCode, "离散数学", "86", 3.0, 3.6, "专业必修", true)
        )
        saveGrades(demoGrades)

        val demoExams = listOf(
            ExamItem(
                id = "e1",
                term = termCode,
                courseName = "操作系统原理",
                date = today.plusDays(12).toString(),
                timeRange = "09:00-11:00",
                location = "信息楼 A302",
                seatNumber = "18",
                examType = "期末闭卷"
            ),
            ExamItem(
                id = "e2",
                term = termCode,
                courseName = "计算机网络",
                date = today.plusDays(15).toString(),
                timeRange = "14:30-16:30",
                location = "教二 B205",
                seatNumber = "07",
                examType = "期末闭卷"
            ),
            ExamItem(
                id = "e3",
                term = termCode,
                courseName = "编译原理与实践",
                date = today.plusDays(19).toString(),
                timeRange = "09:00-11:00",
                location = "信息楼 C410",
                seatNumber = "26",
                examType = "期末开卷"
            )
        )
        saveExams(demoExams)

        val demoIlife = IlifeState(
            accountPhone = "138****5678",
            balanceYuan = 28.50,
            bluetoothReady = true,
            selectedMode = WaterMode.HOT,
            devices = listOf(
                IlifeDevice("d1", "6号宿舍楼 · 3层东侧饮水机", "#79804218", "空闲", isDefault = true),
                IlifeDevice("d2", "图书馆二楼茶水间饮水机", "#79810934", "空闲", isDefault = false),
                IlifeDevice("d3", "信息楼 A 座三层西饮水机", "#79808812", "空闲", isDefault = false)
            ),
            recentOrders = listOf(
                IlifeOrder("o1", "6号宿舍楼3层东", "今日 08:15", "出水 21 秒 · 开水 · 已结算", 0.32),
                IlifeOrder("o2", "图书馆二楼茶水间", "昨日 21:40", "出水 18 秒 · 温水 · 已结算", 0.26)
            )
        )
        saveIlifeState(demoIlife)

        return session
    }

    private inline fun <reified T> readJson(key: String): T? {
        val raw = prefs.getString(key, null) ?: return null
        return runCatching { json.decodeFromString<T>(raw) }.getOrNull()
    }

    private inline fun <reified T> writeJson(key: String, value: T) {
        val encoded = json.encodeToString(value)
        prefs.edit().putString(key, encoded).apply()
    }

    companion object {
        private const val PREFS_NAME = "kingo_schedule_store"
        private const val KEY_ENDPOINT_CONFIG = "endpoint_config"
        private const val KEY_SESSION = "user_session"
        private const val KEY_SCHOOLS = "cached_schools"
        private const val KEY_SEMESTER_CONFIG = "semester_config"
        private const val KEY_COURSES = "courses"
        private const val KEY_GRADES = "grades"
        private const val KEY_EXAMS = "exams"
        private const val KEY_REMINDER = "reminder_config"
        private const val KEY_ILIFE = "ilife_798_state"
        private const val KEY_PASSWORD = "pwd_enc"
    }
}
