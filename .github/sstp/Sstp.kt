package io.nekohasekai.sagernet.outbound.types

import io.nekohasekai.sagernet.outbound.BuildContext
import io.nekohasekai.sagernet.outbound.BuildResult
import io.nekohasekai.sagernet.outbound.Outbound
import io.nekohasekai.sagernet.outbound.QtStrings
import io.nekohasekai.sagernet.outbound.SecurityInfo
import io.nekohasekai.sagernet.outbound.SecurityLevel
import io.nekohasekai.sagernet.outbound.json.JsonObject

/**
 * sstp：SSTP(PPP over TLS) 隧道当出站用。
 * 内核侧见 core/internal/protocol/sstp，JSON 字段名要与
 * OutboundOptions 的 json tag 一致。基类已提供 server/serverPort/dial。
 */
class Sstp : Outbound("sstp") {

    @JvmField var username: String = ""
    @JvmField var password: String = ""
    @JvmField var server_name: String = ""
    @JvmField var insecure: Boolean = false
    @JvmField var mtu: Int = 1400
    @JvmField var idle_timeout: String = ""

    override fun displayType(): String = "SSTP"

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
        obj["insecure"] = insecure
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
        obj["username"] = username
        obj["password"] = password
        if (server_name.isNotEmpty()) obj["server_name"] = server_name
        obj["insecure"] = insecure
        obj["mtu"] = mtu
        if (idle_timeout.isNotEmpty()) obj["idle_timeout"] = idle_timeout
        obj.merge(dial.build(ctx))
        return BuildResult(obj)
    }
}
