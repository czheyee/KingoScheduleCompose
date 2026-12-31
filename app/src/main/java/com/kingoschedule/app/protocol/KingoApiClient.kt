package com.kingoschedule.app.protocol

import android.content.Context
import com.kingoschedule.app.model.AcademicSemester
import com.kingoschedule.app.model.ApiEndpointConfig
import com.kingoschedule.app.model.CourseItem
import com.kingoschedule.app.model.ExamItem
import com.kingoschedule.app.model.GradeItem
import com.kingoschedule.app.model.SchoolItem
import com.kingoschedule.app.model.TimetableFetchResult
import com.kingoschedule.app.model.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

class KingoApiException(
    message: String,
    val raw: String? = null,
    cause: Throwable? = null
) : Exception(message, cause)

/**
 * 纯 Kotlin 原生 HttpURLConnection + kotlinx.serialization 实现的青果教务（喜鹊儿）客户端。
 * 请求构造、六段网关签名、AES 响应解密统一委托 XiqueerProtocol / KingoCodec，
 * 响应解析统一委托 KingoAcademicParser，与喜鹊儿 2.6.455 官方协议保持一致。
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
        KingoAcademicParser.parseSchools(decoded)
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
            throw KingoApiException(msg, decoded)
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

    suspend fun fetchTimetableSemesters(
        session: UserSession,
        config: ApiEndpointConfig
    ): List<AcademicSemester> = withContext(Dispatchers.IO) {
        val params = linkedMapOf(
            "action" to "getKb",
            "step" to "xnxq",
            "userId" to session.userId,
            "usertype" to session.userType
        )
        val body = authenticatedRequest(params, session, method = "GET")
        KingoAcademicParser.parseSemesters(body)
    }

    suspend fun fetchGradeSemesters(
        session: UserSession,
        config: ApiEndpointConfig
    ): List<AcademicSemester> = withContext(Dispatchers.IO) {
        val params = linkedMapOf(
            "action" to "getStucj",
            "step" to "xnxq",
            "userId" to session.userId,
            "usertype" to session.userType
        )
        val body = authenticatedRequest(params, session, method = "POST")
        KingoAcademicParser.parseSemesters(body)
    }

    /**
     * 拉取指定学期课表：先 GET week="" 读取当前周次/总周数/开学日期与当周课程，
     * 再逐周 GET week=N 聚合多周课程并合并。
     */
    suspend fun fetchTimetable(
        session: UserSession,
        xnxq: String,
        config: ApiEndpointConfig,
        weeksToSync: IntRange? = null
    ): TimetableFetchResult = withContext(Dispatchers.IO) {
        val firstBody = requestTimetableWeek(session, xnxq, week = "")
        val first = KingoAcademicParser.parseTimetable(firstBody, xnxq)
        val currentWeek = first.currentWeek
        val targetWeeks = weeksToSync ?: (first.firstWeek..(first.totalWeeks ?: 25))

        val allCourses = mutableListOf<CourseItem>()
        if (currentWeek != null && currentWeek in targetWeeks) {
            allCourses += first.courses
        }
        for (week in targetWeeks) {
            if (week == currentWeek) continue
            val raw = requestTimetableWeek(session, xnxq, week.toString())
            val parsed = KingoAcademicParser.parseTimetable(raw, xnxq, requestedWeek = week)
            allCourses += parsed.courses
        }
        TimetableFetchResult(
            courses = KingoAcademicParser.mergeCourses(allCourses),
            semesterCode = xnxq,
            currentWeek = first.currentWeek,
            totalWeeks = first.totalWeeks,
            firstWeek = first.firstWeek,
            startDateIso = first.startDateIso
        )
    }

    private suspend fun requestTimetableWeek(
        session: UserSession,
        xnxq: String,
        week: String
    ): String {
        val params = linkedMapOf(
            "action" to "getKb",
            "step" to "kbdetail_bz",
            "xnxq" to xnxq,
            "week" to week,
            "bjdm" to "",
            "jsdm" to "",
            "userId" to session.userId,
            "usertype" to session.userType,
            "xxdm" to session.xxdm
        )
        return authenticatedRequest(params, session, method = "GET")
    }

    suspend fun fetchGrades(
        session: UserSession,
        xnxq: String,
        effectiveOnly: Boolean,
        config: ApiEndpointConfig
    ): List<GradeItem> = withContext(Dispatchers.IO) {
        val preferred = if (effectiveOnly) "1" else "0"
        val flags = listOf(preferred, "1", "0", "").distinct()
        for (flag in flags) {
            val params = linkedMapOf(
                "action" to "getStucj",
                "step" to "detail",
                "xnxq" to xnxq,
                "flag" to flag,
                "userId" to session.userId,
                "usertype" to session.userType
            )
            val body = authenticatedRequest(params, session, method = "POST")
            val grades = KingoAcademicParser.parseGrades(body, fallbackTerm = xnxq, isEffective = effectiveOnly)
            if (grades.isNotEmpty()) return@withContext grades
        }
        emptyList()
    }

    suspend fun fetchExams(
        session: UserSession,
        xnxq: String,
        config: ApiEndpointConfig
    ): List<ExamItem> = withContext(Dispatchers.IO) {
        val params = linkedMapOf(
            "action" to "getKaoshidjs",
            "step" to "lb",
            "userId" to session.userId,
            "userType" to session.userType
        )
        val body = authenticatedRequest(params, session, method = "POST")
        KingoAcademicParser.parseExams(body, fallbackTerm = xnxq)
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
                    throw KingoApiException("服务器缓存握手失败，请重新登录", text)
                }
                handled++
                current = relogin(current) ?: throw KingoApiException("登录状态已失效，请重新登录", text)
                continue
            }
            when (XiqueerProtocol.errcodeOf(text)) {
                "-1", "-30" -> {
                    if (handled >= MAX_RELOGIN_RETRY) {
                        throw KingoApiException("登录状态已失效，请重新登录", text)
                    }
                    handled++
                    current = relogin(current) ?: throw KingoApiException("登录状态已失效，请重新登录", text)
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
        var connection: HttpURLConnection? = null
        return try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 25_000
                doInput = true
                doOutput = true
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                setRequestProperty("Accept", "*/*")
                if (!jwt.isNullOrBlank()) setRequestProperty("Authorization_kingo", jwt)
            }
            connection = conn
            conn.outputStream.use { it.write(encodedBody) }
            readResponseBody(conn)
        } catch (e: KingoApiException) {
            throw e
        } catch (e: Exception) {
            throw KingoApiException(e.message ?: "网络请求失败", null, e)
        } finally {
            connection?.disconnect()
        }
    }

    private fun getForm(url: String, form: Map<String, String>, jwt: String? = null): String {
        val encodedQuery = encodeForm(form)
        val fullUrl = if ('?' in url) "$url&$encodedQuery" else "$url?$encodedQuery"
        var connection: HttpURLConnection? = null
        return try {
            val conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 25_000
                doInput = true
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "*/*")
                if (!jwt.isNullOrBlank()) setRequestProperty("Authorization_kingo", jwt)
            }
            connection = conn
            readResponseBody(conn)
        } catch (e: KingoApiException) {
            throw e
        } catch (e: Exception) {
            throw KingoApiException(e.message ?: "网络请求失败", null, e)
        } finally {
            connection?.disconnect()
        }
    }

    private fun readResponseBody(conn: HttpURLConnection): String {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
        val contentType = conn.contentType.orEmpty()
        val charsetName = Regex("charset=([A-Za-z0-9_\\-]+)", RegexOption.IGNORE_CASE)
            .find(contentType)?.groupValues?.getOrNull(1)
        val charset = charsetName?.let { runCatching { Charset.forName(it) }.getOrNull() }
            ?: StandardCharsets.UTF_8
        val text = String(bytes, charset)
        if (code !in 200..299) {
            throw KingoApiException("HTTP $code", text)
        }
        if (text.isBlank()) {
            throw KingoApiException("服务器返回空响应", text)
        }
        return text
    }

    private fun parseJsonObjectOrThrow(raw: String, errorPrefix: String): JsonObject {
        val element = runCatching { json.parseToJsonElement(raw) }.getOrElse {
            throw KingoApiException(errorPrefix, raw, it)
        }
        return element as? JsonObject ?: throw KingoApiException(errorPrefix, raw)
    }

    private fun JsonObject.str(vararg keys: String): String {
        for (key in keys) {
            val value = this[key]
            if (value is JsonPrimitive) {
                val content = value.contentOrNull?.trim().orEmpty()
                if (content.isNotEmpty() && content != "null") return content
            }
        }
        return ""
    }

    companion object {
        private const val USER_AGENT = "okhttp/3.12.0"
        private const val MAX_RELOGIN_RETRY = 2
    }
}
