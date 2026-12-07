package io.github.yukinoshelly.buptlife.core.campus.jwgl

import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * Exact byte-for-byte Kotlin port of BUPT JWGL frontend password encoding:
 * plain = JSON string literal -> AES-128-ECB/PKCS5Padding(key = "qzkj1kjghd=876&*") -> Base64(Base64(cipher))
 */
object JwglPassword {
    private const val FRONTEND_KEY = "qzkj1kjghd=876&*"

    fun encode(password: String): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(FRONTEND_KEY.toByteArray(StandardCharsets.UTF_8), "AES"),
        )
        val encrypted = cipher.doFinal(toJsonStringLiteral(password).toByteArray(StandardCharsets.UTF_8))
        val firstBase64 = Base64.getEncoder().encode(encrypted)
        return Base64.getEncoder().encodeToString(firstBase64)
    }

    fun toJsonStringLiteral(value: String): String {
        val sb = StringBuilder(value.length + 4).append('"')
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (Character.isHighSurrogate(ch) && i + 1 < value.length && Character.isLowSurrogate(value[i + 1])) {
                        sb.append(ch).append(value[++i])
                    } else if (ch.code < 32 || Character.isSurrogate(ch)) {
                        sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
            i++
        }
        return sb.append('"').toString()
    }
}
