package com.kingoschedule.app

import com.kingoschedule.app.protocol.XiqueerConstants
import com.kingoschedule.app.protocol.XiqueerCrypto
import com.kingoschedule.app.security.AesApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder

class XiqueerCryptoTest {

    @Test
    fun bm_and_bh_matchCapturedSample() {
        val param = XiqueerCrypto.bm(
            XiqueerConstants.SAMPLE_PLAIN,
            XiqueerConstants.APPLE_KEY_DEFAULT
        )
        assertEquals(XiqueerConstants.SAMPLE_PARAM, param)
        assertEquals(
            XiqueerConstants.SAMPLE_PARAM2,
            XiqueerCrypto.bh(XiqueerConstants.SAMPLE_PLAIN)
        )
    }

    @Test
    fun buildParams_reproducesCapturedSampleWithFixedTimestampAndEcho() {
        val params = XiqueerCrypto.buildParams(
            plain = XiqueerConstants.SAMPLE_PLAIN,
            timestamp = XiqueerConstants.SAMPLE_TIMESTAMP.toLong(),
            echo = XiqueerConstants.SAMPLE_ECHO
        )

        assertEquals(XiqueerConstants.SAMPLE_PARAM, params.param)
        assertEquals(XiqueerConstants.SAMPLE_PARAM2, params.param2)
        assertEquals(XiqueerConstants.SAMPLE_TIMESTAMP, params.timestamp)
        assertEquals(XiqueerConstants.SAMPLE_ECHO, params.echo)
        assertTrue(params.encrptSecretKey.isNotBlank())

        // encrptSecretKey 使用随机 PKCS#1 v1.5 type-2 填充，每次不同；
        // 因此这里按本次生成的密钥校验签名的确定性公式。
        val source = "param=${params.param}&param2=&timestamp=${params.timestamp}" +
            "&echo=${params.echo}${params.encrptSecretKey}"
        val expectedSign = XiqueerCrypto.rsaPrivateEncrypt(XiqueerCrypto.md5Hex(source))
        assertEquals(expectedSign, params.xqerSign)
    }

    @Test
    fun rsaPrivateEncrypt_reproducesCapturedSignature() {
        val source = "param=${XiqueerConstants.SAMPLE_PARAM}&param2=" +
            "&timestamp=${XiqueerConstants.SAMPLE_TIMESTAMP}" +
            "&echo=${XiqueerConstants.SAMPLE_ECHO}${XiqueerConstants.SAMPLE_ENC_SECRET}"
        val sign = XiqueerCrypto.rsaPrivateEncrypt(XiqueerCrypto.md5Hex(source))
        assertEquals(XiqueerConstants.SAMPLE_SIGN, sign)
    }

    @Test
    fun aesEncrypt_thenDecryptRaw_roundTripsPlaintext() {
        val plain = """{"errcode":"0","msg":"登录成功"}"""
        val encrypted = AesApp.encrypt(plain)

        assertNotEquals(plain, encrypted)
        assertEquals(plain, AesApp.decryptRaw(encrypted))
        // 服务端响应可能整体 URL 编码，decrypt 需先 URL 解码再解密
        assertEquals(
            plain,
            AesApp.decrypt(URLEncoder.encode(encrypted, "UTF-8"))
        )
    }
}
