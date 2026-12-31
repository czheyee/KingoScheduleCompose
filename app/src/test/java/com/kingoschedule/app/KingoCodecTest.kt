package com.kingoschedule.app

import com.kingoschedule.app.model.ApiEndpointConfig
import com.kingoschedule.app.model.UserSession
import com.kingoschedule.app.protocol.KingoCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KingoCodecTest {

    @Test
    fun encodeParam_and_encodeParam2_matchKingosoftApiReference() {
        val schoolParams = KingoCodec.buildSchoolListParams("android2.5.101")
        assertEquals("appver=android2.5.101&action=getAgent&xxmc=", schoolParams)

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
    fun buildSignedForm_defaultsEmptyTokenToFiveZeros() {
        val form = KingoCodec.buildSignedForm(
            rawParams = "appver=android2.5.101&action=getAgent&xxmc=",
            config = ApiEndpointConfig(),
            token = ""
        )
        assertEquals("00000", form["token"])
        assertEquals("android2.5.101", form["appinfo"])
        assertTrue(form["param"]!!.isNotBlank())
        assertEquals(32, form["param2"]!!.length)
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
