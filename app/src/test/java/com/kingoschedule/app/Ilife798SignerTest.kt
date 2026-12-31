package com.kingoschedule.app

import com.kingoschedule.app.protocol.Ilife798ApiClient
import com.kingoschedule.app.protocol.Ilife798Signer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Ilife798SignerTest {

    @Test
    fun loginSignIsDeterministic32HexChars() {
        val sign1 = Ilife798Signer.loginSign("13800138000", "123456", 1700000010000L)
        val sign2 = Ilife798Signer.loginSign("13800138000", "123456", 1700000025000L)
        assertEquals(32, sign1.length)
        assertTrue(sign1.all { it in '0'..'9' || it in 'a'..'f' })
        // Same 30-second window bucket -> identical signature
        assertEquals(sign1, sign2)
    }

    @Test
    fun qrExtractorDelegatesToOfficialRules() {
        val api = Ilife798ApiClient()
        assertEquals("D12345", api.extractDeviceIdFromQr("https://i.ilife798.com/q/3/b?id=D12345"))
        assertEquals(
            "https://i.ilife798.com/h5/?did=79804218&type=1",
            api.extractDeviceIdFromQr("https://i.ilife798.com/h5/?did=79804218&type=1")
        )
        assertEquals("DEV998877", api.extractDeviceIdFromQr("DEV998877"))
    }
}
