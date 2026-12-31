package com.kingoschedule.app.protocol

import com.kingoschedule.app.model.ApiEndpointConfig
import com.kingoschedule.app.model.UserSession

/**
 * 青果教务（喜鹊儿 2.6.455）请求参数编解码器。
 * 表单签名统一委托 XiqueerProtocol.buildForm 与 XiqueerConstants.APPLE_KEY_DEFAULT。
 */
object KingoCodec {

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
        return XiqueerProtocol.buildForm(
            plain = normalized,
            appleKey = XiqueerConstants.APPLE_KEY_DEFAULT,
            token = effectiveToken,
            session = session
        )
    }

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
}
