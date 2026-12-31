package com.kingoschedule.app.protocol

import com.kingoschedule.app.debug.AppLogger
import com.kingoschedule.app.model.IlifeDevice
import com.kingoschedule.app.model.IlifeOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class IlifeApiException(message: String, val authExpired: Boolean = false) : Exception(message)

data class IlifeLoginResult(val token: String, val uid: String)

data class IlifeUserProfile(val uid: String, val name: String, val phone: String)

data class IlifeDeviceRuntime(
    val deviceId: String,
    val online: Boolean,
    val running: Boolean,
    val totalOutYuan: Double,
    val velocity: Double,
    val statusCode: Int
)

/**
 * 慧生活 798 真实直连客户端（https://i.ilife798.com/）。
 * 支持图形验证码获取、短信验证码登录、密码登录、常用饮水机拉取、钱包余额、消费账单、
 * 远程启停与实时出水状态轮询、扫码绑定设备。
 */
class Ilife798ApiClient {

    private val baseUrl = "https://i.ilife798.com/"
    private val clientVersion = "3.1.11"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val orderTimeFmt = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault())

    suspend fun fetchCaptcha(seed: Double, timestamp: Long): ByteArray = withContext(Dispatchers.IO) {
        val url = buildUrl("api/v1/captcha/", mapOf("s" to seed.toString(), "r" to timestamp.toString()))
        AppLogger.i("798", "GET captcha seed=$seed")
        val conn = openConnection(url, method = "GET", token = null)
        try {
            IlifeServerClock.syncFromDateHeader(conn.getHeaderField("Date"))
            val code = conn.responseCode
            if (code !in 200..299) {
                AppLogger.e("798", "captcha HTTP $code")
                throw IlifeApiException("获取图形验证码失败 (HTTP $code)")
            }
            val bytes = conn.inputStream.use { it.readBytes() }
            AppLogger.i("798", "captcha OK (${bytes.size} bytes)")
            bytes
        } finally {
            conn.disconnect()
        }
    }

    suspend fun sendSmsCode(seed: Double, phone: String, captcha: String) = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("s", seed)
            put("authCode", captcha.trim())
            put("un", phone.trim())
        }
        postJson("api/v1/acc/login/code", body = body, token = null)
    }

    suspend fun loginWithSms(phone: String, smsCode: String): IlifeLoginResult = withContext(Dispatchers.IO) {
        val cleanPhone = phone.trim()
        val cleanCode = smsCode.trim()
        val sign = Ilife798Signer.loginSign(cleanPhone, cleanCode, IlifeServerClock.nowMs())
        val body = buildJsonObject {
            put("authCode", cleanCode)
            put("un", cleanPhone)
        }
        val root = postJson("api/v1/acc/login", query = mapOf("sign" to sign), body = body, token = null)
        parseLoginResult(root)
    }

    suspend fun loginWithPassword(phone: String, password: String): IlifeLoginResult = withContext(Dispatchers.IO) {
        val cleanPhone = phone.trim()
        val cleanPwd = password.trim()
        val sign = Ilife798Signer.passwordLoginSign(cleanPhone, cleanPwd, IlifeServerClock.nowMs())
        val body = buildJsonObject {
            put("pwd", cleanPwd)
            put("un", cleanPhone)
        }
        val root = postJson("api/v1/acc/login", query = mapOf("sign" to sign), body = body, token = null)
        parseLoginResult(root)
    }

    private fun parseLoginResult(root: JsonObject): IlifeLoginResult {
        val al = root.obj("data")?.obj("al") ?: throw IlifeApiException("登录响应缺少账号凭证")
        val token = al.str("token")
        val uid = al.str("uid")
        if (token.isBlank()) throw IlifeApiException("登录响应缺少 token")
        return IlifeLoginResult(token = token, uid = uid)
    }

    suspend fun fetchUserProfile(token: String): IlifeUserProfile? = withContext(Dispatchers.IO) {
        val data = getJson("api/v1/acc/view-info", token = token).obj("data") ?: return@withContext null
        IlifeUserProfile(
            uid = data.str("id"),
            name = data.str("name"),
            phone = data.str("pn")
        )
    }

    suspend fun fetchDevices(token: String): List<IlifeDevice> = withContext(Dispatchers.IO) {
        val data = getJson("api/v1/ui/app/master", token = token).obj("data") ?: return@withContext emptyList()
        val favos = data.arr("favos") ?: return@withContext emptyList()
        favos.mapIndexedNotNull { idx, el ->
            val o = el.asObj() ?: return@mapIndexedNotNull null
            val id = o.str("id")
            if (id.isBlank()) return@mapIndexedNotNull null
            val ep = o.obj("ep")
            val addr = o.obj("addr")
            val gene = o.obj("gene")
            val online = o.int("status", 0) == 1
            val geneStatus = gene?.int("status", 99) ?: 99
            val running = geneStatus != 99
            IlifeDevice(
                id = id,
                name = o.str("name").ifBlank { ep?.str("name").orEmpty().ifBlank { "饮水机 $id" } },
                deviceCode = "#${id.takeLast(8)}",
                statusText = when {
                    !online -> "离线"
                    running -> "使用中"
                    else -> "空闲"
                },
                isDefault = idx == 0,
                online = online,
                running = running,
                address = addr?.str("detail").orEmpty(),
                endpointName = ep?.str("name").orEmpty()
            )
        }
    }

    suspend fun fetchDeviceRuntime(token: String, deviceId: String): IlifeDeviceRuntime = withContext(Dispatchers.IO) {
        val root = getJson(
            "api/v1/ui/app/dev/status",
            query = mapOf("did" to deviceId, "more" to "true"),
            token = token
        )
        val device = root.obj("data")?.obj("device")
        val gene = device?.obj("gene")
        val statusCode = gene?.int("status", 99) ?: 99
        IlifeDeviceRuntime(
            deviceId = device?.str("id").orEmpty().ifBlank { deviceId },
            online = device?.int("status", 0) == 1,
            running = statusCode != 99,
            totalOutYuan = gene?.dbl("out", 0.0) ?: 0.0,
            velocity = gene?.dbl("vel", 0.0) ?: 0.0,
            statusCode = statusCode
        )
    }

    suspend fun fetchBalanceYuan(token: String): Double = withContext(Dispatchers.IO) {
        val data = getJson("api/v1/acc/wallet/owner", query = mapOf("all" to "true"), token = token).obj("data")
            ?: return@withContext 0.0
        val aw = data.obj("aw")
        if (aw != null) {
            val t = if (aw.containsKey("total")) aw.dbl("total", 0.0) else aw.dbl("balance", 0.0)
            if (t > 0.0) return@withContext t
        }
        val eps = data.arr("eps")
        if (eps != null && eps.isNotEmpty()) {
            val sum = eps.sumOf { el ->
                val o = el.asObj() ?: return@sumOf 0.0
                if (o.containsKey("total")) o.dbl("total", 0.0) else o.dbl("balance", 0.0)
            }
            if (sum > 0.0) return@withContext sum
        }
        data.dbl("total", 0.0)
    }

    suspend fun fetchOrders(token: String, size: Int = 20): List<IlifeOrder> = withContext(Dispatchers.IO) {
        val root = getJson(
            "api/v1/bill/lst-owner",
            query = mapOf("page" to "0", "size" to size.toString(), "hasCount" to "true"),
            token = token
        )
        val arr = root.arr("data") ?: return@withContext emptyList()
        arr.mapNotNull { el ->
            val o = el.asObj() ?: return@mapNotNull null
            val id = o.str("id")
            val msg = o.str("msg").ifBlank { o.str("message") }.ifBlank { "饮水消费" }
            val devName = o.obj("dev")?.str("name").orEmpty().ifBlank { o.obj("ep")?.str("name").orEmpty() }
            val ctime = o.long("ctime", 0L)
            val timeLabel = if (ctime > 0L) {
                val millis = if (ctime < 1_000_000_000_000L) ctime * 1000L else ctime
                runCatching { orderTimeFmt.format(Instant.ofEpochMilli(millis)) }.getOrDefault("")
            } else {
                ""
            }
            val status = o.int("status", 0)
            val statusLabel = when (status) {
                3 -> "已完成"
                1, 2 -> "进行中"
                else -> "已记录"
            }
            IlifeOrder(
                id = id.ifBlank { "${ctime}_${msg.hashCode()}" },
                deviceName = devName.ifBlank { "慧生活 798 设备" },
                timeLabel = timeLabel.ifBlank { "最近" },
                detail = "$msg · $statusLabel",
                amountYuan = o.dbl("payment", 0.0)
            )
        }
    }

    suspend fun startDevice(token: String, deviceId: String) = withContext(Dispatchers.IO) {
        getJson(
            "api/v1/dev/start",
            query = mapOf(
                "did" to deviceId,
                "upgrade" to "true",
                "ptype" to "91",
                "rcp" to "false"
            ),
            token = token
        )
    }

    suspend fun stopDevice(token: String, deviceId: String) = withContext(Dispatchers.IO) {
        getJson("api/v1/dev/end", query = mapOf("did" to deviceId), token = token)
    }

    suspend fun bindDevice(token: String, deviceId: String) = withContext(Dispatchers.IO) {
        getJson("api/v1/dev/favo", query = mapOf("did" to deviceId, "remove" to "0"), token = token)
    }

    /**
     * 从慧生活 798 机身二维码内容中解析真实设备 ID（did）。
     */
    fun extractDeviceIdFromQr(qrContent: String): String {
        val raw = qrContent.trim()
        if (raw.isBlank()) return ""
        Regex("[?&](?:did|devId|deviceId|id)=([A-Za-z0-9_-]+)", RegexOption.IGNORE_CASE)
            .find(raw)?.groupValues?.getOrNull(1)?.let { return it }
        Regex("(?:did|id)[\":=\\s]+([A-Za-z0-9_-]{6,})", RegexOption.IGNORE_CASE)
            .find(raw)?.groupValues?.getOrNull(1)?.let { return it }
        return raw.removePrefix("#").substringAfterLast("/").trim()
    }

    // ---- HTTP 底层 ----

    private fun getJson(
        path: String,
        query: Map<String, String> = emptyMap(),
        token: String?
    ): JsonObject {
        val url = buildUrl(path, query)
        val conn = openConnection(url, method = "GET", token = token)
        return readAndValidateJson(conn, authenticated = token != null)
    }

    private fun postJson(
        path: String,
        query: Map<String, String> = emptyMap(),
        body: JsonObject,
        token: String?
    ): JsonObject {
        val url = buildUrl(path, query)
        val conn = openConnection(url, method = "POST", token = token)
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        conn.doOutput = true
        conn.outputStream.use { out ->
            out.write(body.toString().toByteArray(Charsets.UTF_8))
        }
        return readAndValidateJson(conn, authenticated = token != null)
    }

    private fun buildUrl(path: String, query: Map<String, String>): String {
        if (query.isEmpty()) return baseUrl + path
        val qs = query.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        return "$baseUrl$path?$qs"
    }

    private fun openConnection(url: String, method: String, token: String?): HttpURLConnection {
        return (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("ApplicationType", "1,1")
            setRequestProperty("VersionCode", clientVersion)
            setRequestProperty("User-Agent", "Android_ilife798_$clientVersion")
            setRequestProperty("Accept", "*/*")
            if (!token.isNullOrBlank()) {
                setRequestProperty("Authorization", token)
            }
        }
    }

    private fun readAndValidateJson(conn: HttpURLConnection, authenticated: Boolean): JsonObject {
        val reqDesc = "${conn.requestMethod} ${conn.url.path}"
        try {
            IlifeServerClock.syncFromDateHeader(conn.getHeaderField("Date"))
            val httpCode = conn.responseCode
            val stream = if (httpCode in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
            val preview = text.replace(Regex("\"token\"\\s*:\\s*\"[^\"]+\""), "\"token\":\"***\"").take(220)
            AppLogger.i("798", "$reqDesc -> HTTP $httpCode | $preview")
            if (httpCode == 401 && authenticated) {
                AppLogger.w("798", "$reqDesc auth expired (401)")
                throw IlifeApiException("慧生活 798 登录已过期，请重新登录", authExpired = true)
            }
            if (httpCode !in 200..299) {
                throw IlifeApiException("服务器返回 HTTP $httpCode")
            }
            if (text.isBlank()) throw IlifeApiException("服务器返回空响应")
            val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
                ?: throw IlifeApiException("响应格式异常")
            val apiCode = root.int("code", 0)
            if (apiCode != 0) {
                val msg = root.str("msg").ifBlank { "请求失败 (code=$apiCode)" }
                AppLogger.e("798", "$reqDesc API error code=$apiCode msg=$msg")
                if (apiCode == -99 && authenticated) {
                    throw IlifeApiException("慧生活 798 登录已过期，请重新登录", authExpired = true)
                }
                throw IlifeApiException(msg)
            }
            return root
        } catch (e: Exception) {
            if (e !is IlifeApiException) {
                AppLogger.e("798", "$reqDesc network exception", e)
            }
            throw e
        } finally {
            conn.disconnect()
        }
    }

    // ---- JSON 辅助 ----
    private fun JsonElement?.asObj(): JsonObject? = this as? JsonObject
    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.str(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject.int(key: String, def: Int = 0): Int =
        (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.trim()?.toIntOrNull() } ?: def
    private fun JsonObject.long(key: String, def: Long = 0L): Long =
        (this[key] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.trim()?.toLongOrNull() } ?: def
    private fun JsonObject.dbl(key: String, def: Double = 0.0): Double =
        (this[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.trim()?.toDoubleOrNull() } ?: def
    private fun JsonObject.bool(key: String, def: Boolean = false): Boolean =
        (this[key] as? JsonPrimitive)?.booleanOrNull ?: def
}
