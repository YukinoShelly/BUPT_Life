package io.github.yukinoshelly.buptlife.core.common

import java.net.InetAddress
import java.net.URI
import java.util.Locale

object Redactor {
    private val SENSITIVE_KV = Regex(
        """(?i)(password|pwd|access_token|refresh_token|blade-auth|authorization|set-cookie|cookie|ticket|ocr_?token|token)(\s*[:=]\s*["']?)([^"'\s&;,}]+)""",
    )
    private val STUDENT_ID = Regex("""(?<!\d)(20\d{2})(\d{4})(\d{2})(?!\d)""")

    fun scrub(input: String): String {
        val maskedSecrets = SENSITIVE_KV.replace(input) { m ->
            "${m.groupValues[1]}${m.groupValues[2]}[REDACTED]"
        }
        return STUDENT_ID.replace(maskedSecrets) { m ->
            "${m.groupValues[1]}****${m.groupValues[3]}"
        }
    }

    fun maskStudentId(studentId: String): String {
        val trimmed = studentId.trim()
        return if (trimmed.length >= 6) {
            "${trimmed.take(4)}****${trimmed.takeLast(2)}"
        } else {
            "****"
        }
    }
}

object DomainGuard {
    private val PERMITTED_EXACT = setOf(
        "jwglweixin.bupt.edu.cn",
        "auth.bupt.edu.cn",
        "apiucloud.bupt.edu.cn",
        "ucloud.bupt.edu.cn",
    )

    fun validateSchoolAttachmentUrl(rawUrl: String): CampusResult<URI> {
        val uri = parseStrictHttpsUri(rawUrl) ?: return CampusResult.Err(
            CampusError.Forbidden("仅允许安全 HTTPS 学校域名附件链接"),
        )
        val host = uri.host.lowercase(Locale.ROOT)
        if (host == "bupt.edu.cn" || host.endsWith(".bupt.edu.cn")) {
            return CampusResult.Ok(uri)
        }
        return CampusResult.Err(CampusError.Forbidden("拒绝连接学校白名单外域名：$host"))
    }

    fun validateCampusRequestUrl(
        rawUrl: String,
        allowOcr: Boolean = false,
        customGatewayHost: String? = null,
        allowLocalhostForTest: Boolean = false,
    ): CampusResult<URI> {
        val uri = try {
            URI(rawUrl)
        } catch (_: Exception) {
            return CampusResult.Err(CampusError.Forbidden("非法 URL"))
        }
        val host = uri.host?.lowercase(Locale.ROOT)
            ?: return CampusResult.Err(CampusError.Forbidden("缺少主机名"))
        if (allowLocalhostForTest && (host == "localhost" || host == "127.0.0.1")) {
            return CampusResult.Ok(uri)
        }
        if (!"https".equals(uri.scheme, ignoreCase = true) || uri.rawUserInfo != null || (uri.port != -1 && uri.port != 443)) {
            return CampusResult.Err(CampusError.Forbidden("仅允许标准 HTTPS 443 请求且禁止携带 userinfo"))
        }
        if (host in PERMITTED_EXACT || host.endsWith(".bupt.edu.cn")) {
            return CampusResult.Ok(uri)
        }
        if (allowOcr && host == "ocr.byrdocs.org") {
            return CampusResult.Ok(uri)
        }
        if (!customGatewayHost.isNullOrBlank() && host == customGatewayHost.lowercase(Locale.ROOT)) {
            return CampusResult.Ok(uri)
        }
        return CampusResult.Err(CampusError.Forbidden("拒绝访问未授权域名：$host"))
    }

    /** SSRF protection for remote URL uploads: enforces HTTPS & blocks loopback/private/link-local hosts. */
    fun validateRemoteUploadSourceUrl(rawUrl: String, allowLocalhostForTest: Boolean = false): CampusResult<URI> {
        val uri = try {
            URI(rawUrl)
        } catch (_: Exception) {
            return CampusResult.Err(CampusError.Forbidden("远程文件 URL 格式非法"))
        }
        val host = uri.host?.lowercase(Locale.ROOT)
            ?: return CampusResult.Err(CampusError.Forbidden("远程 URL 缺少主机名"))
        if (allowLocalhostForTest && (host == "localhost" || host == "127.0.0.1")) {
            return CampusResult.Ok(uri)
        }
        if (!"https".equals(uri.scheme, ignoreCase = true) || uri.rawUserInfo != null) {
            return CampusResult.Err(CampusError.Forbidden("远程上传源仅支持 HTTPS 且禁止携带凭据"))
        }
        if (isPrivateOrReservedHost(host)) {
            return CampusResult.Err(CampusError.Forbidden("SSRF 防护：禁止访问内网或回环地址 $host"))
        }
        return CampusResult.Ok(uri)
    }

    fun isPrivateOrReservedHost(host: String): Boolean {
        val clean = host.trim().trimStart('[').trimEnd(']').lowercase(Locale.ROOT)
        if (clean == "localhost" || clean.endsWith(".local") || clean.endsWith(".internal")) return true
        // Fast literal IP check without triggering unnecessary DNS leaks for obvious IPs
        val ipv4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(clean)
        if (ipv4 != null) {
            val a = ipv4.groupValues[1].toInt()
            val b = ipv4.groupValues[2].toInt()
            if (a == 127 || a == 10 || a == 0) return true
            if (a == 169 && b == 254) return true
            if (a == 192 && b == 168) return true
            if (a == 172 && b in 16..31) return true
            if (a == 100 && b in 64..127) return true
            return false
        }
        if (clean == "::1" || clean.startsWith("fc") || clean.startsWith("fd") || clean.startsWith("fe80:")) return true
        return try {
            val addr = InetAddress.getByName(clean)
            addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isAnyLocalAddress
        } catch (_: Exception) {
            false
        }
    }

    private fun parseStrictHttpsUri(raw: String): URI? {
        if (raw.isBlank()) return null
        return try {
            val uri = URI(raw)
            if (!"https".equals(uri.scheme, ignoreCase = true)) return null
            if (uri.host.isNullOrBlank() || uri.rawUserInfo != null) return null
            if (uri.port != -1 && uri.port != 443) return null
            uri
        } catch (_: Exception) {
            null
        }
    }
}
