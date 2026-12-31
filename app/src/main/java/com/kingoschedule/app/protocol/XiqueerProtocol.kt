package com.kingoschedule.app.protocol

import android.content.Context
import com.kingoschedule.app.model.UserSession
import com.kingoschedule.app.security.AesApp
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

object XiqueerProtocol {
    const val APP_VERSION = XiqueerConstants.APP_VERSION
    const val DEFAULT_SERVICE = "https://api.xiqueer.com/manager/"

    fun md5Hex(text: String): String =
        MessageDigest.getInstance("MD5").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun md5Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("MD5").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun appInfo(): String = "Android$APP_VERSION"

    fun deviceUuid(context: Context): String {
        val prefs = context.getSharedPreferences("xq_device", Context.MODE_PRIVATE)
        val saved = prefs.getString("uuid", null)
        if (saved != null) return saved
        val generated = UUID.randomUUID().toString().replace("-", "")
        prefs.edit().putString("uuid", generated).apply()
        return generated
    }

    fun deviceMd5(context: Context): String {
        val prefs = context.getSharedPreferences("xq_device", Context.MODE_PRIVATE)
        // 服务端通过 errcode=-3 下发 cache.md5，之后所有请求都必须携带该值
        prefs.getString("cache_md5", null)?.takeIf { it.isNotBlank() }?.let { return it }
        val saved = prefs.getString("md5", null)
        if (saved != null) return saved
        val androidId = android.provider.Settings.Secure.getString(
            context.contentResolver,
            android.provider.Settings.Secure.ANDROID_ID,
        ) ?: UUID.randomUUID().toString()
        val generated = md5Hex(androidId + context.packageName)
        prefs.edit().putString("md5", generated).apply()
        return generated
    }

    /** t9.y.a：与原 App 完全一致的转义（保留 -_.!~*'()，非 ASCII 用 %uXXXX） */
    fun appEscape(text: String): String {
        val sb = StringBuilder()
        for (ch in text) {
            when {
                ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' -> sb.append(ch)
                ch in "-_.!~*'()" -> sb.append(ch)
                ch.code <= 127 -> sb.append('%').append("%02X".format(ch.code))
                else -> sb.append("%u").append("%04X".format(ch.code))
            }
        }
        return sb.toString()
    }

    /**
     * 组装明文参数串。
     * 登录（authenticated=false）：仅业务参数；
     * 其余（=w(map,true)）：追加 xqerxm / uuid / md5 / userId / usertype（已存在则跳过）。
     */
    fun buildPlain(
        params: Map<String, String>,
        session: UserSession?,
        context: Context,
        authenticated: Boolean,
    ): String {
        val sb = StringBuilder()
        for ((k, v) in params) sb.append(k.trim()).append('=').append(v).append('&')
        if (authenticated && session != null) {
            sb.append("xqerxm=").append(appEscape(session.xm))
            sb.append("&uuid=").append(session.uuid)
            sb.append("&md5=").append(deviceMd5(context))
            if (!params.containsKey("userId")) sb.append("&userId=").append(userIdParam(session.userId))
            if (!params.containsKey("usertype") && !params.containsKey("userType")) {
                sb.append("&usertype=").append(session.userType)
            }
        }
        return sb.toString().trimEnd('&')
    }

    /** 调用加密器生成完整表单字段（param/param2/…/xqerSign/token/appinfo/appsjxh[/xh]） */
    fun buildForm(
        plain: String,
        appleKey: String,
        token: String,
        session: UserSession?,
    ): LinkedHashMap<String, String> {
        val p = XiqueerCrypto.buildParams(plain, appleKey)
        val form = linkedMapOf(
            "param" to p.param,
            "param2" to p.param2,
            "timestamp" to p.timestamp,
            "echo" to p.echo,
            "encrptSecretKey" to p.encrptSecretKey,
            "xqerSign" to p.xqerSign,
            "token" to token,
            "appinfo" to appInfo(),
            "appsjxh" to android.os.Build.MODEL.orEmpty(),
        )
        if (session != null) form["xh"] = md5Hex(session.loginId)
        return form
    }

    fun saveCacheMd5(context: Context, md5: String) {
        context.getSharedPreferences("xq_device", Context.MODE_PRIVATE).edit().putString("cache_md5", md5).apply()
    }

    /** errcode=-3：服务端要求更新接口缓存，返回新的 cache.md5 */
    fun cacheMd5Of(text: String): String? {
        return try {
            val obj = JSONObject(text)
            if (obj.optString("errcode").trim() != "-3") return null
            obj.optJSONObject("cache")?.optString("md5")?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    fun errcodeOf(text: String): String? {
        return try {
            JSONObject(text).optString("errcode").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    /** 响应处理：登录整包 AES；其余处理 `*_desn` 字段；最后做宽松 JSON 修复 */
    fun decodeResponse(body: String, action: String?): String {
        var text = body.trim()
        if (text.isEmpty()) return text
        if (action == "getLoginInfoNew") {
            text = try {
                AesApp.decrypt(text)
            } catch (_: Exception) {
                text
            }
        }
        if (text.contains("_desn")) {
            text = runCatching { decryptDesn(JSONObject(text)).toString() }
                .getOrElse { text }
        }
        return repairJson(text)
    }

    private fun decryptDesn(obj: JSONObject): JSONObject {
        val keys = obj.keys().asSequence().toList()
        for (k in keys) {
            val value = obj.opt(k)
            when {
                k.endsWith("_desn") && value is String && value.isNotEmpty() -> {
                    runCatching { AesApp.decrypt(value) }.getOrNull()?.let { obj.put(k.removeSuffix("_desn"), it) }
                }
                value is JSONObject -> decryptDesn(value)
                value is JSONArray -> decryptDesn(value)
            }
        }
        return obj
    }

    private fun decryptDesn(arr: JSONArray): JSONArray {
        for (i in 0 until arr.length()) {
            when (val v = arr.opt(i)) {
                is JSONObject -> decryptDesn(v)
                is JSONArray -> decryptDesn(v)
            }
        }
        return arr
    }

    /** 原 App 的宽松 JSON 修复（补引号/单引号/全角冒号），解析失败时原样返回 */
    fun repairJson(text: String): String {
        return try {
            JSONObject(text)
            text
        } catch (_: Exception) {
            try {
                JSONArray(text)
                text
            } catch (_: Exception) {
                try {
                    val fixed = text
                        .replace(Regex("([\\{,\\[]+)(\\w+)(\\s*:\\s*)"), "$1\"$2\"$3")
                        .replace("{'", "{\"").replace("':", "\":").replace(":'", ":\"")
                        .replace("'}", "\"}").replace("['", "[\"").replace("']", "\"]")
                        .replace(",'", ",\"").replace("',", "\",")
                        .replace("\n", " ").replace("\u0000", " ").replace("\t", " ").replace("\r", " ")
                    JSONObject(fixed)
                    fixed
                } catch (_: Exception) {
                    text
                }
            }
        }
    }

    private fun userIdParam(userId: String): String =
        if (userId.contains("_")) userId.substringAfter("_") else userId
}
