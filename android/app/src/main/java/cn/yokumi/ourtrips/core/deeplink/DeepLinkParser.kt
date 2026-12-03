package cn.yokumi.ourtrips.core.deeplink

import cn.yokumi.ourtrips.core.config.ServerConfig
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * 深链解析器：
 * - 自定义 scheme：`ourtrips://invite/<CODE>`、`ourtrips://invite?code=<CODE>`、
 *   `ourtrips:///invite/<CODE>`、`ourtrips://s/<slug>/<tab?>`、`ourtrips:///s/<slug>/<tab?>`
 * - 网页链接：`https://<origin>/invite/<CODE>`、`https://<origin>/s/<slug>/<view?>`
 * - http 同样解析（本地调试用），但 origin 必须与构建期 origin 完全一致；
 *   携带凭据（用户名/密码）的链接一律拒绝；query 里的 `origin=` 只用于核对，绝不能借此更换后端。
 */
object DeepLinkParser {
    const val URL_SCHEME = "ourtrips"

    /** 解析失败（不是本应用的链接、来源不符或邀请码非法）时返回 null。 */
    fun parse(rawUrl: String, origin: String): AppDeepLink? {
        val uri = runCatching { URI(trimmedUrl(rawUrl)) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val queryMap = parseQuery(uri.rawQuery)

        if (scheme == URL_SCHEME) {
            // 旧版链接可能携带 origin 参数标识后端；只核对，不允许借此更换后端。
            val queryOrigin = queryMap["origin"]
            if (queryOrigin != null && ServerConfig.normalizeOrigin(queryOrigin) != origin) return null

            val host = uri.host?.lowercase().orEmpty()
            val pathParts = pathSegments(uri)

            // ourtrips://invite/<CODE> 或 ourtrips://invite?code=<CODE>
            if (host == "invite") {
                val rawCode = pathParts.firstOrNull() ?: queryMap["code"].orEmpty()
                return sanitizeInviteCode(rawCode)?.let { AppDeepLink.Invite(PendingInviteLink(code = it)) }
            }

            // ourtrips:///invite/<CODE>
            if (pathParts.size >= 2 && pathParts[0].lowercase() == "invite") {
                return sanitizeInviteCode(pathParts[1])
                    ?.let { AppDeepLink.Invite(PendingInviteLink(code = it)) }
            }

            // ourtrips://s/<slug>/<tab?>
            if (host == "s") {
                val slug = pathParts.firstOrNull().orEmpty()
                if (slug.isEmpty()) return null
                val tab = pathParts.getOrNull(1)?.let(::parseTab)
                return AppDeepLink.Space(slug = slug, tab = tab)
            }

            // ourtrips:///s/<slug>/<tab?>
            if (pathParts.size >= 2 && pathParts[0].lowercase() == "s") {
                val slug = pathParts[1]
                if (slug.isEmpty()) return null
                val tab = pathParts.getOrNull(2)?.let(::parseTab)
                return AppDeepLink.Space(slug = slug, tab = tab)
            }

            return null
        }

        if (scheme == "https" || scheme == "http") {
            val sourceOrigin = originString(uri) ?: return null
            if (ServerConfig.normalizeOrigin(sourceOrigin) != origin) return null
            if (!uri.userInfo.isNullOrEmpty()) return null

            val pathParts = pathSegments(uri)
            // https://<host>/invite/<CODE>
            if (pathParts.size >= 2 && pathParts[0].lowercase() == "invite") {
                return sanitizeInviteCode(pathParts[1])
                    ?.let { AppDeepLink.Invite(PendingInviteLink(code = it)) }
            }
            // https://<host>/s/<slug>/<view?>
            if (pathParts.size >= 2 && pathParts[0].lowercase() == "s") {
                val slug = pathParts[1]
                if (slug.isEmpty()) return null
                val tab = pathParts.getOrNull(2)?.let(::parseTab)
                return AppDeepLink.Space(slug = slug, tab = tab)
            }
        }

        return null
    }

    /**
     * 从用户粘贴的文本里提取邀请码：输入本身就是可解析的邀请链接时返回码值，
     * 文本内嵌链接（如"加入 OurTrips：https://…/invite/ABCD1234"）时扫描整段文本，
     * 都不成立时原样返回输入。
     */
    fun extractInviteCode(rawInput: String, origin: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ""

        parse(trimmed, origin)?.let { link ->
            if (link is AppDeepLink.Invite) return link.invite.code
        }

        // 文本里内嵌的链接：按空白、常见包裹符与中英文标点切段逐个尝试。
        val tokenPattern = Regex("""[^\s<>"'：，；！？、（）《》「」【】]+""")
        for (token in tokenPattern.findAll(trimmed).map { it.value }) {
            parse(token, origin)?.let { link ->
                if (link is AppDeepLink.Invite) return link.invite.code
            }
        }

        return trimmed
    }

    /** 构建可用于本地测试或应用内兜底按钮的自定义 scheme 邀请链接。 */
    fun customSchemeInviteUrl(code: String): String = "$URL_SCHEME://invite/$code"

    // 邀请码：去空白、统一大写，2–64 位且仅限字母数字与 "-_"；不合法时返回 null。
    private fun sanitizeInviteCode(raw: String): String? {
        val cleaned = raw.trim().uppercase(Locale.ROOT)
        if (cleaned.length !in 2..64) return null
        val isAllowed = cleaned.all { it.isLetterOrDigit() || it == '-' || it == '_' }
        return cleaned.takeIf { isAllowed }
    }

    // 与 iOS parseTab 一致：map / trip(s) / calendar / review，其余不识别。
    private fun parseTab(segment: String): SpaceTab? = when (segment.lowercase()) {
        "map" -> SpaceTab.MAP
        "trip", "trips" -> SpaceTab.TRIPS
        "calendar" -> SpaceTab.CALENDAR
        "review" -> SpaceTab.REVIEW
        else -> null
    }

    // URL.pathComponents 等价：去掉首尾空段、逐段做百分号解码。
    private fun pathSegments(uri: URI): List<String> {
        val rawPath = uri.rawPath.orEmpty()
        if (rawPath.isEmpty() || rawPath == "/") return emptyList()
        return rawPath
            .split('/')
            .filter { it.isNotEmpty() }
            .map { segment -> decodeComponent(segment) }
    }

    // https://host[:port] 形式的 origin；默认端口省略，与 iOS originString 相同。
    private fun originString(uri: URI): String? {
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase().orEmpty()
        if (host.isEmpty()) return null
        val port = uri.port
        val isDefaultPort = (scheme == "https" && port == 443) || (scheme == "http" && port == 80)
        return if (port > 0 && !isDefaultPort) "$scheme://$host:$port" else "$scheme://$host"
    }

    // query 串解析为小写键到值的映射；重复键保留第一个，与 iOS 的 uniquingKeysWith 一致。
    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrEmpty()) return emptyMap()
        val map = linkedMapOf<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val name = pair.substringBefore('=', missingDelimiterValue = "")
            val value = pair.substringAfter('=', missingDelimiterValue = "")
            if (name.isEmpty()) continue
            val key = decodeComponent(name).lowercase()
            if (!map.containsKey(key)) map[key] = decodeComponent(value)
        }
        return map
    }

    // 百分号解码失败时原样返回。
    private fun decodeComponent(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private fun trimmedUrl(rawUrl: String): String = rawUrl.trim()
}
