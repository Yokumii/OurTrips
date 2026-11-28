package cn.yokumi.ourtrips.core.config

import cn.yokumi.ourtrips.BuildConfig
import java.net.URI

/** 构建期固定的后端 origin，与 iOS 的 ServerConfig 对应。 */
object ServerConfig {

    /** 由 app/build.gradle.kts 的 ourtrips.apiOrigin 注入；缺失或无效说明构建配置有误。 */
    val currentOrigin: String = normalizeOrigin(BuildConfig.OURTRIPS_API_ORIGIN)
        ?: error("OURTRIPS_API_ORIGIN 构建配置缺失或无效")

    /**
     * 把地址规范化为 `scheme://host[:port]`：默认端口省略，主机名转小写。
     * 只接受 origin 本身，带凭据、路径、查询串或片段时返回 null。
     */
    fun normalizeOrigin(raw: String): String? {
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null
        if (uri.rawUserInfo != null) return null
        val host = uri.host?.lowercase() ?: return null
        if (host.isEmpty()) return null
        val path = uri.rawPath.orEmpty()
        if (path.isNotEmpty() && path != "/") return null
        if (uri.rawQuery != null || uri.rawFragment != null) return null
        val port = uri.port
        if (port != -1) {
            if (port !in 1..65535) return null
            val isDefaultPort = (scheme == "https" && port == 443) || (scheme == "http" && port == 80)
            if (!isDefaultPort) return "$scheme://$host:$port"
        }
        return "$scheme://$host"
    }
}
