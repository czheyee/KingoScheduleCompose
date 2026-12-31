package com.kingoschedule.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kingoschedule.app.data.ScheduleRepository
import com.kingoschedule.app.debug.AppLogger
import com.kingoschedule.app.device.BleNearbyDevice
import com.kingoschedule.app.device.IlifeBleClient
import com.kingoschedule.app.device.IlifeBleManager
import com.kingoschedule.app.device.IlifeHex
import com.kingoschedule.app.model.ApiEndpointConfig
import com.kingoschedule.app.model.CourseItem
import com.kingoschedule.app.model.ExamItem
import com.kingoschedule.app.model.GradeItem
import com.kingoschedule.app.model.IlifeDevice
import com.kingoschedule.app.model.IlifeOrder
import com.kingoschedule.app.model.IlifeState
import com.kingoschedule.app.model.ReminderConfig
import com.kingoschedule.app.model.SchoolItem
import com.kingoschedule.app.model.SectionTime
import com.kingoschedule.app.model.SemesterConfig
import com.kingoschedule.app.model.UserSession
import com.kingoschedule.app.model.WaterMode
import com.kingoschedule.app.protocol.Ilife798ApiClient
import com.kingoschedule.app.protocol.IlifeApiException
import com.kingoschedule.app.protocol.KingoApiClient
import com.kingoschedule.app.protocol.WebPortalParser
import com.kingoschedule.app.reminder.CourseReminderReceiver
import com.kingoschedule.app.reminder.CourseReminderScheduler
import com.kingoschedule.app.reminder.FluidCloudNotifier
import com.kingoschedule.app.ui.components.AppTab
import com.kingoschedule.app.widget.CourseAppWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.random.Random

data class DispensingStatus(
    val active: Boolean = false,
    val deviceId: String = "",
    val deviceName: String = "",
    val mode: WaterMode = WaterMode.HOT,
    val elapsedSeconds: Int = 0,
    val estimatedCostYuan: Double = 0.0,
    val isLiveRemote: Boolean = false
)

data class AppUiState(
    val session: UserSession? = null,
    val endpointConfig: ApiEndpointConfig = ApiEndpointConfig(),
    val schools: List<SchoolItem> = emptyList(),
    val semester: SemesterConfig = SemesterConfig(),
    val courses: List<CourseItem> = emptyList(),
    val grades: List<GradeItem> = emptyList(),
    val exams: List<ExamItem> = emptyList(),
    val reminder: ReminderConfig = ReminderConfig(),
    val ilife: IlifeState = IlifeState(),
    val dispensing: DispensingStatus = DispensingStatus(),
    val selectedTab: AppTab = AppTab.TIMETABLE,
    val selectedWeek: Int = 1,
    val selectedDayOfWeek: Int = LocalDate.now().dayOfWeek.value,
    val isWeekView: Boolean = true,
    val showNonCurrentWeekCourses: Boolean = false,
    val effectiveGradesOnly: Boolean = true,
    val showWebPortal: Boolean = false,
    val ilifeLoading: Boolean = false,
    val ilifeCaptchaBytes: ByteArray? = null,
    val ilifeCaptchaSeed: Double = 0.0,
    val bleScanning: Boolean = false,
    val nearbyBleDevices: List<BleNearbyDevice> = emptyList(),
    val isLoading: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = ScheduleRepository(application)
    private val kingoApi = KingoApiClient(application) { oldSession -> reloginSession(oldSession) }
    private val ilifeApi = Ilife798ApiClient()
    private val bleManager = IlifeBleManager(application)
    private val bleClient = IlifeBleClient(application, viewModelScope)

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private var dispensingJob: Job? = null

    init {
        AppLogger.i("APP", "MainViewModel initialized, 798LoggedIn=${_uiState.value.ilife.isLoggedIn}")
        CourseReminderReceiver.onCloudStopWaterRequested = {
            viewModelScope.launch {
                stopDispensing()
            }
        }
        if (_uiState.value.ilife.isLoggedIn) {
            refreshIlifeData(silent = true)
        }
        viewModelScope.launch {
            bleClient.events.collect { event ->
                when (event) {
                    is IlifeBleClient.Event.Frame -> {
                        val ack = event.ack
                        val did = _uiState.value.dispensing.deviceId
                        if (ack != null) {
                            val text = when {
                                ack.success -> "设备确认：ok"
                                ack.inUse -> "设备正在使用，请先结算"
                                else -> "设备应答：code=${ack.code}"
                            }
                            _uiState.update { it.copy(statusMessage = text) }
                        }
                        val token = _uiState.value.ilife.token
                        if (token.isNotBlank() && did.isNotBlank()) {
                            viewModelScope.launch(Dispatchers.IO) {
                                runCatching {
                                    ilifeApi.reportFrame(token, did, IlifeHex.bytesToHex(event.frame.raw))
                                }
                            }
                        }
                    }
                    is IlifeBleClient.Event.Failed -> {
                        _uiState.update { it.copy(errorMessage = "蓝牙失败：${event.reason}") }
                    }
                    else -> Unit
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        bleManager.stopScan()
        bleClient.close()
        dispensingJob?.cancel()
        CourseReminderReceiver.onCloudStopWaterRequested = null
    }

    private fun loadInitialState(): AppUiState {
        val semester = repo.loadSemesterConfig()
        val currentWeek = semester.computeCurrentWeek()
        val ilife = repo.loadIlifeState().copy(bluetoothReady = bleManager.isBluetoothEnabled())
        return AppUiState(
            session = repo.loadSession(),
            endpointConfig = repo.loadEndpointConfig(),
            schools = repo.loadCachedSchools().ifEmpty { defaultSchoolPresets() },
            semester = semester,
            courses = repo.loadCourses(),
            grades = repo.loadGrades(),
            exams = repo.loadExams(),
            reminder = repo.loadReminderConfig(),
            ilife = ilife,
            selectedWeek = currentWeek,
            selectedDayOfWeek = LocalDate.now().dayOfWeek.value
        )
    }

    fun selectTab(tab: AppTab) = _uiState.update { it.copy(selectedTab = tab) }
    fun selectWeek(week: Int) = _uiState.update { it.copy(selectedWeek = week.coerceIn(1, it.semester.totalWeeks)) }
    fun selectDay(day: Int) = _uiState.update { it.copy(selectedDayOfWeek = day.coerceIn(1, 7)) }
    fun setWeekView(weekView: Boolean) = _uiState.update { it.copy(isWeekView = weekView) }
    fun toggleShowNonCurrentWeek() = _uiState.update { it.copy(showNonCurrentWeekCourses = !it.showNonCurrentWeekCourses) }
    fun clearMessages() = _uiState.update { it.copy(statusMessage = null, errorMessage = null) }

    // ---- 河南林业职业学院 / 网页教务智能导入 ----

    fun openWebPortal() = _uiState.update { it.copy(showWebPortal = true) }
    fun closeWebPortal() = _uiState.update { it.copy(showWebPortal = false) }

    fun savePortalUrl(url: String) {
        val updated = _uiState.value.endpointConfig.copy(portalUrl = url.trim())
        repo.saveEndpointConfig(updated)
        _uiState.update { it.copy(endpointConfig = updated) }
    }

    private fun ensureWebPortalSession(): UserSession {
        val existing = _uiState.value.session
        if (existing != null) return existing
        val created = UserSession(
            userId = "hnfvc_web",
            uuid = "web-portal-session",
            token = "web-portal",
            xxdm = "14481",
            xxmc = "河南林业职业学院",
            xm = "林职同学",
            studentId = "网页教务已导入",
            userType = "STU",
            isDemo = true
        )
        repo.saveSession(created)
        return created
    }

    fun importCoursesFromWebJson(rawJson: String) {
        val parsed = WebPortalParser.parseCoursesFromWebJson(rawJson)
        if (parsed.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "当前页面未检测到课表表格，请先点开「我的课表 / 学期理论课表」页面再点击提取") }
            return
        }
        val session = ensureWebPortalSession()
        repo.saveCourses(parsed)
        _uiState.update {
            it.copy(
                session = session,
                courses = parsed,
                showWebPortal = false,
                selectedTab = AppTab.TIMETABLE,
                statusMessage = "已成功从教务网页导入 ${parsed.size} 门课程"
            )
        }
        refreshHomeWidget()
    }

    fun importGradesFromWebJson(rawJson: String) {
        val parsed = WebPortalParser.parseGradesFromWebJson(rawJson, _uiState.value.semester.termCode)
        if (parsed.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "当前页面未检测到成绩表格，请先点开「成绩查询」页面再点击提取") }
            return
        }
        val session = ensureWebPortalSession()
        repo.saveGrades(parsed)
        _uiState.update {
            it.copy(
                session = session,
                grades = parsed,
                showWebPortal = false,
                selectedTab = AppTab.GRADES,
                statusMessage = "已成功从教务网页导入 ${parsed.size} 条成绩记录"
            )
        }
    }

    fun importExamsFromWebJson(rawJson: String) {
        val parsed = WebPortalParser.parseExamsFromWebJson(rawJson, _uiState.value.semester.termCode)
        if (parsed.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "当前页面未检测到考试安排表格，请先点开「考试安排」页面再点击提取") }
            return
        }
        val session = ensureWebPortalSession()
        repo.saveExams(parsed)
        _uiState.update {
            it.copy(
                session = session,
                exams = parsed,
                showWebPortal = false,
                selectedTab = AppTab.GRADES,
                statusMessage = "已成功从教务网页导入 ${parsed.size} 场考试安排"
            )
        }
    }

    fun enterDirectLocalMode() {
        val session = ensureWebPortalSession()
        _uiState.update {
            it.copy(
                session = session,
                selectedTab = AppTab.TIMETABLE,
                statusMessage = "已进入「河南林业职业学院」工作台，可随时导入课表或使用慧生活 798"
            )
        }
    }

    fun updateEndpointConfig(config: ApiEndpointConfig) {
        repo.saveEndpointConfig(config)
        _uiState.update { it.copy(endpointConfig = config, statusMessage = "已保存接口与教务地址配置") }
    }

    fun fetchSchoolsFromServer() {
        val config = _uiState.value.endpointConfig
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching { kingoApi.fetchSchools(config) }
                .onSuccess { fetched ->
                    if (fetched.isNotEmpty()) {
                        val merged = (fetched + defaultSchoolPresets()).distinctBy { it.xxdm }
                        repo.saveCachedSchools(merged)
                        _uiState.update {
                            it.copy(schools = merged, isLoading = false, statusMessage = "已加载 ${merged.size} 所学校")
                        }
                    } else {
                        _uiState.update { it.copy(isLoading = false, errorMessage = "接口未返回列表，请直接使用「网页教务登录并导入」") }
                    }
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = "${e.message}（推荐使用上方「网页教务登录导入」）") }
                }
        }
    }

    fun login(xxdm: String, schoolName: String, studentId: String, password: String) {
        val config = _uiState.value.endpointConfig
        if (xxdm.isBlank() || studentId.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(errorMessage = "请完整填写学校代码、学号与密码，或点击「网页登录教务并导入」") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                kingoApi.login(
                    xxdm = xxdm,
                    schoolNameHint = schoolName,
                    loginId = studentId,
                    password = password,
                    config = config
                )
            }.onSuccess { session ->
                repo.savePassword(password)
                repo.saveSession(session)
                _uiState.update {
                    it.copy(session = session, isLoading = false, statusMessage = "登录成功，正在同步课表…")
                }
                syncAcademicData()
            }.onFailure { e ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "${e.message ?: "直连失败"}。请点击「网页登录教务并导入」直接从河南林业职业学院教务网页同步。"
                    )
                }
            }
        }
    }

    private suspend fun reloginSession(oldSession: UserSession): UserSession? {
        val password = repo.loadPassword() ?: return null
        val config = _uiState.value.endpointConfig
        val loginId = oldSession.loginId.ifBlank { oldSession.studentId }
        return runCatching {
            kingoApi.login(
                xxdm = oldSession.xxdm,
                schoolNameHint = oldSession.xxmc,
                loginId = loginId,
                password = password,
                config = config,
                loginMode = oldSession.loginMode.ifBlank { "0" }
            )
        }.onSuccess { newSession ->
            repo.saveSession(newSession)
            _uiState.update { it.copy(session = newSession) }
        }.getOrNull()
    }

    fun activateDemoMode() {
        val session = repo.activateDemoMode()
        val semester = repo.loadSemesterConfig()
        _uiState.update {
            it.copy(
                session = session.copy(xxmc = "河南林业职业学院（演示）"),
                semester = semester,
                courses = repo.loadCourses(),
                grades = repo.loadGrades(),
                exams = repo.loadExams(),
                ilife = repo.loadIlifeState(),
                selectedWeek = semester.computeCurrentWeek(),
                selectedDayOfWeek = LocalDate.now().dayOfWeek.value,
                selectedTab = AppTab.TIMETABLE,
                statusMessage = "已进入演示模式（也可在「生活」页登录真实 798 账号）",
                errorMessage = null
            )
        }
        refreshHomeWidget()
    }

    fun syncAcademicData() {
        val state = _uiState.value
        val session = state.session ?: return
        if (session.isDemo || session.token == "web-portal") {
            _uiState.update { it.copy(showWebPortal = true) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val config = state.endpointConfig
            val timetableSemesters = runCatching { kingoApi.fetchTimetableSemesters(session, config) }
                .getOrDefault(emptyList())
            val selectedSemester = timetableSemesters.firstOrNull { it.code == state.semester.termCode }
                ?: timetableSemesters.firstOrNull { it.current }
                ?: timetableSemesters.firstOrNull()
            val term = selectedSemester?.code ?: state.semester.termCode
            val timetableResult = runCatching { kingoApi.fetchTimetable(session, term, config) }
            val gradesResult = runCatching { kingoApi.fetchGrades(session, term, state.effectiveGradesOnly, config) }
            val examsResult = runCatching { kingoApi.fetchExams(session, term, config) }

            val timetable = timetableResult.getOrNull()
            val newCourses = timetable?.courses ?: state.courses
            val newGrades = gradesResult.getOrElse { state.grades }
            val newExams = examsResult.getOrElse { state.exams }
            val updatedSemester = state.semester.copy(
                termCode = term,
                termStartDateIso = timetable?.startDateIso?.takeIf { it.isNotBlank() }
                    ?: state.semester.termStartDateIso,
                totalWeeks = timetable?.totalWeeks?.coerceIn(1, 30) ?: state.semester.totalWeeks
            )

            repo.saveSemesterConfig(updatedSemester)
            repo.saveCourses(newCourses)
            repo.saveGrades(newGrades)
            repo.saveExams(newExams)

            val err = timetableResult.exceptionOrNull()?.message
                ?: gradesResult.exceptionOrNull()?.message
                ?: examsResult.exceptionOrNull()?.message
            val currentWeek = timetable?.currentWeek?.coerceIn(1, updatedSemester.totalWeeks)
                ?: updatedSemester.computeCurrentWeek()

            _uiState.update {
                it.copy(
                    semester = updatedSemester,
                    selectedWeek = currentWeek,
                    courses = newCourses,
                    grades = newGrades,
                    exams = newExams,
                    isLoading = false,
                    statusMessage = if (err == null) "已同步 ${newCourses.size} 门课程、${newGrades.size} 条成绩、${newExams.size} 场考试" else null,
                    errorMessage = err
                )
            }
            refreshHomeWidget()
        }
    }

    fun toggleEffectiveGrades(effectiveOnly: Boolean) {
        _uiState.update { it.copy(effectiveGradesOnly = effectiveOnly) }
        val state = _uiState.value
        val session = state.session ?: return
        if (!session.isDemo && session.token != "web-portal") {
            viewModelScope.launch {
                _uiState.update { it.copy(isLoading = true) }
                runCatching {
                    kingoApi.fetchGrades(session, state.semester.termCode, effectiveOnly, state.endpointConfig)
                }.onSuccess { list ->
                    repo.saveGrades(list)
                    _uiState.update { it.copy(grades = list, isLoading = false) }
                }.onFailure { e ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = e.message) }
                }
            }
        }
    }

    fun addManualCourse(
        name: String,
        teacher: String,
        location: String,
        dayOfWeek: Int,
        startSection: Int,
        endSection: Int,
        startWeek: Int,
        endWeek: Int
    ) {
        if (name.isBlank()) return
        val newItem = CourseItem(
            id = "manual_${System.currentTimeMillis()}",
            name = name.trim(),
            teacher = teacher.trim(),
            location = location.trim(),
            dayOfWeek = dayOfWeek.coerceIn(1, 7),
            startSection = startSection.coerceIn(1, 12),
            endSection = maxOf(startSection, endSection).coerceIn(1, 12),
            weeks = (minOf(startWeek, endWeek)..maxOf(startWeek, endWeek)).toList(),
            colorIndex = abs(name.hashCode()) % 8
        )
        val updated = (_uiState.value.courses + newItem).sortedWith(compareBy({ it.dayOfWeek }, { it.startSection }))
        repo.saveCourses(updated)
        _uiState.update { it.copy(courses = updated, statusMessage = "已添加课程「${newItem.name}」") }
        refreshHomeWidget()
    }

    fun deleteCourse(courseId: String) {
        val updated = _uiState.value.courses.filterNot { it.id == courseId }
        repo.saveCourses(updated)
        _uiState.update { it.copy(courses = updated, statusMessage = "已删除该课程") }
        refreshHomeWidget()
    }

    fun updateSemesterConfig(termCode: String, termStartDateIso: String) {
        val updated = _uiState.value.semester.copy(
            termCode = termCode.trim().ifBlank { _uiState.value.semester.termCode },
            termStartDateIso = termStartDateIso.trim().ifBlank { _uiState.value.semester.termStartDateIso }
        )
        repo.saveSemesterConfig(updated)
        _uiState.update {
            it.copy(
                semester = updated,
                selectedWeek = updated.computeCurrentWeek(),
                statusMessage = "已更新学期设置（当前第 ${updated.computeCurrentWeek()} 周）"
            )
        }
        refreshHomeWidget()
    }

    fun updateSectionTimes(newSectionTimes: List<SectionTime>) {
        if (newSectionTimes.isEmpty()) return
        val normalized = newSectionTimes.mapIndexed { idx, st ->
            st.copy(section = idx + 1)
        }
        val updated = _uiState.value.semester.copy(sectionTimes = normalized)
        repo.saveSemesterConfig(updated)
        _uiState.update {
            it.copy(
                semester = updated,
                statusMessage = "已保存自定义作息时间表（共 ${normalized.size} 节）"
            )
        }
        refreshHomeWidget()
    }

    // ---- 真实慧生活 798（https://i.ilife798.com/） + 扫码 + BLE ----

    fun refreshIlifeCaptcha() {
        viewModelScope.launch {
            val seed = Random.nextDouble(0.1, 0.999999)
            val ts = System.currentTimeMillis()
            runCatching { ilifeApi.fetchCaptcha(seed, ts) }
                .onSuccess { bytes ->
                    _uiState.update {
                        it.copy(ilifeCaptchaBytes = bytes, ilifeCaptchaSeed = seed)
                    }
                }
                .onFailure { e ->
                    _uiState.update { it.copy(errorMessage = e.message ?: "获取图形验证码失败") }
                }
        }
    }

    fun sendIlifeSmsCode(phone: String, captcha: String) {
        if (phone.trim().length < 11) {
            _uiState.update { it.copy(errorMessage = "请输入 11 位慧生活 798 手机号") }
            return
        }
        if (captcha.isBlank()) {
            _uiState.update { it.copy(errorMessage = "请先输入图形验证码") }
            return
        }
        val seed = _uiState.value.ilifeCaptchaSeed
        viewModelScope.launch {
            _uiState.update { it.copy(ilifeLoading = true, errorMessage = null) }
            runCatching { ilifeApi.sendSmsCode(seed, phone, captcha) }
                .onSuccess {
                    _uiState.update { it.copy(ilifeLoading = false, statusMessage = "短信验证码已发送至 $phone") }
                }
                .onFailure { e ->
                    _uiState.update { it.copy(ilifeLoading = false, errorMessage = e.message ?: "发送短信验证码失败") }
                    refreshIlifeCaptcha()
                }
        }
    }

    fun loginIlifeWithSms(phone: String, smsCode: String) {
        if (phone.isBlank() || smsCode.isBlank()) {
            _uiState.update { it.copy(errorMessage = "请输入手机号与短信验证码") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(ilifeLoading = true, errorMessage = null) }
            runCatching { ilifeApi.loginWithSms(phone, smsCode) }
                .onSuccess { res ->
                    onIlifeLoginSucceeded(phone.trim(), res.token, res.uid)
                }
                .onFailure { e ->
                    _uiState.update { it.copy(ilifeLoading = false, errorMessage = e.message ?: "短信登录失败") }
                }
        }
    }

    fun loginIlifeWithPassword(phone: String, password: String) {
        if (phone.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(errorMessage = "请输入手机号与密码") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(ilifeLoading = true, errorMessage = null) }
            runCatching { ilifeApi.loginWithPassword(phone, password) }
                .onSuccess { res ->
                    onIlifeLoginSucceeded(phone.trim(), res.token, res.uid)
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(
                            ilifeLoading = false,
                            errorMessage = "${e.message ?: "密码登录失败"}（若服务端要求短信验证，请切换至短信验证码登录）"
                        )
                    }
                }
        }
    }

    private fun onIlifeLoginSucceeded(phone: String, token: String, uid: String) {
        val next = _uiState.value.ilife.copy(
            accountPhone = phone,
            token = token,
            uid = uid,
            bluetoothReady = bleManager.isBluetoothEnabled()
        )
        repo.saveIlifeState(next)
        _uiState.update { it.copy(ilife = next, ilifeLoading = false, statusMessage = "慧生活 798 登录成功，正在同步设备与余额…") }
        refreshIlifeData(silent = false)
    }

    fun refreshIlifeData(silent: Boolean = false) {
        val current = _uiState.value.ilife
        if (!current.isLoggedIn) {
            if (!silent) _uiState.update { it.copy(errorMessage = "请先登录慧生活 798 账号") }
            return
        }
        viewModelScope.launch {
            if (!silent) _uiState.update { it.copy(ilifeLoading = true, errorMessage = null) }
            try {
                val wallet = runCatching { ilifeApi.fetchWalletSnapshot(current.token) }.getOrNull()
                val devices = ilifeApi.fetchDevices(current.token)
                val balance = wallet?.balanceYuan ?: current.balanceYuan
                val orders = runCatching { ilifeApi.fetchOrders(current.token) }.getOrDefault(current.recentOrders)

                val prevDefaultId = current.devices.firstOrNull { it.isDefault }?.id
                val normalizedDevices = if (prevDefaultId != null && devices.any { it.id == prevDefaultId }) {
                    devices.map { it.copy(isDefault = it.id == prevDefaultId) }
                } else {
                    devices
                }
                val nowStr = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
                val updated = current.copy(
                    userName = wallet?.userName?.ifBlank { current.userName } ?: current.userName,
                    accountPhone = wallet?.phone?.ifBlank { current.accountPhone } ?: current.accountPhone,
                    balanceYuan = balance,
                    bluetoothReady = bleManager.isBluetoothEnabled(),
                    devices = normalizedDevices,
                    recentOrders = orders,
                    lastSyncTime = nowStr
                )
                repo.saveIlifeState(updated)
                _uiState.update {
                    it.copy(
                        ilife = updated,
                        ilifeLoading = false,
                        statusMessage = if (!silent) "已同步 ${updated.devices.size} 台设备，余额 ¥${"%.2f".format(updated.balanceYuan)}" else it.statusMessage
                    )
                }
            } catch (e: IlifeApiException) {
                if (e.authExpired) {
                    logoutIlife("慧生活 798 登录凭证已过期，请重新登录")
                } else if (!silent) {
                    _uiState.update { it.copy(ilifeLoading = false, errorMessage = e.message) }
                }
            } catch (e: Exception) {
                if (!silent) {
                    _uiState.update { it.copy(ilifeLoading = false, errorMessage = e.message ?: "同步 798 数据失败") }
                }
            }
        }
    }

    fun logoutIlife(message: String = "已退出慧生活 798 账号") {
        dispensingJob?.cancel()
        bleClient.close()
        FluidCloudNotifier.cancelWaterDispensingCapsule(getApplication())
        val token = _uiState.value.ilife.token
        if (token.isNotBlank()) {
            viewModelScope.launch(Dispatchers.IO) { runCatching { ilifeApi.logout(token) } }
        }
        val cleared = IlifeState(bluetoothReady = bleManager.isBluetoothEnabled())
        repo.saveIlifeState(cleared)
        _uiState.update {
            it.copy(
                ilife = cleared,
                dispensing = DispensingStatus(),
                ilifeLoading = false,
                statusMessage = message
            )
        }
    }

    fun selectWaterMode(mode: WaterMode) {
        val updated = _uiState.value.ilife.copy(selectedMode = mode)
        repo.saveIlifeState(updated)
        _uiState.update { it.copy(ilife = updated) }
    }

    fun selectDefaultDevice(deviceId: String) {
        val updated = _uiState.value.ilife.copy(
            devices = _uiState.value.ilife.devices.map { it.copy(isDefault = it.id == deviceId) }
        )
        repo.saveIlifeState(updated)
        _uiState.update { it.copy(ilife = updated, statusMessage = "已切换常用饮水机") }
    }

    fun bindDeviceFromQr(qrContent: String) {
        val deviceId = ilifeApi.extractDeviceIdFromQr(qrContent)
        AppLogger.i("QR", "Scanned raw='${qrContent.take(80)}' -> deviceId='$deviceId'")
        if (deviceId.isBlank()) {
            _uiState.update { it.copy(errorMessage = "未从二维码中识别到有效饮水机编号") }
            return
        }
        bindNewWaterDevice(name = "扫码设备 $deviceId", deviceCode = deviceId)
    }

    fun bindNewWaterDevice(name: String, deviceCode: String) {
        val cleanId = deviceCode.trim().removePrefix("#")
        if (cleanId.isBlank()) return
        val ilife = _uiState.value.ilife
        if (ilife.isLoggedIn) {
            viewModelScope.launch {
                _uiState.update { it.copy(ilifeLoading = true, errorMessage = null) }
                runCatching { ilifeApi.fetchDevice(ilife.token, cleanId) }
                    .onSuccess { fetched ->
                        if (fetched == null) {
                            _uiState.update { it.copy(ilifeLoading = false, errorMessage = "未查询到设备 #$cleanId") }
                            return@onSuccess
                        }
                        val cur = _uiState.value.ilife
                        val hadSame = cur.devices.any { it.id == fetched.id }
                        val merged = if (hadSame) {
                            cur.devices.map { existing ->
                                if (existing.id == fetched.id) {
                                    fetched.copy(
                                        name = fetched.name.ifBlank { existing.name },
                                        isDefault = existing.isDefault
                                    )
                                } else existing
                            }
                        } else {
                            cur.devices + fetched.copy(isDefault = cur.devices.isEmpty())
                        }
                        val updated = cur.copy(devices = merged)
                        repo.saveIlifeState(updated)
                        _uiState.update {
                            it.copy(
                                ilife = updated,
                                ilifeLoading = false,
                                statusMessage = "已绑定设备 ${fetched.name.ifBlank { "#${fetched.id}" }}"
                            )
                        }
                        refreshIlifeData(silent = true)
                    }
                    .onFailure { e ->
                        _uiState.update { it.copy(ilifeLoading = false, errorMessage = e.message ?: "绑定设备失败") }
                    }
            }
            return
        }
        val newDevice = IlifeDevice(
            id = cleanId,
            name = name.trim().ifBlank { "饮水机 #$cleanId" },
            deviceCode = "#$cleanId",
            statusText = "空闲",
            isDefault = ilife.devices.isEmpty()
        )
        val updated = ilife.copy(devices = ilife.devices + newDevice)
        repo.saveIlifeState(updated)
        _uiState.update { it.copy(ilife = updated, statusMessage = "已本地添加设备「${newDevice.name}」") }
    }

    fun startBleScan() {
        _uiState.update { it.copy(bleScanning = true, nearbyBleDevices = emptyList(), errorMessage = null) }
        bleManager.startScan(
            durationMs = 8_000L,
            onUpdate = { list ->
                _uiState.update { it.copy(nearbyBleDevices = list) }
            },
            onFinished = { list ->
                _uiState.update {
                    it.copy(
                        bleScanning = false,
                        nearbyBleDevices = list,
                        statusMessage = if (list.isEmpty()) "附近未发现广播中的蓝牙水控设备" else "发现 ${list.size} 台附近蓝牙设备"
                    )
                }
            },
            onError = { err ->
                _uiState.update { it.copy(bleScanning = false, errorMessage = err) }
            }
        )
    }

    fun stopBleScan() {
        bleManager.stopScan()
        _uiState.update { it.copy(bleScanning = false) }
    }

    fun startDispensing() {
        val ilife = _uiState.value.ilife
        val device = ilife.devices.firstOrNull { it.isDefault } ?: ilife.devices.firstOrNull()
        if (device == null) {
            _uiState.update { it.copy(errorMessage = "请先扫码或输入编号绑定一台慧生活 798 饮水机") }
            return
        }
        if (ilife.isLoggedIn) {
            viewModelScope.launch {
                _uiState.update { it.copy(ilifeLoading = true, errorMessage = null) }
                try {
                    val detail = runCatching { ilifeApi.fetchDevice(ilife.token, device.id) }.getOrNull()
                    val target = if (detail != null) {
                        device.copy(
                            name = detail.name.ifBlank { device.name },
                            bmac = detail.bmac,
                            online = detail.online,
                            running = detail.running,
                            address = detail.address.ifBlank { device.address },
                            endpointName = detail.endpointName.ifBlank { device.endpointName }
                        )
                    } else device
                    val hex = ilifeApi.startDevice(ilife.token, target.id)
                    if (!hex.isNullOrBlank()) {
                        _uiState.update { it.copy(statusMessage = "正在连接蓝牙饮水机 ${target.name}…") }
                        val connected = bleClient.connect(target.id, target.bmac.takeIf { it.isNotBlank() })
                        if (!connected) {
                            runCatching { ilifeApi.stopDevice(ilife.token, target.id) }
                            throw IllegalStateException("蓝牙连接失败，指令未下发，请确认饮水机在附近并开启蓝牙")
                        }
                        bleClient.writePayload(hex)
                    }
                    beginDispensingTracking(target, isLiveRemote = true)
                } catch (e: Exception) {
                    bleClient.close()
                    _uiState.update { it.copy(ilifeLoading = false, errorMessage = e.message ?: "启动饮水机失败") }
                }
            }
        } else {
            if (ilife.balanceYuan <= 0.1) {
                _uiState.update { it.copy(errorMessage = "请先登录真实慧生活 798 账号后再启停饮水机") }
                return
            }
            beginDispensingTracking(device, isLiveRemote = false)
        }
    }

    private fun beginDispensingTracking(device: IlifeDevice, isLiveRemote: Boolean) {
        dispensingJob?.cancel()
        val mode = _uiState.value.ilife.selectedMode
        val ctx = getApplication<Application>()
        _uiState.update {
            it.copy(
                ilifeLoading = false,
                dispensing = DispensingStatus(
                    active = true,
                    deviceId = device.id,
                    deviceName = device.name,
                    mode = mode,
                    elapsedSeconds = 0,
                    estimatedCostYuan = 0.0,
                    isLiveRemote = isLiveRemote
                ),
                statusMessage = if (isLiveRemote) "已下发远程出水指令：${device.name}" else "演示模式出水：${device.name}"
            )
        }
        FluidCloudNotifier.showWaterDispensingCapsule(ctx, device.id, device.name, 0, 0.0)

        dispensingJob = viewModelScope.launch {
            var sec = 0
            while (true) {
                delay(1000L)
                sec += 1
                var cost = _uiState.value.dispensing.estimatedCostYuan
                if (isLiveRemote) {
                    if (sec % 2 == 0) {
                        val token = _uiState.value.ilife.token
                        val runtime = runCatching { ilifeApi.fetchDeviceRuntime(token, device.id) }.getOrNull()
                        if (runtime != null) {
                            cost = runtime.totalOutYuan
                            if (!runtime.running && sec >= 4) {
                                _uiState.update { it.copy(dispensing = it.dispensing.copy(elapsedSeconds = sec, estimatedCostYuan = cost)) }
                                finishDispensingCleanup(remoteAlreadyStopped = true)
                                break
                            }
                        }
                    }
                } else {
                    cost = ((sec * mode.pricePerSec) * 100).toInt() / 100.0
                }
                _uiState.update {
                    it.copy(dispensing = it.dispensing.copy(elapsedSeconds = sec, estimatedCostYuan = cost))
                }
                FluidCloudNotifier.showWaterDispensingCapsule(ctx, device.id, device.name, sec, cost)
            }
        }
    }

    fun stopDispensing() {
        val d = _uiState.value.dispensing
        if (!d.active) return
        dispensingJob?.cancel()
        dispensingJob = null
        bleClient.close()

        if (d.isLiveRemote && _uiState.value.ilife.isLoggedIn) {
            val token = _uiState.value.ilife.token
            viewModelScope.launch {
                runCatching { ilifeApi.stopDevice(token, d.deviceId) }
                finishDispensingCleanup(remoteAlreadyStopped = true)
            }
        } else {
            finishDispensingCleanup(remoteAlreadyStopped = false)
        }
    }

    private fun finishDispensingCleanup(remoteAlreadyStopped: Boolean) {
        val d = _uiState.value.dispensing
        bleClient.close()
        FluidCloudNotifier.cancelWaterDispensingCapsule(getApplication())
        if (remoteAlreadyStopped) {
            _uiState.update {
                it.copy(
                    dispensing = DispensingStatus(active = false),
                    statusMessage = "已停止出水，正在刷新 798 账单与余额…"
                )
            }
            refreshIlifeData(silent = true)
        } else {
            val cost = maxOf(0.05, d.estimatedCostYuan)
            val nowTime = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
            val newOrder = IlifeOrder(
                id = "ord_${System.currentTimeMillis()}",
                deviceName = d.deviceName,
                timeLabel = "今日 $nowTime",
                detail = "出水 ${d.elapsedSeconds} 秒 · ${d.mode.label} · 演示结算",
                amountYuan = cost
            )
            val cur = _uiState.value.ilife
            val nextBalance = maxOf(0.0, ((cur.balanceYuan - cost) * 100).toInt() / 100.0)
            val updated = cur.copy(
                balanceYuan = nextBalance,
                recentOrders = listOf(newOrder) + cur.recentOrders.take(15)
            )
            repo.saveIlifeState(updated)
            _uiState.update {
                it.copy(
                    ilife = updated,
                    dispensing = DispensingStatus(active = false),
                    statusMessage = "已结束出水并结算 ¥${"%.2f".format(cost)}"
                )
            }
        }
    }

    // ---- 提醒、流体云与桌面小组件 ----

    fun toggleReminder(enabled: Boolean) {
        val updated = _uiState.value.reminder.copy(enabled = enabled)
        repo.saveReminderConfig(updated)
        _uiState.update { it.copy(reminder = updated) }
        val ctx = getApplication<Application>()
        if (enabled) {
            CourseReminderScheduler.schedulePeriodicChecks(ctx)
            _uiState.update { it.copy(statusMessage = "已开启课前 ${updated.leadMinutes} 分钟流体云提醒") }
        } else {
            CourseReminderScheduler.cancelChecks(ctx)
            _uiState.update { it.copy(statusMessage = "已关闭课前自动提醒") }
        }
    }

    fun sendTestClassNotification() {
        val ctx = getApplication<Application>()
        val firstCourse = _uiState.value.courses.firstOrNull()
        FluidCloudNotifier.showUpcomingClassCapsule(
            context = ctx,
            courseName = firstCourse?.name ?: "林业生态学基础",
            location = firstCourse?.location?.ifBlank { "1号教学楼 302" } ?: "1号教学楼 302",
            startTime = _uiState.value.semester.sectionTimes.firstOrNull()?.startTime ?: "08:00",
            minutesUntil = 15
        )
        _uiState.update { it.copy(statusMessage = "已推送一条系统流体云上课提醒胶囊（请在状态栏查看）") }
    }

    fun refreshHomeWidget() {
        CourseAppWidgetProvider.updateAllWidgets(getApplication())
    }

    fun logout() {
        dispensingJob?.cancel()
        bleManager.stopScan()
        FluidCloudNotifier.cancelWaterDispensingCapsule(getApplication())
        repo.clearAccountData()
        _uiState.update {
            it.copy(
                session = null,
                courses = emptyList(),
                grades = emptyList(),
                exams = emptyList(),
                ilife = IlifeState(bluetoothReady = bleManager.isBluetoothEnabled()),
                dispensing = DispensingStatus(),
                showWebPortal = false,
                statusMessage = "已退出当前账号"
            )
        }
        refreshHomeWidget()
    }

    private fun defaultSchoolPresets(): List<SchoolItem> = listOf(
        SchoolItem("14481", "河南林业职业学院", "henanlinyezheyexueyuan", "https://www.hnfvc.edu.cn"),
        SchoolItem("10459", "郑州大学", "zhengzhoudaxue"),
        SchoolItem("10475", "河南大学", "henandaxue"),
        SchoolItem("10001", "青果示范大学（演示）", "qingguoshifandaxue")
    )
}
