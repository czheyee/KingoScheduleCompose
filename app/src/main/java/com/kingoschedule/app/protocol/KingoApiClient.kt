package com.kingoschedule.app.protocol

import android.content.Context
import com.kingoschedule.app.model.ApiEndpointConfig
import com.kingoschedule.app.model.CourseItem
import com.kingoschedule.app.model.ExamItem
import com.kingoschedule.app.model.GradeItem
import com.kingoschedule.app.model.SchoolItem
import com.kingoschedule.app.model.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import kotlin.math.abs

class KingoApiException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * 纯 Kotlin 原生 HttpURLConnection + kotlinx.serialization 实现的青果教务（喜鹊儿）客户端。
 * 请求构造、六段网关签名、AES 响应解密统一委托 XiqueerProtocol / KingoCodec，
 * 与喜鹊儿 2.6.455 官方协议保持一致；同时兼容 JSON 与 jwApi.jsp HTML 表格响应解析。
 */
class KingoApiClient(
    private val context: Context,
    private val relogin: suspend (UserSession) -> UserSession? = { null }
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun fetchSchools(config: ApiEndpointConfig): List<SchoolItem> = withContext(Dispatchers.IO) {
        val plain = XiqueerProtocol.buildPlain(
            params = linkedMapOf(
                "appver" to XiqueerConstants.APP_VERSION,
                "action" to "getAgent",
                "xxmc" to ""
            ),
            session = null,
            context = context,
            authenticated = false
        )
        val form = XiqueerProtocol.buildForm(
            plain = plain,
            appleKey = XiqueerConstants.APPLE_KEY_DEFAULT,
            token = "00000",
            session = null
        )
        val body = postForm(config.wapControllerUrl, form)
        val decoded = XiqueerProtocol.decodeResponse(body, null)
        parseSchoolsJson(decoded)
    }

    suspend fun login(
        xxdm: String,
        schoolNameHint: String,
        loginId: String,
        password: String,
        config: ApiEndpointConfig,
        deviceModel: String = android.os.Build.MODEL ?: "Android",
        osVersion: String = android.os.Build.VERSION.RELEASE ?: "15",
        loginMode: String = "0"
    ): UserSession = withContext(Dispatchers.IO) {
        val appleKey = XiqueerConstants.APPLE_KEY_DEFAULT
        val rawParams = KingoCodec.buildLoginParams(
            xxdm = xxdm,
            loginId = loginId,
            password = password,
            appVer = XiqueerConstants.APP_VERSION,
            deviceModel = deviceModel,
            osVersion = osVersion,
            loginMode = loginMode
        )
        val form = KingoCodec.buildSignedForm(
            rawParams = rawParams,
            config = config,
            token = "00000",
            session = null
        )
        val body = postForm(config.wapControllerUrl, form)
        val decoded = XiqueerProtocol.decodeResponse(body, "getLoginInfoNew")
        val root = parseJsonObjectOrThrow(decoded, "登录接口返回格式异常")

        val flag = root.str("flag")
        val msg = root.str("msg").ifBlank { "登录失败，请检查学校代码、学号密码或协议版本配置" }
        if (flag != "0") {
            throw KingoApiException(msg)
        }

        val resolvedLoginId = loginId.trim()
        val userId = root.str("userid").ifBlank { resolvedLoginId }
        val uuid = root.str("uuid").ifBlank { XiqueerProtocol.deviceUuid(context) }
        val token = root.str("token")
        val jwt = root.str("jwt")
        val serviceUrl = root.str("serviceurl", "serviceUrl").ifBlank { config.baseUrl }

        UserSession(
            userId = userId,
            uuid = uuid,
            token = token,
            xxdm = root.str("xxdm").ifBlank { xxdm },
            xxmc = root.str("xxmc").ifBlank { schoolNameHint.ifBlank { "学校($xxdm)" } },
            xm = root.str("xm"),
            studentId = root.str("xqdlzh").ifBlank { resolvedLoginId },
            userType = root.str("usertype"),
            isDemo = false,
            loginId = resolvedLoginId,
            jwt = jwt,
            serviceUrl = serviceUrl,
            loginMode = loginMode,
            appleKey = appleKey
        )
    }

    /**
     * 拉取指定周次课表，或批量合并多周课表为学期总课表。
     */
    suspend fun fetchSemesterCourses(
        session: UserSession,
        xnxq: String,
        config: ApiEndpointConfig,
        weeksToSync: IntRange = 1..18
    ): List<CourseItem> = withContext(Dispatchers.IO) {
        // 先拉取第 1 周（很多学校的 kbdetail_bz 在单次响应中已返回每门课的完整周次串 zc，如 "1-16"）
        val firstBody = requestWeekRaw(session, xnxq, weeksToSync.first)
        val firstWeekParsed = parseCoursesPayload(firstBody, defaultWeek = weeksToSync.first)

        // 如果返回中已经携带跨周信息（存在周数 > 1 的课程），无需重复请求 18 次；否则按周聚合
        val carriesMultiWeekMetadata = firstWeekParsed.any { it.weeks.size > 1 }
        val allRaw = mutableListOf<CourseItem>()
        allRaw.addAll(firstWeekParsed)

        if (!carriesMultiWeekMetadata) {
            for (week in (weeksToSync.first + 1)..weeksToSync.last) {
                val raw = runCatching { requestWeekRaw(session, xnxq, week) }.getOrNull() ?: continue
                allRaw.addAll(parseCoursesPayload(raw, defaultWeek = week))
            }
        }

        mergeDuplicateCourses(allRaw)
    }

    suspend fun fetchGrades(
        session: UserSession,
        xnxq: String,
        effectiveOnly: Boolean,
        config: ApiEndpointConfig
    ): List<GradeItem> = withContext(Dispatchers.IO) {
        val params = linkedMapOf(
            "action" to "getStucj",
            "step" to "detail",
            "xnxq" to xnxq,
            "flag" to if (effectiveOnly) "1" else "0",
            "userId" to session.userId,
            "usertype" to session.userType
        )
        val body = authenticatedRequest(params, session, method = "POST")
        parseGradesPayload(body, fallbackTerm = xnxq, isEffective = effectiveOnly)
    }

    suspend fun fetchExams(
        session: UserSession,
        xnxq: String,
        config: ApiEndpointConfig
    ): List<ExamItem> = withContext(Dispatchers.IO) {
        // 优先 POST getKaoshidjs/lb，若为空则回退到 jwApi.jsp 内嵌考试安排模块
        val wapItems = runCatching {
            val params = linkedMapOf(
                "action" to "getKaoshidjs",
                "step" to "lb",
                "userId" to session.userId,
                "userType" to session.userType
            )
            val body = authenticatedRequest(params, session, method = "POST")
            parseExamsPayload(body, fallbackTerm = xnxq)
        }.getOrDefault(emptyList())

        if (wapItems.isNotEmpty()) return@withContext wapItems

        val webQuery = KingoCodec.buildWebApiQuery(
            session = session,
            type = "ksap",
            step = "detail",
            config = config
        )
        val htmlOrJson = getQuery(config.jwApiUrl, webQuery)
        parseExamsPayload(htmlOrJson, fallbackTerm = xnxq)
    }

    private suspend fun requestWeekRaw(
        session: UserSession,
        xnxq: String,
        week: Int
    ): String {
        val params = linkedMapOf(
            "action" to "getKb",
            "step" to "kbdetail_bz",
            "xnxq" to xnxq,
            "week" to week.toString(),
            "bjdm" to "",
            "jsdm" to "",
            "userId" to session.userId,
            "usertype" to session.userType,
            "xxdm" to session.xxdm
        )
        return authenticatedRequest(params, session, method = "GET")
    }

    // ---- 已登录业务请求：统一走 buildPlain / buildForm / decodeResponse 与重登重试 ----

    private suspend fun authenticatedRequest(
        params: LinkedHashMap<String, String>,
        session: UserSession,
        method: String = "POST"
    ): String {
        var current = session
        var handled = 0
        while (true) {
            val plain = XiqueerProtocol.buildPlain(
                params = params,
                session = current,
                context = context,
                authenticated = true
            )
            val form = XiqueerProtocol.buildForm(
                plain = plain,
                appleKey = current.appleKey.ifBlank { XiqueerConstants.APPLE_KEY_DEFAULT },
                token = current.token.ifBlank { "00000" },
                session = current
            )
            val url = endpoint(current.serviceUrl)
            val body = if (method == "GET") {
                getForm(url, form, current.jwt)
            } else {
                postForm(url, form, current.jwt)
            }
            val text = XiqueerProtocol.decodeResponse(body, params["action"])

            val newMd5 = XiqueerProtocol.cacheMd5Of(text)
            if (newMd5 != null) {
                XiqueerProtocol.saveCacheMd5(context, newMd5)
                if (handled >= MAX_RELOGIN_RETRY) {
                    throw KingoApiException("服务器缓存握手失败，请重新登录：${text.take(160)}")
                }
                handled++
                current = relogin(current) ?: throw KingoApiException("登录状态已失效，请重新登录")
                continue
            }
            when (XiqueerProtocol.errcodeOf(text)) {
                "-1", "-30" -> {
                    if (handled >= MAX_RELOGIN_RETRY) {
                        throw KingoApiException("登录状态已失效，请重新登录：${text.take(160)}")
                    }
                    handled++
                    current = relogin(current) ?: throw KingoApiException("登录状态已失效，请重新登录")
                    continue
                }
            }
            return text
        }
    }

    private fun endpoint(serviceUrl: String): String {
        val base = serviceUrl.ifBlank { XiqueerProtocol.DEFAULT_SERVICE }.trim().trimEnd('/')
        return "$base/wap/wapController.jsp"
    }

    // ---- HTTP 底层执行 ----

    private fun encodeForm(form: Map<String, String>): String =
        form.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }

    private fun postForm(url: String, form: Map<String, String>, jwt: String? = null): String {
        val encodedBody = encodeForm(form).toByteArray(StandardCharsets.UTF_8)

        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 25_000
            doInput = true
            doOutput = true
            useCaches = false
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            setRequestProperty("Accept", "application/json, text/html, */*")
            if (!jwt.isNullOrBlank()) setRequestProperty("Authorization_kingo", jwt)
        }

        return try {
            conn.outputStream.use { it.write(encodedBody) }
            readResponseBody(conn)
        } finally {
            conn.disconnect()
        }
    }

    private fun getForm(url: String, form: Map<String, String>, jwt: String? = null): String {
        val encodedQuery = encodeForm(form)
        val fullUrl = if ('?' in url) "$url&$encodedQuery" else "$url?$encodedQuery"
        val conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 25_000
            doInput = true
            useCaches = false
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json, text/html, */*")
            if (!jwt.isNullOrBlank()) setRequestProperty("Authorization_kingo", jwt)
        }
        return try {
            readResponseBody(conn)
        } finally {
            conn.disconnect()
        }
    }

    private fun getQuery(baseUrl: String, encodedQuery: String): String {
        val fullUrl = if ('?' in baseUrl) "$baseUrl&$encodedQuery" else "$baseUrl?$encodedQuery"
        val conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
            doInput = true
            useCaches = false
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json, text/html, */*")
        }
        return try {
            readResponseBody(conn)
        } finally {
            conn.disconnect()
        }
    }

    private fun readResponseBody(conn: HttpURLConnection): String {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
        val bytes = stream.use { it.readBytes() }
        val contentType = conn.contentType.orEmpty()
        val charsetName = Regex("charset=([A-Za-z0-9_\\-]+)", RegexOption.IGNORE_CASE)
            .find(contentType)?.groupValues?.getOrNull(1)
        val charset = charsetName?.let { runCatching { Charset.forName(it) }.getOrNull() }
            ?: StandardCharsets.UTF_8
        val text = String(bytes, charset).trim()
        if (code !in 200..299) {
            throw KingoApiException("HTTP $code 请求失败：${text.take(160)}")
        }
        return text
    }

    // ---- 响应解析（兼容各高校青果版本差异） ----

    internal fun parseSchoolsJson(raw: String): List<SchoolItem> {
        val element = runCatching { json.parseToJsonElement(raw) }.getOrElse {
            throw KingoApiException("学校列表解析失败：${raw.take(120)}", it)
        }
        val array: JsonArray = when (element) {
            is JsonArray -> element
            is JsonObject -> {
                val msg = element.str("msg")
                val arr = element["resultSet"] as? JsonArray
                    ?: element["data"] as? JsonArray
                    ?: element["list"] as? JsonArray
                    ?: element["schools"] as? JsonArray
                if (arr == null) {
                    throw KingoApiException(msg.ifBlank { "未获取到学校列表：${raw.take(120)}" })
                }
                arr
            }
            else -> throw KingoApiException("学校列表响应异常")
        }

        return array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val code = obj.str("xxdm", "code", "id")
            val name = obj.str("xxmc", "name")
            if (code.isBlank() || name.isBlank()) null
            else SchoolItem(
                xxdm = code,
                xxmc = name,
                pinyin = obj.str("pinyin", "py"),
                serviceUrl = obj.str("serviceUrl", "serviceurl", "url")
            )
        }
    }

    internal fun parseCoursesPayload(raw: String, defaultWeek: Int): List<CourseItem> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()

        val element = runCatching { json.parseToJsonElement(trimmed) }.getOrNull()
        if (element != null) {
            val objects = extractObjectRows(element, listOf("kb", "kbList", "list", "data", "courses"))
            return objects.mapIndexedNotNull { idx, obj ->
                val name = obj.str("kcmc", "kc", "courseName", "mc")
                if (name.isBlank()) return@mapIndexedNotNull null

                val day = parseDayOfWeek(obj.str("xq", "kcxq", "weekday", "day", "xqj")) ?: return@mapIndexedNotNull null
                val (startSec, endSec) = parseSectionRange(
                    obj.str("jcdm", "jc", "jcor", "section", "skjc"),
                    obj.str("ksjc", "startSection"),
                    obj.str("jsjc", "endSection")
                )
                val weekText = obj.str("zc", "zcdm", "zs", "weeks", "skzc")
                val parsedWeeks = parseWeekExpression(weekText).ifEmpty { listOf(defaultWeek) }
                val teacher = obj.str("rkjs", "jsxm", "teacher", "xm")
                val room = obj.str("skdd", "jsmc", "classroom", "dd", "room")
                val note = obj.str("bz", "remark", "note")

                CourseItem(
                    id = "${name}_${day}_${startSec}_${endSec}_${room}_$idx",
                    name = name,
                    teacher = teacher,
                    location = room,
                    dayOfWeek = day,
                    startSection = startSec,
                    endSection = endSec,
                    weeks = parsedWeeks,
                    weekSummary = weekText,
                    colorIndex = abs(name.hashCode()) % 8,
                    note = note
                )
            }
        }
        return emptyList()
    }

    internal fun parseGradesPayload(raw: String, fallbackTerm: String, isEffective: Boolean): List<GradeItem> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()

        val element = runCatching { json.parseToJsonElement(trimmed) }.getOrNull()
        if (element != null) {
            val objects = extractObjectRows(element, listOf("cj", "cjList", "stucj", "list", "data"))
            return objects.mapIndexedNotNull { idx, obj ->
                val courseName = obj.str("kcmc", "mc", "courseName", "kc")
                val score = obj.str("zcj", "cj", "kccj", "score", "zhcj")
                if (courseName.isBlank() && score.isBlank()) return@mapIndexedNotNull null
                val credit = obj.str("xf", "credit").toDoubleOrNull() ?: 0.0
                val gpa = obj.str("jd", "绩点", "gpa").toDoubleOrNull()
                    ?: inferGpaFromScore(score)
                val term = obj.str("xnxq", "xq", "term").ifBlank { fallbackTerm }
                val category = obj.str("kcxz", "khfs", "kclb", "category")

                GradeItem(
                    id = "${term}_${courseName}_$idx",
                    term = term,
                    courseName = courseName.ifBlank { "未命名课程" },
                    score = score.ifBlank { "--" },
                    credit = credit,
                    gpa = gpa,
                    category = category,
                    isEffective = isEffective
                )
            }
        }

        // HTML 表格兜底解析（无需 Jsoup）
        return parseHtmlTableRows(trimmed).mapIndexedNotNull { idx, cols ->
            if (cols.size < 2) return@mapIndexedNotNull null
            val name = cols.getOrNull(0).orEmpty()
            if (name.isBlank() || name.contains("课程名称") || name.contains("序号")) return@mapIndexedNotNull null
            val score = cols.getOrNull(1).orEmpty()
            val credit = cols.getOrNull(2)?.toDoubleOrNull() ?: 0.0
            GradeItem(
                id = "${fallbackTerm}_${name}_$idx",
                term = fallbackTerm,
                courseName = name,
                score = score,
                credit = credit,
                gpa = inferGpaFromScore(score),
                category = cols.getOrNull(3).orEmpty(),
                isEffective = isEffective
            )
        }
    }

    internal fun parseExamsPayload(raw: String, fallbackTerm: String): List<ExamItem> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()

        val element = runCatching { json.parseToJsonElement(trimmed) }.getOrNull()
        if (element != null) {
            val objects = extractObjectRows(element, listOf("ksap", "ksList", "list", "data", "exams"))
            return objects.mapIndexedNotNull { idx, obj ->
                val courseName = obj.str("kcmc", "mc", "courseName")
                if (courseName.isBlank()) return@mapIndexedNotNull null
                val rawTime = obj.str("kssj", "sj", "examTime", "rq")
                val (datePart, timePart) = splitExamDateTime(
                    dateHint = obj.str("ksrq", "date"),
                    combined = rawTime
                )
                ExamItem(
                    id = "${fallbackTerm}_${courseName}_$idx",
                    term = obj.str("xnxq", "term").ifBlank { fallbackTerm },
                    courseName = courseName,
                    date = datePart,
                    timeRange = timePart,
                    location = obj.str("ksdd", "jsmc", "location", "dd"),
                    seatNumber = obj.str("zwh", "seat", "seatNo"),
                    examType = obj.str("ksfs", "kslb", "examType").ifBlank { "期末考试" }
                )
            }
        }

        // jwApi.jsp HTML 表格解析
        return parseHtmlTableRows(trimmed).mapIndexedNotNull { idx, cols ->
            if (cols.size < 3) return@mapIndexedNotNull null
            val name = cols[0]
            if (name.isBlank() || name.contains("课程") || name.contains("序号")) return@mapIndexedNotNull null
            val (datePart, timePart) = splitExamDateTime("", cols.getOrNull(1).orEmpty())
            ExamItem(
                id = "${fallbackTerm}_${name}_$idx",
                term = fallbackTerm,
                courseName = name,
                date = datePart,
                timeRange = timePart,
                location = cols.getOrNull(2).orEmpty(),
                seatNumber = cols.getOrNull(3).orEmpty()
            )
        }
    }

    // ---- 辅助解析函数 ----

    private fun mergeDuplicateCourses(items: List<CourseItem>): List<CourseItem> {
        val grouped = items.groupBy {
            listOf(it.name.trim(), it.teacher.trim(), it.location.trim(), it.dayOfWeek, it.startSection, it.endSection)
        }
        return grouped.values.mapIndexed { idx, sameCourses ->
            val base = sameCourses.first()
            val mergedWeeks = sameCourses.flatMap { it.weeks }.distinct().sorted()
            base.copy(
                id = "course_${idx}_${abs(base.name.hashCode())}",
                weeks = mergedWeeks,
                weekSummary = if (sameCourses.size == 1) base.weekSummary else ""
            )
        }.sortedWith(compareBy({ it.dayOfWeek }, { it.startSection }))
    }

    private fun parseJsonObjectOrThrow(raw: String, errorPrefix: String): JsonObject {
        val el = runCatching { json.parseToJsonElement(raw) }.getOrElse {
            throw KingoApiException("$errorPrefix：${raw.take(140)}", it)
        }
        return el as? JsonObject ?: throw KingoApiException("$errorPrefix：${raw.take(140)}")
    }

    private fun extractObjectRows(element: JsonElement, candidateKeys: List<String>): List<JsonObject> {
        return when (element) {
            is JsonArray -> element.mapNotNull { it as? JsonObject }
            is JsonObject -> {
                for (key in candidateKeys) {
                    val found = element[key]
                    if (found is JsonArray) {
                        return found.mapNotNull { it as? JsonObject }
                    }
                }
                val anyArray = element.values.firstOrNull { it is JsonArray } as? JsonArray
                anyArray?.mapNotNull { it as? JsonObject } ?: emptyList()
            }
            else -> emptyList()
        }
    }

    private fun JsonObject.str(vararg keys: String): String {
        for (k in keys) {
            val v = this[k]
            if (v is JsonPrimitive) {
                val content = v.contentOrNull?.trim().orEmpty()
                if (content.isNotEmpty() && content != "null") return content
            }
        }
        return ""
    }

    private fun parseDayOfWeek(raw: String): Int? {
        val clean = raw.trim()
        clean.toIntOrNull()?.let { n ->
            return when (n) {
                in 1..7 -> n
                0 -> 7
                else -> null
            }
        }
        return when {
            "一" in clean -> 1
            "二" in clean -> 2
            "三" in clean -> 3
            "四" in clean -> 4
            "五" in clean -> 5
            "六" in clean -> 6
            "日" in clean || "天" in clean -> 7
            else -> null
        }
    }

    private fun parseSectionRange(combined: String, startHint: String, endHint: String): Pair<Int, Int> {
        val sHint = startHint.toIntOrNull()
        val eHint = endHint.toIntOrNull()
        if (sHint != null && eHint != null) {
            return sHint.coerceIn(1, 12) to maxOf(sHint, eHint).coerceIn(1, 12)
        }
        val clean = combined.trim()
        // 青果常见节次编码："0102" 或 "030405" 或 "1-2节" 或 "3,4"
        if (clean.matches(Regex("^\\d{4,8}$")) && clean.length % 2 == 0) {
            val chunks = clean.chunked(2).mapNotNull { it.toIntOrNull() }
            if (chunks.isNotEmpty()) {
                return chunks.first().coerceIn(1, 12) to chunks.last().coerceIn(1, 12)
            }
        }
        val nums = Regex("\\d+").findAll(clean).mapNotNull { it.value.toIntOrNull() }.toList()
        return if (nums.isNotEmpty()) {
            val first = nums.first().coerceIn(1, 12)
            val last = maxOf(first, nums.last()).coerceIn(1, 12)
            first to last
        } else {
            1 to 2
        }
    }

    internal fun parseWeekExpression(expr: String): List<Int> {
        if (expr.isBlank()) return emptyList()
        val result = sortedSetOf<Int>()
        val parts = expr.split(',', '，', ';', '；', ' ')
        for (part in parts) {
            if (part.isBlank()) continue
            val oddOnly = "单" in part
            val evenOnly = "双" in part
            val rangeMatch = Regex("(\\d+)\\s*[-~至]\\s*(\\d+)").find(part)
            if (rangeMatch != null) {
                val a = rangeMatch.groupValues[1].toIntOrNull() ?: continue
                val b = rangeMatch.groupValues[2].toIntOrNull() ?: continue
                for (w in minOf(a, b)..maxOf(a, b)) {
                    if (oddOnly && w % 2 == 0) continue
                    if (evenOnly && w % 2 != 0) continue
                    result.add(w)
                }
            } else {
                Regex("\\d+").findAll(part).forEach { m ->
                    m.value.toIntOrNull()?.let { w ->
                        if (!(oddOnly && w % 2 == 0) && !(evenOnly && w % 2 != 0)) {
                            result.add(w)
                        }
                    }
                }
            }
        }
        return result.toList()
    }

    private fun splitExamDateTime(dateHint: String, combined: String): Pair<String, String> {
        val dateRegex = Regex("\\d{4}[-/.年]\\d{1,2}[-/.月]\\d{1,2}日?")
        val timeRegex = Regex("\\d{1,2}:\\d{2}\\s*[-~至]\\s*\\d{1,2}:\\d{2}")
        val foundDate = dateHint.ifBlank { dateRegex.find(combined)?.value.orEmpty() }
            .replace("年", "-").replace("月", "-").replace("日", "").replace('/', '-').replace('.', '-')
        val normalizedDate = normalizeIsoDate(foundDate)
        val foundTime = timeRegex.find(combined)?.value?.replace(" ", "").orEmpty()
        return (normalizedDate.ifBlank { combined.ifBlank { "待定" } }) to (foundTime.ifBlank { "待定" })
    }

    private fun normalizeIsoDate(input: String): String {
        val m = Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$").find(input.trim()) ?: return input.trim()
        val y = m.groupValues[1]
        val mo = m.groupValues[2].padStart(2, '0')
        val d = m.groupValues[3].padStart(2, '0')
        return "$y-$mo-$d"
    }

    private fun inferGpaFromScore(score: String): Double {
        val s = score.toDoubleOrNull() ?: when (score.trim()) {
            "优秀", "优" -> 95.0
            "良好", "良" -> 85.0
            "中等", "中" -> 75.0
            "及格", "合格", "通过" -> 65.0
            else -> return 0.0
        }
        return if (s < 60.0) 0.0 else (((s - 50.0) / 10.0) * 10.0).toInt() / 10.0
    }

    private fun parseHtmlTableRows(html: String): List<List<String>> {
        if ("<tr" !in html.lowercase()) return emptyList()
        val trRegex = Regex("<tr[^>]*>(.*?)</tr>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val tdRegex = Regex("<t[dh][^>]*>(.*?)</t[dh]>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val tagStrip = Regex("<[^>]+>")
        return trRegex.findAll(html).map { tr ->
            tdRegex.findAll(tr.groupValues[1]).map { td ->
                td.groupValues[1]
                    .replace("&nbsp;", " ")
                    .replace("&amp;", "&")
                    .replace(tagStrip, " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }.toList()
        }.filter { it.isNotEmpty() }.toList()
    }

    companion object {
        private const val USER_AGENT = "okhttp/3.12.0"
        private const val MAX_RELOGIN_RETRY = 2
    }
}
