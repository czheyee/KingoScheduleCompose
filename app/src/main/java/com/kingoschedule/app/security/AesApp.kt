package com.kingoschedule.app.security

import java.net.URLDecoder
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** ba.a / AESAPPUtil：登录响应整包解密、`_desn` 字段解密、本地密码加密 */
object AesApp {
    private const val KEY = "loginkeyapp93214"
    private const val IV = "12fg45gpsdfz34ab"

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(KEY.toByteArray(), "AES"),
            IvParameterSpec(IV.toByteArray()),
        )
        return Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }

    /** Server responses may be URL-encoded; local values (e.g. the stored password) are raw Base64. */
    fun decrypt(body: String): String {
        val decoded = try {
            URLDecoder.decode(body, "UTF-8")
        } catch (_: Exception) {
            body
        }
        return decryptRaw(decoded)
    }

    fun decryptRaw(body: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(KEY.toByteArray(), "AES"),
            IvParameterSpec(IV.toByteArray()),
        )
        val bytes = Base64.getMimeDecoder().decode(body)
        return String(cipher.doFinal(bytes), Charsets.UTF_8)
    }
}
