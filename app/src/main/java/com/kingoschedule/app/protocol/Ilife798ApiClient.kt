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

class IlifeApiException(
    message: String,
    val authExpired: Boolean = false,
    val raw: String? = null
) : Exception(message)

data class IlifeLoginResult(val token: String, val uid: String)

data class IlifeUserProfile(val uid: String, val name: String, val phone: String)

data class IlifeWalletSnapshot(
    val balanceYuan: Double,
    val userName: String,
    val phone: String
)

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
    private val clientVersion = "3.1.10"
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

    suspend fun loginWithOpenCode(openCode: String): IlifeLoginResult = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("openCode", openCode)
        }
        val root = postJson("api/v1/acc/login", body = body, token = null)
        parseLoginResult(root)
    }

    private fun parseLoginResult(root: JsonObject): IlifeLoginResult {
        val al = root.obj("data")?.obj("al") ?: throw IlifeApiException("登录响应缺少账号凭证")
        val token = al.str("token")
        val uid = al.str("uid")
        if (token.isBlank()) throw IlifeApiException("登录响应缺少 token")
        return IlifeLoginResult(token = token, uid = uid)
    }

    suspend fun fetchUserProfile(token: String): IlifeUserProfile? {
        val snapshot = fetchWalletSnapshot(token)
        if (snapshot.userName.isBlank() && snapshot.phone.isBlank()) return null
        return IlifeUserProfile(uid = "", name = snapshot.userName, phone = snapshot.phone)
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
                endpointName = ep?.str("name").orEmpty(),
                bmac = o.obj("ext")?.str("bmac").orEmpty()
            )
        }
    }

    suspend fun fetchDevice(token: String, deviceId: String): IlifeDevice? = withContext(Dispatchers.IO) {
        val data = getJson(
            "api/v1/ui/app/dev/home/1",
            query = mapOf("did" to deviceId),
            token = token
        ).obj("data")
        val device = data?.obj("device") ?: return@withContext null
        val id = device.str("id").takeIf { it.isNotBlank() } ?: return@withContext null
        val ep = device.obj("ep")
        val gene = device.obj("gene")
        val addr = device.obj("addr")
        val online = device.int("status", 0) == 1
        val geneStatus = gene?.int("status", 99) ?: 99
        val running = geneStatus != 99
        val address = addr?.let { a ->
            listOf(a.str("prov"), a.str("city"), a.str("dist"), a.str("detail"))
                .joinToString("")
                .ifBlank { a.str("detail") }
        }.orEmpty()
        IlifeDevice(
            id = id,
            name = device.str("name").ifBlank { ep?.str("name").orEmpty().ifBlank { "饮水机 $id" } },
            deviceCode = "#${id.takeLast(8)}",
            statusText = when {
                !online -> "离线"
                running -> "使用中"
                else -> "空闲"
            },
            online = online,
            running = running,
            address = address,
            endpointName = ep?.str("name").orEmpty(),
            bmac = device.obj("ext")?.str("bmac").orEmpty()
        )
    }

    suspend fun fetchDeviceRuntime(token: String, deviceId: String): IlifeDeviceRuntime = withContext(Dispatchers.IO) {
        val root = getJson(
            "api/v1/ui/app/dev/status",
            query = mapOf("did" to deviceId),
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

    suspend fun fetchWalletSnapshot(token: String): IlifeWalletSnapshot = withContext(Dispatchers.IO) {
        val data = getJson("api/v1/acc/wallet/owner", query = mapOf("all" to "true"), token = token).obj("data")
        val wallets = buildList {
            data?.obj("aw")?.let { add(it) }
            data?.arr("eps")?.forEach { el -> el.asObj()?.let { add(it) } }
        }
        val active = wallets.firstOrNull { it.bool("isSelected") } ?: wallets.firstOrNull()
        val owner = active?.obj("owner") ?: data?.obj("user")
        val name = owner?.str("name").orEmpty()
        val phone = owner?.str("phone").orEmpty().ifBlank { owner?.str("pn").orEmpty() }
        val balance = active?.takeIf { it.containsKey("total") }?.dbl("total", 0.0)
            ?: data?.dbl("total", 0.0)
            ?: 0.0
        IlifeWalletSnapshot(balanceYuan = balance, userName = name, phone = phone)
    }

    suspend fun fetchBalanceYuan(token: String): Double = fetchWalletSnapshot(token).balanceYuan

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

    suspend fun startDevice(token: String, deviceId: String): String? = withContext(Dispatchers.IO) {
        val (root, raw) = getJsonWithRaw("api/v1/dev/start", query = mapOf("did" to deviceId), token = token)
        if (root.int("code", -1) == 5) {
            throw IlifeApiException("尚未签约，请先开通免密支付", raw = raw)
        }
        (root["data"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }

    suspend fun stopDevice(token: String, deviceId: String) = withContext(Dispatchers.IO) {
        getJson("api/v1/dev/end", query = mapOf("did" to deviceId), token = token)
    }

    suspend fun logout(token: String) {
        runCatching { withContext(Dispatchers.IO) { getJson("api/v1/acc/logout", token = token) } }
    }

    suspend fun reportFrame(token: String, mac: String, frameHex: String) {
        runCatching {
            withContext(Dispatchers.IO) {
                getJson("api/v1/dev/receive", query = mapOf("mac" to mac, "data" to frameHex), token = token)
            }
        }
    }

    /**
     * 从慧生活 798 机身二维码内容中解析真实设备 ID（did）。
     */
    fun extractDeviceIdFromQr(qrContent: String): String = IlifeQr.parseDeviceId(qrContent)

    // ---- HTTP 底层 ----

    private fun getJsonWithRaw(
        path: String,
        query: Map<String, String> = emptyMap(),
        token: String?
    ): Pair<JsonObject, String> {
        val url = buildUrl(path, query)
        val conn = openConnection(url, method = "GET", token = token)
        return readAndValidateJson(conn, authenticated = !token.isNullOrBlank())
    }

    private fun getJson(
        path: String,
        query: Map<String, String> = emptyMap(),
        token: String?
    ): JsonObject = getJsonWithRaw(path, query, token).first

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
        return readAndValidateJson(conn, authenticated = !token.isNullOrBlank()).first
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

    private fun readAndValidateJson(conn: HttpURLConnection, authenticated: Boolean): Pair<JsonObject, String> {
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
                throw IlifeApiException("慧生活 798 登录已过期，请重新登录", authExpired = true, raw = text)
            }
            if (httpCode !in 200..299) {
                throw IlifeApiException("服务器返回 HTTP $httpCode", raw = text)
            }
            if (text.isBlank()) throw IlifeApiException("服务器返回空响应", raw = text)
            val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
                ?: throw IlifeApiException("响应格式异常", raw = text)
            val apiCode = root.int("code", -1)
            if (apiCode < 0) {
                val msg = root.str("msg").ifBlank { "请求失败 (code=$apiCode)" }
                AppLogger.e("798", "$reqDesc API error code=$apiCode msg=$msg")
                if (apiCode == -99 && authenticated) {
                    throw IlifeApiException("慧生活 798 登录已过期，请重新登录", authExpired = true, raw = text)
                }
                throw IlifeApiException(msg, raw = text)
            }
            return root to text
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
