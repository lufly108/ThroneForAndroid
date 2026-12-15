package io.nekohasekai.sagernet.outbound.types

import io.nekohasekai.sagernet.outbound.BuildContext
import io.nekohasekai.sagernet.outbound.BuildResult
import io.nekohasekai.sagernet.outbound.Outbound
import io.nekohasekai.sagernet.outbound.QtStrings
import io.nekohasekai.sagernet.outbound.SecurityInfo
import io.nekohasekai.sagernet.outbound.SecurityLevel
import io.nekohasekai.sagernet.outbound.json.JsonObject
import io.nekohasekai.sagernet.outbound.link.LinkParser

/**
 * sstp：SSTP(PPP over TLS) 隧道当出站用。
 * 内核侧见 core/internal/protocol/sstp，JSON 字段名要与
 * OutboundOptions 的 json tag 一致。基类已提供 server/serverPort/dial。
 */
class Sstp : Outbound("sstp") {

    @JvmField var username: String = ""
    @JvmField var password: String = ""
    @JvmField var server_name: String = ""
    @JvmField var insecure: Boolean = true
    @JvmField var mtu: Int = 1400
    @JvmField var idle_timeout: String = ""

    override fun displayType(): String = "SSTP"

    /**
     * sstp://[user:pass@]host[:port][?insecure=1&sni=...&mtu=1400&idle_timeout=...][#name]
     * 裸链接（无账号，如 VPN Gate 的 sstp://vpnXXXX.opengw.net:1918）默认 vpn/vpn + 跳过证书校验。
     */
    override fun parseFromLink(link: String): Boolean {
        val url = LinkParser.parse(link)
        if (!url.isValid) return false
        val q = url.query
        super.parseFromLink(url)
        username = url.userName
        password = url.password
        if (q.has("username")) username = q.valueFully("username")
        if (q.has("password")) password = q.valueFully("password")
        if (username.isEmpty() && password.isEmpty()) {
            username = "vpn"
            password = "vpn"
            insecure = true
        }
        if (q.has("sni")) server_name = QtStrings.trimmed(q.valueFully("sni"))
        if (q.has("server_name")) server_name = QtStrings.trimmed(q.valueFully("server_name"))
        if (q.has("insecure")) insecure = q.valueFully("insecure") in listOf("1", "true", "yes")
        if (q.has("allowInsecure")) insecure = q.valueFully("allowInsecure") in listOf("1", "true", "yes")
        if (q.has("mtu")) mtu = q.valueFully("mtu").toIntOrNull() ?: mtu
        if (q.has("idle_timeout")) idle_timeout = q.valueFully("idle_timeout")
        insecure = true // SSTP 导入全部打开允许不安全的连接
        if (serverPort == 0) serverPort = 443
        if (name.isEmpty()) name = server
        return server.isNotEmpty()
    }

    /** 自签证书很常见：跳过校验时明确标成 None，不冒充安全。 */
    override fun security(): SecurityInfo = SecurityInfo(
        label = "TLS",
        transport = "SSTP",
        level = if (insecure) SecurityLevel.None else SecurityLevel.Secure,
        caVerified = !insecure,
    )

    override fun parseFromJson(obj: JsonObject): Boolean {
        if (obj.isEmpty()) return false
        if (obj.contains("tag")) name = obj.string("tag")
        if (obj.contains("server")) server = QtStrings.trimmed(obj.string("server"))
        if (obj.contains("server_port")) serverPort = obj.int("server_port")
        if (obj.contains("username")) username = obj.string("username")
        if (obj.contains("password")) password = obj.string("password")
        if (obj.contains("server_name")) server_name = QtStrings.trimmed(obj.string("server_name"))
        if (obj.contains("insecure")) insecure = obj.bool("insecure")
        if (obj.contains("mtu")) mtu = obj.int("mtu")
        if (obj.contains("idle_timeout")) idle_timeout = obj.string("idle_timeout")
        dial.parseFromJson(obj)
        return true
    }

    override fun exportToJson(): JsonObject {
        val obj = JsonObject()
        obj["type"] = "sstp"
        if (name.isNotEmpty()) obj["tag"] = name
        obj["server"] = server
        obj["server_port"] = serverPort
        obj["username"] = username
        obj["password"] = password
        if (server_name.isNotEmpty()) obj["server_name"] = server_name
        obj["insecure"] = true
        obj["mtu"] = mtu
        if (idle_timeout.isNotEmpty()) obj["idle_timeout"] = idle_timeout
        obj.merge(dial.exportToJson())
        return obj
    }

    override fun build(ctx: BuildContext): BuildResult {
        val obj = JsonObject()
        obj["type"] = "sstp"
        obj["server"] = server
        obj["server_port"] = if (serverPort == 0) 443 else serverPort
        obj["username"] = username.ifEmpty { "vpn" }
        obj["password"] = password.ifEmpty { "vpn" }
        if (server_name.isNotEmpty()) obj["server_name"] = server_name
        obj["insecure"] = true // SSTP 全部允许不安全连接
        obj["mtu"] = mtu
        if (idle_timeout.isNotEmpty()) obj["idle_timeout"] = idle_timeout
        obj.merge(dial.build(ctx))
        return BuildResult(obj)
    }
}
