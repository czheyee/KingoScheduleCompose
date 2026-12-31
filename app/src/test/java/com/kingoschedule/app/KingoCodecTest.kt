package com.kingoschedule.app

import com.kingoschedule.app.model.ApiEndpointConfig
import com.kingoschedule.app.protocol.KingoCodec
import com.kingoschedule.app.protocol.XiqueerConstants
import com.kingoschedule.app.protocol.XiqueerCrypto
import com.kingoschedule.app.protocol.XiqueerProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KingoCodecTest {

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
}
