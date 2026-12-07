package io.github.yukinoshelly.buptlife.core.campus.ucloud

import io.github.yukinoshelly.buptlife.core.campus.jwgl.JwglJson
import io.github.yukinoshelly.buptlife.core.common.CampusError
import io.github.yukinoshelly.buptlife.core.common.CampusResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

data class UcloudRole(
    val id: String,
    val roleName: String,
    val roleCode: String = "",
)

data class UcloudTokenSession(
    val userId: String,
    val userName: String,
    val realName: String,
    val accessToken: String,
    val refreshToken: String,
    val roleId: String,
    val roles: List<UcloudRole> = emptyList(),
)

interface UcloudSessionStore {
    fun read(): UcloudTokenSession?
    fun write(session: UcloudTokenSession)
    fun clear()
}

class InMemoryUcloudSessionStore(initial: UcloudTokenSession? = null) : UcloudSessionStore {
    @Volatile private var value: UcloudTokenSession? = initial
    override fun read(): UcloudTokenSession? = value
    override fun write(session: UcloudTokenSession) { value = session }
    override fun clear() { value = null }
}

class UcloudAuth(
    private val apiBaseUrl: String = DEFAULT_API_BASE,
    private val store: UcloudSessionStore = InMemoryUcloudSessionStore(),
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val clock: Clock = Clock.systemUTC(),
) {
    companion object {
        const val DEFAULT_API_BASE = "https://apiucloud.bupt.edu.cn"
        const val PORTAL_BASIC = "Basic cG9ydGFsOnBvcnRhbF9zZWNyZXQ="
        const val TENANT_ID = "000000"
        const val STUDENT_IDENTITY = "JS005:1528800428957896705"
        const val TOKEN_SKEW_SECONDS = 60L

        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()

        fun isJwtExpired(token: String?, nowSeconds: Long, skewSeconds: Long = TOKEN_SKEW_SECONDS): Boolean {
            if (token.isNullOrBlank()) return true
            val parts = token.split(".")
            if (parts.size < 2) return true
            return try {
                var b64 = parts[1].replace('-', '+').replace('_', '/')
                while (b64.length % 4 != 0) b64 += "="
                val decoded = String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8)
                val payload = json.parseToJsonElement(decoded).jsonObject
                val exp = payload["exp"]?.jsonPrimitive?.longOrNull ?: return true
                exp < (nowSeconds + skewSeconds)
            } catch (_: Exception) {
                true
            }
        }
    }

    private val refreshMutex = Mutex()
    private val versionLock = Any()
    @Volatile private var sessionVersion: Long = 0L

    fun currentVersion(): Long = synchronized(versionLock) { sessionVersion }

    fun signOut() {
        synchronized(versionLock) {
            sessionVersion++
            store.clear()
        }
    }

    /**
     * 3-step OAuth ticket exchange:
     * 1. POST /ykt-basics/oauth/token (grant_type=third)
     * 2. GET /ykt-basics/userroledomaindept/listByUserId
     * 3. POST /ykt-basics/oauth/token (multipart grant_type=refresh_token + identity=studentRoleId)
     */
    suspend fun signInWithTicket(ticket: String): CampusResult<UcloudTokenSession> {
        val valid = if (ticket.matches(Regex("""^ST-[A-Za-z0-9._~-]{1,4096}$"""))) ticket else null
        if (valid == null) {
            return CampusResult.Err(CampusError.BadCredentials("无效的 CAS ticket"))
        }
        val startVersion = synchronized(versionLock) { ++sessionVersion }

        val form = FormBody.Builder()
            .add("ticket", valid)
            .add("grant_type", "third")
            .build()
        val initialRes = executeJson(
            Request.Builder()
                .url("${apiBaseUrl.trimEnd('/')}/ykt-basics/oauth/token")
                .post(form)
                .header("Authorization", PORTAL_BASIC)
                .header("tenant-id", TENANT_ID)
                .header("Referer", "https://ucloud.bupt.edu.cn/")
                .build(),
        )
        val initial = when (initialRes) {
            is CampusResult.Ok -> initialRes.value
            is CampusResult.Err -> return initialRes
        }
        val initialRefresh = JwglJson.text(initial, "refresh_token")
        if (initialRefresh.isEmpty()) {
            return CampusResult.Err(CampusError.Parse("oauth-ticket", "初始登录响应缺少 refresh_token"))
        }

        val rolesRes = fetchRoles(initialRefresh)
        val roles = when (rolesRes) {
            is CampusResult.Ok -> rolesRes.value
            is CampusResult.Err -> return rolesRes
        }
        if (roles.isEmpty()) {
            return CampusResult.Err(CampusError.BadCredentials("该账号在教学云没有任何角色"))
        }
        val chosenRole = selectStudentRole(roles)
        val scopedRes = exchangeRefreshToken(initialRefresh, chosenRole.id, roles)
        val scoped = when (scopedRes) {
            is CampusResult.Ok -> scopedRes.value
            is CampusResult.Err -> return scopedRes
        }
        if (scoped.userId.isEmpty()) {
            return CampusResult.Err(CampusError.Parse("oauth-scope", "教学云未返回用户编号 user_id"))
        }

        synchronized(versionLock) {
            if (sessionVersion != startVersion) {
                return CampusResult.Err(CampusError.SessionExpired)
            }
            store.write(scoped)
            sessionVersion++
        }
        return CampusResult.Ok(scoped)
    }

    /**
     * Single-flight concurrent token renewal with 60s skew and account-switch version fence.
     */
    suspend fun ensureValidSession(
        forceRefresh: Boolean = false,
        failedAccessToken: String? = null,
    ): CampusResult<UcloudTokenSession> {
        val startVersion = currentVersion()
        val nowSec = clock.instant().epochSecond
        val current = store.read() ?: return CampusResult.Err(CampusError.SessionExpired)

        if (!forceRefresh && !isJwtExpired(current.accessToken, nowSec)) {
            return CampusResult.Ok(current)
        }

        return refreshMutex.withLock {
            if (currentVersion() != startVersion) {
                return@withLock CampusResult.Err(CampusError.SessionExpired)
            }
            val latest = store.read() ?: return@withLock CampusResult.Err(CampusError.SessionExpired)
            val lockNow = clock.instant().epochSecond
            if (!forceRefresh && !isJwtExpired(latest.accessToken, lockNow)) {
                return@withLock CampusResult.Ok(latest)
            }
            if (failedAccessToken != null && latest.accessToken != failedAccessToken && !isJwtExpired(latest.accessToken, lockNow)) {
                return@withLock CampusResult.Ok(latest)
            }
            if (isJwtExpired(latest.refreshToken, lockNow, skewSeconds = 0L)) {
                return@withLock CampusResult.Err(CampusError.SessionExpired)
            }

            val refreshed = exchangeRefreshToken(latest.refreshToken, latest.roleId, latest.roles)
            when (refreshed) {
                is CampusResult.Err -> CampusResult.Err(CampusError.SessionExpired)
                is CampusResult.Ok -> {
                    val merged = refreshed.value.copy(
                        refreshToken = refreshed.value.refreshToken.ifBlank { latest.refreshToken },
                        roleId = latest.roleId,
                        roles = latest.roles,
                    )
                    synchronized(versionLock) {
                        if (sessionVersion != startVersion) {
                            return@withLock CampusResult.Err(CampusError.SessionExpired)
                        }
                        store.write(merged)
                    }
                    CampusResult.Ok(merged)
                }
            }
        }
    }

    private suspend fun fetchRoles(token: String): CampusResult<List<UcloudRole>> {
        val res = executeJson(
            Request.Builder()
                .url("${apiBaseUrl.trimEnd('/')}/ykt-basics/userroledomaindept/listByUserId")
                .get()
                .header("Accept", "application/json, text/plain, */*")
                .header("Authorization", PORTAL_BASIC)
                .header("Blade-Auth", token)
                .header("tenant-id", TENANT_ID)
                .header("Referer", "https://ucloud.bupt.edu.cn/")
                .build(),
        )
        return res.map { obj ->
            val arr = obj["data"] as? JsonArray ?: JsonArray(emptyList())
            arr.mapNotNull { el ->
                val item = el as? JsonObject ?: return@mapNotNull null
                val id = JwglJson.text(item, "id")
                val name = JwglJson.text(item, "roleName", "name")
                val code = JwglJson.text(item, "roleCode")
                if (id.isNotEmpty()) UcloudRole(id, name, code) else null
            }
        }
    }

    private suspend fun exchangeRefreshToken(
        refreshToken: String,
        roleId: String,
        roles: List<UcloudRole>,
    ): CampusResult<UcloudTokenSession> {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("grant_type", "refresh_token")
            .addFormDataPart("refresh_token", refreshToken)
            .apply { if (roleId.isNotBlank()) addFormDataPart("identity", roleId) }
            .build()
        val res = executeJson(
            Request.Builder()
                .url("${apiBaseUrl.trimEnd('/')}/ykt-basics/oauth/token")
                .post(body)
                .header("Accept", "application/json, text/plain, */*")
                .header("Authorization", PORTAL_BASIC)
                .header("tenant-id", TENANT_ID)
                .header("Referer", "https://ucloud.bupt.edu.cn/")
                .build(),
        )
        return res.map { obj ->
            val access = JwglJson.text(obj, "access_token")
            val claims = decodeJwtClaims(access)
            UcloudTokenSession(
                userId = JwglJson.text(obj, "user_id", "userId")
                    .ifEmpty { JwglJson.text(claims, "user_id", "userId", "sub") },
                userName = JwglJson.text(obj, "user_name", "userName", "account")
                    .ifEmpty { JwglJson.text(claims, "user_name", "userName", "account") },
                realName = JwglJson.text(obj, "real_name", "realName", "nick_name")
                    .ifEmpty { JwglJson.text(claims, "real_name", "realName", "nick_name") },
                accessToken = access,
                refreshToken = JwglJson.text(obj, "refresh_token").ifBlank { refreshToken },
                roleId = roleId,
                roles = roles,
            )
        }
    }

    private fun decodeJwtClaims(token: String): JsonObject? {
        if (token.isBlank()) return null
        val parts = token.split(".")
        if (parts.size < 2) return null
        return runCatching {
            var b64 = parts[1].replace('-', '+').replace('_', '/')
            while (b64.length % 4 != 0) b64 += "="
            val decoded = String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8)
            json.parseToJsonElement(decoded).jsonObject
        }.getOrNull()
    }

    private fun selectStudentRole(roles: List<UcloudRole>): UcloudRole =
        roles.firstOrNull {
            it.roleName.contains("学生") ||
                it.roleName.equals("student", ignoreCase = true) ||
                it.roleCode.equals("JS005", ignoreCase = true) ||
                it.id.startsWith("JS005")
        } ?: roles.first()

    private suspend fun executeJson(request: Request): CampusResult<JsonObject> = withContext(Dispatchers.IO) {
        try {
            httpClient.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext CampusResult.Err(CampusError.SessionExpired)
                }
                if (!resp.isSuccessful) {
                    return@withContext CampusResult.Err(CampusError.Upstream(resp.code, null, "HTTP ${resp.code}"))
                }
                val parsed = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                    ?: return@withContext CampusResult.Err(CampusError.Parse("ucloud-auth", "响应不是有效 JSON"))
                CampusResult.Ok(parsed)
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
}
