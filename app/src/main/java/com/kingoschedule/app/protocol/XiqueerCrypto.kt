package com.kingoschedule.app.protocol

import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import kotlin.math.ceil

data class GatewayParams(
    val param: String,
    val param2: String,
    val timestamp: String,
    val echo: String,
    val encrptSecretKey: String,
    val xqerSign: String,
) {
    fun asFormBody(): String =
        "param=$param&param2=$param2&timestamp=$timestamp&echo=$echo" +
            "&encrptSecretKey=$encrptSecretKey&xqerSign=$xqerSign"
}

data class CheckResult(val name: String, val ok: Boolean, val detail: String)

/**
 * 喜鹊儿 2.6.455 网关请求协议复现。
 *
 * 算法来源：ba.b.m / ba.b.h / ba.b.l + t9.c1（RSA）+ a3.d（appleKey）。
 * 已用真实抓包逐字节验证（param / param2 / xqerSign）。
 */
object XiqueerCrypto {
    private const val DIG36 = "0123456789abcdefghijklmnopqrstuvwxyz"
    private const val ECHO_ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ1234567890"

    fun md5Hex(text: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    /** base36 -> long，接受前导 '-'（对应 ba.b.o） */
    fun o36(text: String): Long {
        var value = 0L
        for (ch in text.uppercase()) {
            if (ch == '-') return -o36(text.substring(1))
            value = value * 36 + if (ch in '0'..'9') ch - '0' else ch - 'A' + 10
        }
        return value
    }

    /** param：字符码相加取模 1000，9 位十进制分组转 base36，每组补 6 位（ba.b.m） */
    fun bm(plain: String, key: String): String {
        val keyLen = key.length
        val n = plain.length
        val groups = (n + keyLen - 1) / keyLen
        val digits = StringBuilder(groups * keyLen * 3)
        outer@ for (g in 0 until groups) {
            for (j in 1..keyLen) {
                val idx = g * keyLen + j
                val sum = (plain[idx - 1].code + key[j - 1].code) % 1000
                digits.append(sum.toString().padStart(3, '0'))
                if (idx == n) break@outer
            }
        }
        val out = StringBuilder()
        var i = 0
        while (i < digits.length) {
            val end = minOf(i + 9, digits.length)
            var value = digits.substring(i, end).toLong()
            val b36 = StringBuilder()
            do {
                b36.insert(0, DIG36[(value % 36).toInt()])
                value /= 36
            } while (value > 0)
            out.append(b36.toString().padStart(6, '0').takeLast(6))
            i += 9
        }
        return out.toString()
    }

    /** param2：MD5 后剔除下标 3/10/17/25（含前导空串），再 MD5（ba.b.h） */
    fun bh(plain: String): String {
        val first = md5Hex(plain)
        val chars = listOf("") + first.map { it.toString() }
        val kept = chars.filterIndexed { i, _ -> i != 3 && i != 10 && i != 17 && i != 25 }.joinToString("")
        return md5Hex(kept)
    }

    /** 把混淆的密钥文本还原为 URL-safe Base64（ba.b.l） */
    fun bl(obfuscated: String, key: String): String {
        val keyLen = key.length
        val n = obfuscated.length
        val remainder = n % keyLen
        val sub = StringBuilder()
        var pos = 0
        while (pos < n) {
            val end = minOf(pos + 6, n)
            val chunk = o36(obfuscated.substring(pos, end)).toString().padStart(9, '0')
            sub.append(chunk.takeLast(9))
            pos += 6
        }
        var digits = sub.toString()
        val rounds = ceil((n / 3.0 / 6.0 * 9.0) / keyLen).toInt()
        val out = StringBuilder()
        for (round in 1..rounds) {
            var j = 1
            while (j <= keyLen) {
                val start = (round - 1) * keyLen * 3 + (j - 1) * 3
                val end = start + 3
                if (digits.length < end) break
                val group = digits.substring(start, end)
                if (group != "000") {
                    out.append(((group.toInt() - key[j - 1].code) - remainder).toChar())
                    if (end >= digits.length) break
                    j++
                } else {
                    digits = if (start >= 1) {
                        digits.substring(0, start - 1) + digits.substring(start + 2)
                    } else {
                        digits.substring(3)
                    }
                }
            }
        }
        return out.toString()
    }

    private fun b64UrlDecode(text: String): ByteArray =
        Base64.getUrlDecoder().decode(text.trim())

    private fun b64UrlEncode(bytes: ByteArray): String =
        Base64.getUrlEncoder().encodeToString(bytes)

    private val privateKeyRef: PrivateKey by lazy {
        val b64 = bl(
            XiqueerConstants.NATIVE_APP + XiqueerConstants.LOG_APP + XiqueerConstants.INTERNET_APP,
            XiqueerConstants.DMKEY,
        )
        KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(b64UrlDecode(b64)))
    }

    private val publicKeyRef: PublicKey by lazy {
        val b64 = bl(
            XiqueerConstants.NATIVE_SER + XiqueerConstants.LOG_SER + XiqueerConstants.INTERNET_SER,
            XiqueerConstants.DMKEY,
        )
        KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(b64UrlDecode(b64)))
    }

    fun privateKeyBits(): Int =
        (privateKeyRef as java.security.interfaces.RSAPrivateKey).modulus.bitLength()

    /** RSA/PKCS#1 v1.5 type-1（私钥“签名”） */
    fun rsaPrivateEncrypt(text: String): String {
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, privateKeyRef)
        return b64UrlEncode(cipher.doFinal(text.toByteArray(Charsets.UTF_8)))
    }

    /** RSA/PKCS#1 v1.5 type-2（公钥加密） */
    fun rsaPublicEncrypt(text: String): String {
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, publicKeyRef)
        return b64UrlEncode(cipher.doFinal(text.toByteArray(Charsets.UTF_8)))
    }

    fun randomEcho(): String = buildString {
        repeat(16) { append(ECHO_ALPHABET[(Math.random() * ECHO_ALPHABET.length).toInt()]) }
    }

    fun buildParams(
        plain: String,
        appleKey: String = XiqueerConstants.APPLE_KEY_DEFAULT,
        timestamp: Long? = null,
        echo: String? = null,
    ): GatewayParams {
        val param = bm(plain, appleKey)
        val param2 = bh(plain)
        val ts = (timestamp ?: (System.currentTimeMillis() / 1000)).toString().take(10).padStart(10, '0')
        val echoValue = echo ?: randomEcho()
        val secret = rsaPublicEncrypt(appleKey)
        val signedSource = "param=$param&param2=&timestamp=$ts&echo=$echoValue$secret"
        val sign = rsaPrivateEncrypt(md5Hex(signedSource))
        return GatewayParams(param, param2, ts, echoValue, secret, sign)
    }

    /** 用内置真实样本做端到端自检 */
    fun selfTest(): List<CheckResult> {
        val results = mutableListOf<CheckResult>()

        val param = bm(XiqueerConstants.SAMPLE_PLAIN, XiqueerConstants.APPLE_KEY_DEFAULT)
        results += CheckResult(
            "param（网关混淆）",
            param == XiqueerConstants.SAMPLE_PARAM,
            if (param == XiqueerConstants.SAMPLE_PARAM) "逐字节一致" else "期望 ${XiqueerConstants.SAMPLE_PARAM}\n实际 $param",
        )

        val param2 = bh(XiqueerConstants.SAMPLE_PLAIN)
        results += CheckResult(
            "param2（双重 MD5）",
            param2 == XiqueerConstants.SAMPLE_PARAM2,
            if (param2 == XiqueerConstants.SAMPLE_PARAM2) "逐字节一致" else "期望 ${XiqueerConstants.SAMPLE_PARAM2}\n实际 $param2",
        )

        results += try {
            val bits = privateKeyBits()
            CheckResult("RSA 私钥推导", bits == 1024, "解混淆得到 PKCS#8 私钥，modulus = $bits bit")
        } catch (t: Throwable) {
            CheckResult("RSA 私钥推导", false, t.toString())
        }

        val signedSource = "param=${XiqueerConstants.SAMPLE_PARAM}" +
            "&param2=&timestamp=${XiqueerConstants.SAMPLE_TIMESTAMP}" +
            "&echo=${XiqueerConstants.SAMPLE_ECHO}${XiqueerConstants.SAMPLE_ENC_SECRET}"
        results += try {
            val sign = rsaPrivateEncrypt(md5Hex(signedSource))
            CheckResult(
                "xqerSign（RSA 签名）",
                sign == XiqueerConstants.SAMPLE_SIGN,
                if (sign == XiqueerConstants.SAMPLE_SIGN) "与抓包逐字节一致" else "签名不匹配",
            )
        } catch (t: Throwable) {
            CheckResult("xqerSign（RSA 签名）", false, t.toString())
        }

        results += try {
            val generated = buildParams(
                XiqueerConstants.SAMPLE_PLAIN,
                timestamp = XiqueerConstants.SAMPLE_TIMESTAMP.toLong(),
                echo = XiqueerConstants.SAMPLE_ECHO,
            )
            val ok = generated.param == XiqueerConstants.SAMPLE_PARAM &&
                generated.param2 == XiqueerConstants.SAMPLE_PARAM2 &&
                generated.timestamp == XiqueerConstants.SAMPLE_TIMESTAMP &&
                generated.echo == XiqueerConstants.SAMPLE_ECHO
            CheckResult(
                "固定输入复现 4/6 段",
                ok,
                "timestamp=${generated.timestamp} echo=${generated.echo}",
            )
        } catch (t: Throwable) {
            CheckResult("固定输入复现 4/6 段", false, t.toString())
        }
        return results
    }
}
