package io.github.yukinoshelly.buptlife.core.campus.jwgl

import io.github.yukinoshelly.buptlife.core.common.CampusError
import io.github.yukinoshelly.buptlife.core.common.CampusResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

data class JwglLoginSession(
    val userNo: String,
    val token: String,
    val name: String,
)

class JwglClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    companion object {
        const val ORIGIN = "https://jwglweixin.bupt.edu.cn"
        const val DEFAULT_BASE_URL = "$ORIGIN/bjyddx"
        const val MAX_BODY_BYTES = 4 * 1024 * 1024

        private val EXPIRED_REGEX = Regex(
            """请(?:先|重新)登录|尚未登录|未登录|登录(?:状态)?(?:已)?(?:失效|过期|超时)|token\s*(?:已)?(?:失效|过期|无效)|(?:expired|invalid)\s+token|token\s+(?:is\s+)?(?:expired|invalid)""",
            RegexOption.IGNORE_CASE,
        )

        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()
    }

    suspend fun login(
        userNo: String,
        password: String,
        captchaData: String = "",
        codeVal: String = "",
    ): CampusResult<JwglLoginSession> {
        if (userNo.isBlank()) return CampusResult.Err(CampusError.CredentialsMissing("username"))
        if (password.isEmpty()) return CampusResult.Err(CampusError.CredentialsMissing("password"))
        val encoded = JwglPassword.encode(password)
        return post(
            path = "/login",
            token = "",
            isLogin = true,
            params = listOf(
                "userNo" to userNo.trim(),
                "pwd" to encoded,
                "encode" to "1",
                "captchaData" to captchaData,
                "codeVal" to codeVal,
            ),
        ).map { root ->
            val data = root["data"] as? JsonObject
            val token = JwglJson.text(data, "token")
            val name = JwglJson.text(data, "name", "userName")
            JwglLoginSession(userNo.trim(), token, name)
        }.let { res ->
            if (res is CampusResult.Ok && res.value.token.isBlank()) {
                CampusResult.Err(CampusError.Parse("login", "登录响应缺少 token"))
            } else {
                res
            }
        }
    }

    suspend fun teachingWeeks(token: String): CampusResult<JsonObject> =
        post("/teachingWeek", token, isLogin = false)

    suspend fun timetableModes(token: String): CampusResult<JsonObject> =
        post("/Get_sjkbms", token, isLogin = false)

    suspend fun curriculum(token: String, week: Int, kbjcmsid: String = ""): CampusResult<JsonObject> =
        post(
            path = "/student/curriculum",
            token = token,
            isLogin = false,
            params = buildList {
                add("week" to week.toString())
                if (kbjcmsid.isNotBlank()) add("kbjcmsid" to kbjcmsid)
            },
        )

    suspend fun exams(token: String): CampusResult<JsonObject> =
        post("/student/examinationArrangement", token, isLogin = false)

    suspend fun currentTerm(token: String): CampusResult<JsonObject> =
        post("/currentTerm", token, isLogin = false)

    suspend fun termGpa(token: String, semester: String): CampusResult<JsonObject> =
        post("/student/termGPA", token, isLogin = false, params = listOf("semester" to semester))

    suspend fun todayClassrooms(token: String, campusId: String): CampusResult<JsonObject> =
        post("/todayClassrooms", token, isLogin = false, params = listOf("campusId" to campusId))

    /**
     * Executes a JWGL request with at most 1 silent re-login retry if SessionExpired is returned.
     */
    suspend fun <T> withSilentRelogin(
        currentToken: String,
        relogin: (suspend () -> CampusResult<JwglLoginSession>)?,
        block: suspend (token: String) -> CampusResult<T>,
    ): CampusResult<T> {
        val first = block(currentToken)
        if (first is CampusResult.Err && first.error is CampusError.SessionExpired && relogin != null) {
            return when (val refreshed = relogin()) {
                is CampusResult.Ok -> block(refreshed.value.token)
                is CampusResult.Err -> {
                    // Never surface captcha from silent background re-login; degrade to SessionExpired
                    if (refreshed.error is CampusError.Captcha) {
                        CampusResult.Err(CampusError.SessionExpired)
                    } else {
                        refreshed
                    }
                }
            }
        }
        return first
    }

    private suspend fun post(
        path: String,
        token: String,
        isLogin: Boolean,
        params: List<Pair<String, String>> = emptyList(),
    ): CampusResult<JsonObject> = withContext(Dispatchers.IO) {
        try {
            val urlBuilder = "${baseUrl.trimEnd('/')}$path".toHttpUrl().newBuilder()
            for ((k, v) in params) {
                if (v.isNotEmpty() || isLogin) {
                    urlBuilder.addQueryParameter(k, v)
                }
            }
            val reqBuilder = Request.Builder()
                .url(urlBuilder.build())
                .post(ByteArray(0).toRequestBody(null))
                .header("Accept", "application/json, text/plain, */*")
                .header("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
                .header("Origin", ORIGIN)
                .header("Referer", "$ORIGIN/")
            if (token.isNotBlank()) {
                reqBuilder.header("token", token)
            }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val rawBody = readBoundedString(resp.body?.byteStream(), MAX_BODY_BYTES)
                    ?: return@withContext CampusResult.Err(CampusError.Upstream(resp.code, null, "响应体超过 4 MB 上限"))
                checked(resp.code, rawBody, isLogin)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SocketTimeoutException) {
            CampusResult.Err(CampusError.Timeout)
        } catch (_: SSLException) {
            CampusResult.Err(CampusError.Tls)
        } catch (_: IOException) {
            CampusResult.Err(CampusError.Network)
        }
    }

    internal fun checked(status: Int, body: String, isLogin: Boolean): CampusResult<JsonObject> {
        val root = try {
            json.parseToJsonElement(body).jsonObject
        } catch (_: Exception) {
            return if (status == 401 || status == 403) {
                CampusResult.Err(if (isLogin) CampusError.BadCredentials("移动教务拒绝了本次登录") else CampusError.SessionExpired)
            } else {
                CampusResult.Err(CampusError.Upstream(status, null, "移动教务未返回可识别的 JSON（HTTP $status）"))
            }
        }

        val codeStr = JwglJson.text(root, "code")
        val codeInt = codeStr.toIntOrNull() ?: -1
        val msg = JwglJson.text(root, "msg", "message")

        // Stage 2: Login captcha challenge
        if (isLogin && codeInt != 1 && (msg.contains("验证码") || msg.lowercase(Locale.ROOT).contains("captcha"))) {
            val data = root["data"] as? JsonObject
            val challenge = JwglJson.text(data, "captchaData").ifEmpty { JwglJson.text(root, "captchaData") }
            val image = JwglJson.text(data, "captchaImage", "imageBase64")
                .ifEmpty { JwglJson.text(root, "captchaImage", "imageBase64") }
            return CampusResult.Err(CampusError.Captcha(challenge = challenge, imageBase64 = image.ifEmpty { null }))
        }

        // Stage 3: Soft 2xx session expiry detection
        val softExpired = !isLogin && status in 200..299 && codeInt != 1 && EXPIRED_REGEX.containsMatchIn(msg)
        if (status == 401 || status == 403 || codeInt == 401 || codeInt == 403 || softExpired) {
            return CampusResult.Err(if (isLogin) CampusError.BadCredentials("移动教务拒绝了本次登录") else CampusError.SessionExpired)
        }

        // Stage 5: General failure
        if (status !in 200..299 || codeInt != 1) {
            return if (isLogin && status in 200..299) {
                CampusResult.Err(CampusError.BadCredentials(msg.ifEmpty { "学号或密码错误" }))
            } else {
                CampusResult.Err(CampusError.Upstream(status, codeStr.ifEmpty { null }, msg.ifEmpty { null }))
            }
        }
        return CampusResult.Ok(root)
    }

    private fun readBoundedString(stream: java.io.InputStream?, maxBytes: Int): String? {
        if (stream == null) return ""
        val buf = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (true) {
            val n = stream.read(chunk)
            if (n == -1) break
            if (buf.size() + n > maxBytes) return null
            buf.write(chunk, 0, n)
        }
        return buf.toString(Charsets.UTF_8.name())
    }
}

object JwglJson {
    fun text(obj: JsonObject?, vararg keys: String): String {
        if (obj == null) return ""
        for (k in keys) {
            val el = obj[k] ?: continue
            if (el is JsonNull) continue
            val raw = when (el) {
                is JsonPrimitive -> el.content.trim()
                else -> el.toString().trim()
            }
            if (raw.isNotEmpty() && !raw.equals("null", ignoreCase = true)) {
                return raw
            }
        }
        return ""
    }

    fun array(obj: JsonObject?, vararg keys: String): JsonArray? {
        if (obj == null) return null
        for (k in keys) {
            val el = obj[k]
            if (el is JsonArray) return el
        }
        return null
    }

    fun obj(el: JsonElement?): JsonObject? = el as? JsonObject
}
