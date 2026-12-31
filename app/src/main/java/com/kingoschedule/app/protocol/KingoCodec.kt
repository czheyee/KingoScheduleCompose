package com.kingoschedule.app.protocol

import com.kingoschedule.app.model.ApiEndpointConfig
import com.kingoschedule.app.model.UserSession
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import kotlin.math.ceil

/**
 * 纯 Kotlin 实现的青果教务（喜鹊儿）请求参数签名编解码器。
 * 严格兼容 lizhengqiang/kingosoft_api 中的 EncodeAPI / Info.URLS 参数顺序与编码逻辑，无第三方库依赖。
 */
object KingoCodec {

    /**
     * 对应 EncodeAPI.getParamEncode(plain, key)：
     * 将参数串与密钥按字符码位及长度偏移叠加为 3 位十进制串，再按每 9 位转 6 位 Base36 字符串。
     */
    fun encodeParam(plain: String, key: String): String {
        if (plain.isEmpty() || key.isEmpty()) return plain
        val keyLen = key.length
        val plainLen = plain.length
        val blocks = ceil(plainLen.toDouble() / keyLen.toDouble()).toInt()
        val n2 = ceil(plainLen * 3.0 * 6.0 / 9.0 / 6.0).toInt()
        val shift = (n2 * 6) % keyLen

        val decimalStream = StringBuilder(plainLen * 3)
        for (i in 0 until blocks) {
            for (n3 in 1..keyLen) {
                val n4 = i * keyLen + n3
                val codeSum = plain[n4 - 1].code + key[n3 - 1].code + shift
                val padded3 = "000$codeSum"
                decimalStream.append(padded3.substring(padded3.length - 3))
                if (n4 == plainLen) break
            }
        }

        val out = StringBuilder()
        val digits = decimalStream.toString()
        var offset = 0
        while (offset < digits.length) {
            val end = minOf(offset + 9, digits.length)
            val chunkValue = digits.substring(offset, end).toLong()
            val base36 = chunkValue.toString(36)
            val padded6 = "000000$base36"
            out.append(padded6.substring(padded6.length - 6))
            offset += 9
        }
        return out.toString()
    }

    /**
     * 对应 EncodeAPI.getParam2Encode(plain)：
     * 先计算小写 MD5（32 字符），剔除 0 基下标为 2、9、16、24（即原 split 含前置空串时的 3、10、17、25）的 4 个字符，
     * 对剩余 28 字符再次计算小写 MD5。
     */
    fun encodeParam2(plain: String): String {
        val firstMd5 = md5Lower(plain)
        val droppedIndices = setOf(2, 9, 16, 24)
        val filtered = buildString(28) {
            firstMd5.forEachIndexed { index, ch ->
                if (index !in droppedIndices) append(ch)
            }
        }
        return md5Lower(filtered)
    }

    /**
     * 构造 wapController.jsp POST 表单字段。
     */
    fun buildSignedForm(
        rawParams: String,
        config: ApiEndpointConfig,
        token: String = "",
        session: UserSession? = null
    ): LinkedHashMap<String, String> {
        val normalized = rawParams.removePrefix("&")
        val effectiveToken = token.trim().ifEmpty { "00000" }
        return XiqueerProtocol.buildForm(normalized, XiqueerConstants.APPLE_KEY_DEFAULT, effectiveToken, session)
    }

    /**
     * 构造内嵌 jwApi.jsp WebView 接口双重加密 GET 查询串（用于考试安排、作息时间、培养方案等模块）。
     */
    fun buildWebApiQuery(
        session: UserSession,
        type: String,
        step: String,
        config: ApiEndpointConfig,
        epochSeconds: Long = System.currentTimeMillis() / 1000L
    ): String {
        val inner = "user=${session.userId}&usertype=${session.userType}&uuid=${session.uuid}"
        val pass1 = "param=${encodeParam(inner, session.xxdm)}&param2=${encodeParam2(inner)}&xxdm=${session.xxdm}"
        val pass2 = "param=${encodeParam(pass1, session.appleKey.ifBlank { XiqueerConstants.APPLE_KEY_DEFAULT })}&param2=${encodeParam2(pass1)}"

        fun enc(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

        return buildString {
            append(enc("head[us]")).append("=&")
            append(enc("head[version]")).append("=1.0.0&")
            append(enc("head[ct]")).append("=3&")
            append(enc("head[time]")).append('=').append(epochSeconds).append('&')
            append(enc("head[sign]")).append("=&")
            append("sign=").append(enc(pass2))
            append(enc("&token=")).append(session.token)
            append(enc("&appinfo=")).append(XiqueerProtocol.appInfo()).append('&')
            append("action=jw_apply&")
            append("type=").append(type).append('&')
            append("step=").append(step)
        }
    }

    // ---- 以下参数顺序严格遵循 kingosoft_api 的 Info.URLS 约定 ----

    fun buildSchoolListParams(appVer: String): String =
        "appver=$appVer&action=getAgent&xxmc="

    fun buildLoginParams(
        xxdm: String,
        loginId: String,
        password: String,
        appVer: String,
        deviceModel: String = "OPPO Find X8",
        osVersion: String = "15",
        loginMode: String = "0"
    ): String = buildString {
        append("xxdm=").append(xxdm.trim()).append('&')
        append("isky=1&")
        append("sjbz=&")
        append("sswl=&")
        append("sjxh=").append(deviceModel.ifBlank { "MI 8" }).append('&')
        append("os=Android&")
        append("xtbb=").append(osVersion.ifBlank { "10" }).append('&')
        append("appver=").append(XiqueerConstants.APP_VERSION).append('&')
        append("checktoken=true&")
        append("action=getLoginInfoNew&")
        append("zddl=1&")
        append("pwd=").append(XiqueerProtocol.appEscape(password)).append('&')
        append("pwdsfzm=1&")
        append("loginmode=").append(loginMode).append('&')
        append("loginId=").append(loginId.trim())
    }

    fun buildCourseParams(
        week: Int,
        xnxq: String,
        session: UserSession,
        jsdm: String = "",
        bjdm: String = ""
    ): String = buildString {
        append("jsdm=").append(jsdm).append('&')
        append("week=").append(week).append('&')
        append("xnxq=").append(xnxq).append('&')
        append("channel=jrkb&")
        append("usertype=").append(session.userType).append('&')
        append("action=getKb&")
        append("step=kbdetail_bz&")
        append("userId=").append(session.userId).append('&')
        append("bjdm=").append(bjdm).append('&')
        append("sfid=").append(session.userId).append('&')
        append("uuid=").append(session.uuid)
    }

    fun buildGradeParams(
        effectiveOnly: Boolean,
        xnxq: String,
        session: UserSession
    ): String = buildString {
        val flag = if (effectiveOnly) "1" else "0"
        append("flag=").append(flag).append('&')
        append("xnxq=").append(xnxq).append('&')
        append("action=getStucj&")
        append("usertype=").append(session.userType).append('&')
        append("step=detail&")
        append("userId=").append(session.userId).append('&')
        append("sfid=").append(session.userId).append('&')
        append("uuid=").append(session.uuid)
    }

    fun buildExamParams(
        xnxq: String,
        session: UserSession
    ): String = buildString {
        append("xnxq=").append(xnxq).append('&')
        append("action=getKsap&")
        append("usertype=").append(session.userType).append('&')
        append("step=detail&")
        append("userId=").append(session.userId).append('&')
        append("sfid=").append(session.userId).append('&')
        append("uuid=").append(session.uuid)
    }

    fun md5Lower(input: String): String {
        val digest = MessageDigest.getInstance("MD5")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        val hexChars = "0123456789abcdef"
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(out)
    }
}
