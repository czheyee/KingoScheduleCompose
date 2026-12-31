package com.kingoschedule.app

import com.kingoschedule.app.protocol.IlifeQr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 官方扫码解析规则（com.ilife.lib.common.util.p.G 逆向）：设备码 = 纯数字或 `…/q/<n>/b?id=<id>`。 */
class IlifeQrTest {

    @Test
    fun pureDigitsAreDeviceIds() {
        assertEquals("1234567890", IlifeQr.parseDeviceId("1234567890"))
        assertEquals("1234567890", IlifeQr.parseDeviceId(" 1234567890 "))
    }

    @Test
    fun deviceUrlYieldsIdAfterQueryMark() {
        assertEquals("D12345", IlifeQr.parseDeviceId("https://i.ilife798.com/q/3/b?id=D12345"))
        assertEquals("D12345", IlifeQr.parseDeviceId("http://x.cn/q/12/b?id=D12345"))
        // 官方全串匹配：b?id 后带其它参数时不匹配 type 2，落到 type 4（最后一段）。
        assertEquals("b?id=D12345&x=1", IlifeQr.parseDeviceId("https://i.ilife798.com/q/3/b?id=D12345&x=1"))
    }

    @Test
    fun unmatchedTextFallsBackToRawAsId() {
        // 官方 p.G：所有正则不匹配 → type -1，原文即 id（官方设备页照常打开）。
        assertEquals("WEIRD-CODE-001", IlifeQr.parseDeviceId("WEIRD-CODE-001"))
        assertEquals("ilife798://abc", IlifeQr.parseDeviceId(" ilife798://abc "))
        assertEquals(
            "https://i.ilife798.com/h5/?did=79804218&type=1",
            IlifeQr.parseDeviceId("https://i.ilife798.com/h5/?did=79804218&type=1")
        )
    }

    @Test
    fun otherTypesStillExtractId() {
        // type 4：/q/<n>/<other> → substringAfterLast("/")；type 8：bm?/… → substringAfter("q/1/")（缺失时为原文）。
        assertEquals("other-X1", IlifeQr.parseDeviceId("https://i.ilife798.com/q/3/other-X1"))
        assertEquals(
            "https://i.ilife798.com/q/3/bm?/A-B1",
            IlifeQr.parseDeviceId("https://i.ilife798.com/q/3/bm?/A-B1")
        )
    }

    @Test
    fun otherUrlTypesExtractQueryId() {
        // s / billing / vip / wallet 的 ?id= 之后（官方这几类各自有页面，但 id 提取规则一致）。
        assertEquals("E9", IlifeQr.parseDeviceId("https://i.ilife798.com/q/3/s?id=E9"))
        assertEquals("B1", IlifeQr.parseDeviceId("https://i.ilife798.com/q/3/billing?id=B1"))
        assertEquals("V1", IlifeQr.parseDeviceId("https://i.ilife798.com/q/3/vip?id=V1"))
        assertEquals("W1", IlifeQr.parseDeviceId("https://i.ilife798.com/q/3/wallet?id=W1"))
    }

    @Test
    fun deviceIdValidityMatchesWordCharsUpTo64() {
        assertTrue(IlifeQr.isValidDeviceId("D12345"))
        assertTrue(IlifeQr.isValidDeviceId(" 1234567890 "))
        assertFalse(IlifeQr.isValidDeviceId("https://i.ilife798.com/q/3/b?id=D12345"))
        assertFalse(IlifeQr.isValidDeviceId(""))
        assertFalse(IlifeQr.isValidDeviceId("a".repeat(65)))
    }
}
