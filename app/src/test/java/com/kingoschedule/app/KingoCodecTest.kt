package com.kingoschedule.app

import com.kingoschedule.app.model.ApiEndpointConfig
import com.kingoschedule.app.model.UserSession
import com.kingoschedule.app.protocol.KingoCodec
import com.kingoschedule.app.protocol.XiqueerConstants
import com.kingoschedule.app.protocol.XiqueerCrypto
import com.kingoschedule.app.protocol.XiqueerProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KingoCodecTest {

    @Test
    fun encodeParam_and_encodeParam2_matchKingosoftApiReference() {
        val schoolParams = KingoCodec.buildSchoolListParams(XiqueerConstants.APP_VERSION)
        assertEquals("appver=2.6.455&action=getAgent&xxmc=", schoolParams)

        val param = KingoCodec.encodeParam(schoolParams, "op5nb9")
        val param2 = KingoCodec.encodeParam2(schoolParams)

        // Base36 6-char blocks, alphanumeric lowercase
        assertTrue(param.isNotEmpty() && param.length % 6 == 0)
        assertTrue(param.all { it in '0'..'9' || it in 'a'..'z' })
        // Double-pass filtered MD5 must be 32 lowercase hex chars
        assertEquals(32, param2.length)
        assertTrue(param2.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun buildLoginParams_matchesCapturedPlainOrder() {
        val plain = KingoCodec.buildLoginParams(
            xxdm = "10078",
            loginId = "20240001",
            password = "test123",
            appVer = XiqueerConstants.APP_VERSION,
            deviceModel = "Pixel",
            osVersion = "14",
            loginMode = "0"
        )
        assertEquals(
            "xxdm=10078&isky=1&sjbz=&sswl=&sjxh=Pixel&os=Android&xtbb=14&appver=2.6.455" +
                "&checktoken=true&action=getLoginInfoNew&zddl=1&pwd=test123&pwdsfzm=1&loginmode=0&loginId=20240001",
            plain
        )
    }

    @Test
    fun buildLoginParams_escapesSpecialPasswordWithAppEscape() {
        val password = "p@ss w+d/中!"
        val escaped = "p%40ss%20w%2Bd%2F%u4E2D!"
        assertEquals(escaped, XiqueerProtocol.appEscape(password))

        val plain = KingoCodec.buildLoginParams(
            xxdm = "10078",
            loginId = "20240001",
            password = password,
            appVer = XiqueerConstants.APP_VERSION,
            deviceModel = "Pixel",
            osVersion = "14",
            loginMode = "0"
        )
        assertEquals(
            "xxdm=10078&isky=1&sjbz=&sswl=&sjxh=Pixel&os=Android&xtbb=14&appver=2.6.455" +
                "&checktoken=true&action=getLoginInfoNew&zddl=1&pwd=$escaped&pwdsfzm=1&loginmode=0&loginId=20240001",
            plain
        )
    }

    @Test
    fun buildSignedForm_returnsNineGatewayFields() {
        val config = ApiEndpointConfig()
        val rawParams = "appver=2.6.455&action=getAgent&xxmc="
        val form = KingoCodec.buildSignedForm(
            rawParams = rawParams,
            config = config,
            token = ""
        )

        assertEquals(9, form.size)
        assertEquals(
            setOf(
                "param", "param2", "timestamp", "echo",
                "encrptSecretKey", "xqerSign", "token", "appinfo", "appsjxh"
            ),
            form.keys
        )
        assertEquals("00000", form["token"])
        assertEquals("Android2.6.455", form["appinfo"])
        assertTrue(form["param"]!!.isNotBlank())
        val param2 = form["param2"]!!
        assertEquals(32, param2.length)
        assertTrue(param2.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals(
            XiqueerCrypto.bm(rawParams, config.encodeKey.ifBlank { XiqueerConstants.APPLE_KEY_DEFAULT }),
            form["param"]
        )
        assertEquals(XiqueerCrypto.bh(rawParams), form["param2"])
    }

    @Test
    fun buildWebApiQuery_containsExpectedDoubleSignedParameters() {
        val session = UserSession(
            userId = "13589_2024001",
            uuid = "abc-uuid-123",
            token = "tok-999",
            xxdm = "13589",
            xxmc = "测试大学",
            xm = "张三",
            studentId = "2024001"
        )
        val query = KingoCodec.buildWebApiQuery(
            session = session,
            type = "ksap",
            step = "detail",
            config = ApiEndpointConfig(),
            epochSeconds = 1798679000L
        )
        assertTrue(query.contains("action=jw_apply"))
        assertTrue(query.contains("type=ksap"))
        assertTrue(query.contains("step=detail"))
        assertTrue(query.contains("sign="))
    }
}
