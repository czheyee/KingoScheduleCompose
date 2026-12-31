package com.kingoschedule.app.protocol

/**
 * 扫码文本解析：对齐官方 `com.ilife.lib.common.util.p.G` 的逆向规则（XiqueerLab `IlifeQr`）。
 * 设备二维码是 `https://<host>/q/<n>/b?id=<deviceId>`（type=2）；纯数字（type=1）直接是设备 id；
 * `s/billing/vip/wallet/bm` 等其它 URL 类型不是饮水机。
 */
object IlifeQr {
    /** 设备 id 合法性：官方 `?id=\w+` 语义；旧版本曾把整条 URL 存成 deviceId，需清洗。 */
    val deviceIdRegex = Regex("^\\w{1,64}$")

    fun isValidDeviceId(did: String): Boolean = deviceIdRegex.matches(did.trim())

    // 官方 p.G 全量分类（字节级对齐，勿改）：
    private val pureDigits = Regex("^\\d+$")
    private val deviceUrl = Regex("^(http|https)://.+/q/\\d+/b\\?id=\\w+")
    private val storeUrl = Regex("^(http|https)://.+/q/\\d+/s\\?id=\\w+")
    private val billingUrl = Regex("^(http|https)://.+/q/\\d+/billing\\?id=\\w+")
    private val vipUrl = Regex("^(http|https)://.+/q/\\d+/vip\\?id=\\w+")
    private val walletUrl = Regex("^(http|https)://.+/q/\\d+/wallet\\?id=\\w+")
    private val bmUrl = Regex("^(http|https)://.+/q/\\d+/bm\\?/[a-zA-Z0-9-]+.*")
    private val otherUrl = Regex("^(http|https)://.+/q/\\d+/[a-zA-Z0-9-]+.*")

    /**
     * 设备 id：官方 `p.G` 全量语义——任何文本都有 id，从不解 "不是设备码"。
     * type 1 纯数字=原文；2/3/5/6/7=`?id=` 后；8=`q/1/` 后；4=最后一段；-1（无匹配）=原文。
     */
    fun parseDeviceId(text: String): String {
        val trimmed = text.trim()
        return when {
            pureDigits.matches(trimmed) -> trimmed
            deviceUrl.matches(trimmed) || storeUrl.matches(trimmed) || billingUrl.matches(trimmed) ||
                vipUrl.matches(trimmed) || walletUrl.matches(trimmed) -> trimmed.substringAfter("?id=").trim()
            bmUrl.matches(trimmed) -> trimmed.substringAfter("q/1/").trim()
            otherUrl.matches(trimmed) -> trimmed.substringAfterLast("/").trim()
            else -> trimmed
        }
    }
}
