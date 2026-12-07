package io.github.yukinoshelly.buptlife.core.campus.ucloud

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * Strict CAS callback URL & school host verifier (ported from v1.3.3 HomeworkFlow / AuthNavigationCheck).
 */
object CasTicket {
    const val CAS_LOGIN_URL = "https://auth.bupt.edu.cn/authserver/login?service=https://ucloud.bupt.edu.cn"
    private val TICKET_PATTERN = Regex("""^ST-[A-Za-z0-9._~-]{1,4096}$""")
    private val ALLOWED_HOSTS = setOf("auth.bupt.edu.cn", "ucloud.bupt.edu.cn")

    fun startUrl(renew: Boolean = false): String =
        if (renew) "$CAS_LOGIN_URL&renew=true" else CAS_LOGIN_URL

    fun isSchoolUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return false
        if (!"https".equals(uri.scheme, ignoreCase = true)) return false
        if (uri.rawUserInfo != null) return false
        if (uri.port != -1 && uri.port != 443) return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        return host in ALLOWED_HOSTS
    }

    /**
     * Extracts a CAS Service Ticket ONLY when the URL strictly matches:
     * https://ucloud.bupt.edu.cn[:443][/]?ticket=ST-...
     * Rejects http, foreign hosts, userinfo, non-443 ports, subpaths, fragment spoofing, duplicate tickets, whitespace.
     */
    fun extractCallbackTicket(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        if (rawUrl.any { it.isWhitespace() }) return null
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return null
        if (!"https".equals(uri.scheme, ignoreCase = true)) return null
        if (uri.rawUserInfo != null) return null
        if (uri.port != -1 && uri.port != 443) return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (host != "ucloud.bupt.edu.cn") return null
        val path = uri.rawPath ?: ""
        if (path.isNotEmpty() && path != "/") return null
        if (!uri.rawFragment.isNullOrEmpty()) return null
        val rawQuery = uri.rawQuery ?: return null

        val tickets = mutableListOf<String>()
        for (pair in rawQuery.split("&")) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = if (eq >= 0) pair.substring(0, eq) else pair
            val rawVal = if (eq >= 0) pair.substring(eq + 1) else ""
            if (key == "ticket") {
                if (rawVal.contains("%20", ignoreCase = true) || rawVal.contains("+")) return null
                val decoded = runCatching { URLDecoder.decode(rawVal, "UTF-8") }.getOrNull() ?: return null
                tickets += decoded
            }
        }
        if (tickets.size != 1) return null
        val ticket = tickets.single()
        return if (TICKET_PATTERN.matches(ticket)) ticket else null
    }
}
