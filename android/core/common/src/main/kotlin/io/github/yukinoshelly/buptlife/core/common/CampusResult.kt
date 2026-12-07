package io.github.yukinoshelly.buptlife.core.common

import java.time.Instant

sealed class CampusError(val code: String, open val userMessage: String) {
    data class CredentialsMissing(val field: String) :
        CampusError("missing-$field", "请先填写学号与密码")

    data object Network :
        CampusError("network-unreachable", "无法连接学校服务，请检查校园网或校园 VPN")

    data object Timeout :
        CampusError("upstream-timeout", "连接学校服务超时，请稍后重试")

    data object Tls :
        CampusError("tls-error", "安全连接校验失败，拒绝降级为明文传输")

    data object SessionExpired :
        CampusError("session-expired", "登录会话已过期，请重新登录")

    data class Captcha(
        val challenge: String,
        val imageBase64: String? = null,
        val captchaId: String? = null,
    ) : CampusError("captcha-required", "学校要求输入验证码")

    data object CaptchaExpired :
        CampusError("captcha-expired", "验证码会话已超过 5 分钟，请重新获取")

    data class BadCredentials(val detail: String? = null) :
        CampusError("bad-credentials", detail ?: "学号、密码或验证码不正确")

    data class OcrFailed(val detail: String = "验证码自动识别失败") :
        CampusError("ocr-failed", detail)

    data class RateLimited(val nextAllowedAt: Instant, val reason: String) :
        CampusError("rate-limited", reason)

    data class FileTooLarge(val maxBytes: Long) :
        CampusError("file-too-large", "文件超过 ${maxBytes / (1024 * 1024)} MB 上限")

    data class Forbidden(val reason: String) :
        CampusError("domain-forbidden", reason)

    data class Parse(val stage: String, val detail: String) :
        CampusError("parse-error", "学校返回数据结构异常（$stage）：$detail")

    data class MutationFailed(val stage: String, val detail: String) :
        CampusError("submit-failed", detail)

    data class Upstream(val httpStatus: Int, val upstreamCode: String?, val detail: String?) :
        CampusError("upstream-error", detail ?: "学校服务返回错误（HTTP $httpStatus）")
}

sealed interface CampusResult<out T> {
    data class Ok<T>(val value: T) : CampusResult<T>
    data class Err(val error: CampusError) : CampusResult<Nothing>

    val isOk: Boolean get() = this is Ok
    val isErr: Boolean get() = this is Err

    fun getOrNull(): T? = (this as? Ok)?.value
    fun errorOrNull(): CampusError? = (this as? Err)?.error

    fun <R> map(transform: (T) -> R): CampusResult<R> = when (this) {
        is Ok -> Ok(transform(value))
        is Err -> this
    }
}
