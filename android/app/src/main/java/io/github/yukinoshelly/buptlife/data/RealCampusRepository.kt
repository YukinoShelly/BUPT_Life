package io.github.yukinoshelly.buptlife.data

import io.github.yukinoshelly.buptlife.core.campus.jwgl.JwglClient
import io.github.yukinoshelly.buptlife.core.campus.jwgl.JwglJson
import io.github.yukinoshelly.buptlife.core.campus.jwgl.JwglLoginSession
import io.github.yukinoshelly.buptlife.core.campus.jwgl.JwglParsers
import io.github.yukinoshelly.buptlife.core.campus.jwgl.TimetableAssembler
import io.github.yukinoshelly.buptlife.core.campus.jwgl.TimetableSnapshot
import io.github.yukinoshelly.buptlife.core.campus.sync.SyncCoordinator
import io.github.yukinoshelly.buptlife.core.campus.sync.SyncSource
import io.github.yukinoshelly.buptlife.core.campus.ucloud.CasTicket
import io.github.yukinoshelly.buptlife.core.campus.ucloud.SubmissionCoordinator
import io.github.yukinoshelly.buptlife.core.campus.ucloud.SubmissionSession
import io.github.yukinoshelly.buptlife.core.campus.ucloud.UcloudAuth
import io.github.yukinoshelly.buptlife.core.campus.ucloud.UcloudClient
import io.github.yukinoshelly.buptlife.core.campus.ucloud.UcloudTokenSession
import io.github.yukinoshelly.buptlife.core.campus.ucloud.WorksPatrolResult
import io.github.yukinoshelly.buptlife.core.common.CampusError
import io.github.yukinoshelly.buptlife.core.common.CampusResult
import io.github.yukinoshelly.buptlife.core.common.DomainGuard
import io.github.yukinoshelly.buptlife.core.importer.CsvImportResult
import io.github.yukinoshelly.buptlife.core.importer.IcsExporter
import io.github.yukinoshelly.buptlife.core.importer.LedgerCsv
import io.github.yukinoshelly.buptlife.core.model.Activity
import io.github.yukinoshelly.buptlife.core.model.CampusId
import io.github.yukinoshelly.buptlife.core.model.ClassroomSlot
import io.github.yukinoshelly.buptlife.core.model.CourseWithMeetings
import io.github.yukinoshelly.buptlife.core.model.Exam
import io.github.yukinoshelly.buptlife.core.model.GoingSite
import io.github.yukinoshelly.buptlife.core.model.Grade
import io.github.yukinoshelly.buptlife.core.model.Term
import io.github.yukinoshelly.buptlife.core.model.UcloudCourse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

data class JwglFullSyncPayload(
    val snapshot: TimetableSnapshot?,
    val term: Term?,
    val exams: List<Exam>?,
    val grades: List<Grade>?,
    val warnings: List<String> = emptyList(),
)

data class UcloudFullSyncPayload(
    val courses: List<UcloudCourse>,
    val goingSites: List<GoingSite>,
    val undoneActivities: List<Activity>,
    val warnings: List<String> = emptyList(),
)

class RealCampusRepository(
    val vault: CredentialVault,
) {
    val jwglClient: JwglClient = JwglClient()
    val ucloudAuth: UcloudAuth = UcloudAuth(store = vault)
    val ucloudClient: UcloudClient = UcloudClient(auth = ucloudAuth)
    val submissionCoordinator: SubmissionCoordinator = SubmissionCoordinator(ucloudClient)
    val syncCoordinator: SyncCoordinator = SyncCoordinator()

    companion object {
        const val CAS_LOGIN_URL = "https://auth.bupt.edu.cn/authserver/login?service=https%3A%2F%2Fucloud.bupt.edu.cn"
        val CAMPUS_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    }

    // ─── JWGL (移动教务) ────────────────────────────────────────────────────

    suspend fun loginJwgl(
        userNo: String,
        password: String,
        rememberPassword: Boolean,
    ): CampusResult<JwglLoginSession> {
        val res = jwglClient.login(userNo = userNo.trim(), password = password)
        if (res is CampusResult.Ok) {
            vault.saveJwgl(
                StoredJwglCredentials(
                    userNo = res.value.userNo,
                    name = res.value.name,
                    token = res.value.token,
                    password = if (rememberPassword) password else null,
                ),
            )
        }
        return res
    }

    fun logoutJwgl() {
        vault.clearJwgl()
    }

    private suspend fun <T> withJwglToken(block: suspend (String) -> CampusResult<T>): CampusResult<T> {
        val creds = vault.readJwgl()
            ?: return CampusResult.Err(CampusError.CredentialsMissing("移动教务未登录"))
        val reloginFn: (suspend () -> CampusResult<JwglLoginSession>)? = creds.password?.let { pwd ->
            suspend {
                val re = jwglClient.login(creds.userNo, pwd)
                if (re is CampusResult.Ok) {
                    vault.writeJwgl(re.value, rememberedPassword = pwd)
                }
                re
            }
        }
        return jwglClient.withSilentRelogin(
            currentToken = creds.token,
            relogin = reloginFn,
            block = block,
        )
    }

    suspend fun syncJwglAll(
        existingCourses: List<CourseWithMeetings>,
        manual: Boolean = true,
    ): CampusResult<JwglFullSyncPayload> {
        var payload: JwglFullSyncPayload? = null
        val gate = syncCoordinator.run(SyncSource.JWGL_TIMETABLE, manual = manual) {
            val res = fetchJwglAllInternal(existingCourses)
            when (res) {
                is CampusResult.Ok -> {
                    payload = res.value
                    CampusResult.Ok(res.value.snapshot?.courses?.size ?: 0)
                }
                is CampusResult.Err -> res
            }
        }
        return when (gate) {
            is CampusResult.Ok -> CampusResult.Ok(payload ?: JwglFullSyncPayload(null, null, null, null))
            is CampusResult.Err -> gate
        }
    }

    private suspend fun fetchJwglAllInternal(
        existingCourses: List<CourseWithMeetings>,
    ): CampusResult<JwglFullSyncPayload> {
        val warnings = mutableListOf<String>()

        // 1. Teaching weeks + default timetable mode
        val weeksJson = when (val r = withJwglToken { jwglClient.teachingWeeks(it) }) {
            is CampusResult.Ok -> r.value
            is CampusResult.Err -> return r
        }
        val modesJson = when (val r = withJwglToken { jwglClient.timetableModes(it) }) {
            is CampusResult.Ok -> r.value
            is CampusResult.Err -> {
                warnings += "课表模式读取失败：${r.error.userMessage}"
                null
            }
        }
        val kbjcmsid = if (modesJson != null) {
            when (val m = JwglParsers.parseDefaultTimetableMode(modesJson)) {
                is CampusResult.Ok -> m.value
                is CampusResult.Err -> {
                    warnings += m.error.userMessage
                    ""
                }
            }
        } else ""

        val weeks = when (val wRes = JwglParsers.parseTeachingWeeks(weeksJson)) {
            is CampusResult.Ok -> wRes.value
            is CampusResult.Err -> {
                warnings += wRes.error.userMessage
                emptySet()
            }
        }
        val hasExistingJwgl = existingCourses.any { it.course.source == io.github.yukinoshelly.buptlife.core.model.Source.JWGL }
        val snapshot = if (weeks.isEmpty()) {
            null
        } else {
            val pages = LinkedHashMap<Int, JsonObject>()
            for (week in weeks) {
                when (val pageRes = withJwglToken { jwglClient.curriculum(it, week, kbjcmsid) }) {
                    is CampusResult.Ok -> pages[week] = pageRes.value
                    is CampusResult.Err -> {
                        if (pageRes.error is CampusError.SessionExpired) return pageRes
                        warnings += "第 $week 周读取失败：${pageRes.error.userMessage}"
                    }
                }
            }
            when (val assembled = TimetableAssembler.assemble(weeks, pages)) {
                is CampusResult.Ok -> {
                    val snap = assembled.value
                    if (snap.canApplyTo(hasExistingJwgl)) {
                        snap
                    } else {
                        warnings += "部分周次课程解析异常，已保留本地现有课表"
                        null
                    }
                }
                is CampusResult.Err -> {
                    warnings += "课表组装失败：${assembled.error.userMessage}"
                    null
                }
            }
        }

        // 2. Exams + Current Term + Grades in parallel
        val (examsRes, termRes) = coroutineScope {
            val eDeferred = async { withJwglToken { jwglClient.exams(it) } }
            val tDeferred = async { withJwglToken { jwglClient.currentTerm(it) } }
            eDeferred.await() to tDeferred.await()
        }

        val exams = when (examsRes) {
            is CampusResult.Ok -> when (val parsed = JwglParsers.parseExams(examsRes.value)) {
                is CampusResult.Ok -> parsed.value
                is CampusResult.Err -> {
                    warnings += parsed.error.userMessage
                    null
                }
            }
            is CampusResult.Err -> {
                warnings += "考试读取失败：${examsRes.error.userMessage}"
                null
            }
        }

        val currentTermId = when (termRes) {
            is CampusResult.Ok -> {
                val data = termRes.value["data"] as? JsonObject
                JwglJson.text(data, "xnxq01id", "semester", "termId", "dqxq")
            }
            is CampusResult.Err -> ""
        }.ifBlank { snapshot?.termId.orEmpty() }

        val grades = if (currentTermId.isNotBlank()) {
            when (val gRes = withJwglToken { jwglClient.termGpa(it, currentTermId) }) {
                is CampusResult.Ok -> when (val parsed = JwglParsers.parseGrades(currentTermId, gRes.value)) {
                    is CampusResult.Ok -> parsed.value
                    is CampusResult.Err -> {
                        warnings += parsed.error.userMessage
                        null
                    }
                }
                is CampusResult.Err -> {
                    warnings += "成绩读取失败：${gRes.error.userMessage}"
                    null
                }
            }
        } else null

        val today = LocalDate.now(CAMPUS_ZONE)
        val term = snapshot?.let { snap ->
            val daysFromStart = ChronoUnit.DAYS.between(snap.firstMonday, today)
            val currentWeek = if (daysFromStart < 0) 1 else ((daysFromStart / 7L).toInt() + 1).coerceIn(1, snap.totalWeeks)
            Term(
                id = currentTermId.ifBlank { snap.termId },
                name = currentTermId.ifBlank { snap.termId },
                startDate = snap.firstMonday,
                totalWeeks = snap.totalWeeks,
                currentWeek = currentWeek,
                suggestedStartDate = snap.firstMonday,
            )
        }

        return CampusResult.Ok(
            JwglFullSyncPayload(
                snapshot = snapshot,
                term = term,
                exams = exams,
                grades = grades,
                warnings = warnings,
            ),
        )
    }

    suspend fun queryClassrooms(campusId: CampusId): CampusResult<List<ClassroomSlot>> =
        withJwglToken { token ->
            when (val res = jwglClient.todayClassrooms(token, campusId.code)) {
                is CampusResult.Ok -> JwglParsers.parseTodayClassrooms(res.value)
                is CampusResult.Err -> res
            }
        }

    // ─── UCloud (教学云) ────────────────────────────────────────────────────

    suspend fun signInUcloudWithTicket(ticket: String): CampusResult<UcloudTokenSession> =
        ucloudAuth.signInWithTicket(ticket)

    /**
     * Direct CAS password login against auth.bupt.edu.cn for users who prefer native credentials.
     * Captures ST- ticket via CasTicket.parseTicket() and exchanges via 3-step UcloudAuth.
     * If CAS triggers a captcha challenge, returns CaptchaRequired so the UI directs user to CAS WebView.
     */
    suspend fun signInUcloudWithPassword(
        username: String,
        password: String,
    ): CampusResult<UcloudTokenSession> {
        val user = username.trim()
        if (user.isEmpty()) return CampusResult.Err(CampusError.CredentialsMissing("学号"))
        if (password.isEmpty()) return CampusResult.Err(CampusError.CredentialsMissing("统一认证密码"))

        val ticketRes = performCasPasswordLogin(user, password)
        return when (ticketRes) {
            is CampusResult.Ok -> ucloudAuth.signInWithTicket(ticketRes.value)
            is CampusResult.Err -> ticketRes
        }
    }

    private suspend fun performCasPasswordLogin(username: String, password: String): CampusResult<String> =
        withContext(Dispatchers.IO) {
            val cookieStore = LinkedHashMap<String, MutableList<Cookie>>()
            val jar = object : CookieJar {
                override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                    val list = cookieStore.getOrPut(url.host) { mutableListOf() }
                    for (c in cookies) {
                        list.removeAll { it.name == c.name }
                        list.add(c)
                    }
                }
                override fun loadForRequest(url: HttpUrl): List<Cookie> =
                    cookieStore[url.host].orEmpty()
            }
            val client = OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .cookieJar(jar)
                .followRedirects(false)
                .build()

            try {
                // Step 1: GET CAS login page to obtain execution token & cookies
                val getReq = Request.Builder()
                    .url(CAS_LOGIN_URL)
                    .get()
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126.0 Safari/537.36")
                    .build()
                val html = client.newCall(getReq).execute().use { resp ->
                    val loc = resp.header("Location")
                    if (!loc.isNullOrBlank()) {
                        CasTicket.extractCallbackTicket(loc)?.let { return@withContext CampusResult.Ok(it) }
                    }
                    if (!resp.isSuccessful) {
                        return@withContext CampusResult.Err(CampusError.Upstream(resp.code, null, "统一认证页面不可达 HTTP ${resp.code}"))
                    }
                    resp.body?.string().orEmpty()
                }

                val execMatch = Regex("""name="execution"\s+value="([^"]+)"""").find(html)
                    ?: Regex("""value="([^"]+)"\s+name="execution"""").find(html)
                    ?: return@withContext CampusResult.Err(
                        CampusError.Parse("cas-execution", "未能解析统一认证表单参数，请使用「扫码/网页登录」"),
                    )
                val execution = execMatch.groupValues[1]

                // Detect if captcha input is already required on the form
                val hasCaptcha = Regex("""captcha|yzm|getCaptcha""", RegexOption.IGNORE_CASE).containsMatchIn(html)
                if (hasCaptcha && Regex("""id="captcha"|name="captcha"""").containsMatchIn(html)) {
                    return@withContext CampusResult.Err(
                        CampusError.Captcha("cas-login-captcha"),
                    )
                }

                // Step 2: POST credentials to CAS
                val form = FormBody.Builder()
                    .add("username", username)
                    .add("password", password)
                    .add("submit", "登录")
                    .add("type", "username_password")
                    .add("execution", execution)
                    .add("_eventId", "submit")
                    .build()
                val postReq = Request.Builder()
                    .url(CAS_LOGIN_URL)
                    .post(form)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126.0 Safari/537.36")
                    .header("Referer", CAS_LOGIN_URL)
                    .build()

                client.newCall(postReq).execute().use { resp ->
                    val loc = resp.header("Location")
                    if (!loc.isNullOrBlank()) {
                        val ticket = CasTicket.extractCallbackTicket(loc)
                        if (ticket != null) return@withContext CampusResult.Ok(ticket)
                        // Follow at most 3 school-domain redirects to reach ucloud?ticket=...
                        var nextUrl: String? = loc
                        repeat(3) {
                            val u = nextUrl ?: return@repeat
                            if (!CasTicket.isSchoolUrl(u)) return@repeat
                            client.newCall(Request.Builder().url(u).get().build()).execute().use { r2 ->
                                val l2 = r2.header("Location")
                                if (!l2.isNullOrBlank()) {
                                    CasTicket.extractCallbackTicket(l2)?.let { return@withContext CampusResult.Ok(it) }
                                    nextUrl = l2
                                } else {
                                    nextUrl = null
                                }
                            }
                        }
                    }
                    val respText = resp.body?.string().orEmpty()
                    if (respText.contains("验证码") || respText.contains("captcha", ignoreCase = true)) {
                        return@withContext CampusResult.Err(
                            CampusError.Captcha("cas-post-captcha"),
                        )
                    }
                    if (respText.contains("密码错误") || respText.contains("用户名或密码") || respText.contains("认证失败")) {
                        return@withContext CampusResult.Err(CampusError.BadCredentials("统一认证学号或密码错误"))
                    }
                    CampusResult.Err(CampusError.BadCredentials("未获取到教学云票据，请改用「扫码/网页登录」"))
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

    fun logoutUcloud() {
        ucloudAuth.signOut()
    }

    suspend fun syncUcloudAll(manual: Boolean = true): CampusResult<UcloudFullSyncPayload> {
        var resultPayload: UcloudFullSyncPayload? = null
        val gate = syncCoordinator.run(SyncSource.UCLOUD_UNDONE, manual = manual) {
            val warnings = mutableListOf<String>()
            val (coursesRes, undoneRes) = coroutineScope {
                val c = async { ucloudClient.listCurrentCourses() }
                val u = async { ucloudClient.undoneList(LocalDateTime.now(CAMPUS_ZONE)) }
                c.await() to u.await()
            }
            val undone = when (undoneRes) {
                is CampusResult.Ok -> undoneRes.value
                is CampusResult.Err -> return@run undoneRes
            }
            val courses = when (coursesRes) {
                is CampusResult.Ok -> coursesRes.value
                is CampusResult.Err -> {
                    warnings += "课程列表刷新失败：${coursesRes.error.userMessage}"
                    emptyList()
                }
            }
            val going = when (val gRes = ucloudClient.goingSites(courses.map { it.siteId })) {
                is CampusResult.Ok -> gRes.value
                is CampusResult.Err -> {
                    warnings += "正在上课检测失败：${gRes.error.userMessage}"
                    emptyList()
                }
            }
            resultPayload = UcloudFullSyncPayload(courses, going, undone, warnings)
            CampusResult.Ok(undone.size)
        }
        return when (gate) {
            is CampusResult.Ok -> CampusResult.Ok(resultPayload ?: UcloudFullSyncPayload(emptyList(), emptyList(), emptyList()))
            is CampusResult.Err -> gate
        }
    }

    suspend fun runWorksPatrol(): CampusResult<WorksPatrolResult> =
        ucloudClient.worksPatrol()

    suspend fun loadActivityDetail(assignmentId: String): CampusResult<Activity> =
        ucloudClient.homeworkDetail(assignmentId)

    suspend fun downloadAttachment(url: String): CampusResult<ByteArray> =
        ucloudClient.downloadAttachment(url)

    suspend fun resolveAttachmentUrls(resourceId: String): CampusResult<Pair<String, String>> =
        ucloudClient.resolveAttachmentUrls(resourceId)

    suspend fun submitAssignment(session: SubmissionSession): SubmissionSession =
        submissionCoordinator.confirmAndSubmit(session)

    suspend fun verifyUnknownSubmission(session: SubmissionSession): SubmissionSession =
        submissionCoordinator.verifyUnknownSubmission(session)

    // ─── Importers & Exporters ──────────────────────────────────────────────

    fun exportTimetableIcs(term: Term, courses: List<CourseWithMeetings>): CampusResult<String> =
        IcsExporter.export(term, courses)

    fun importLedgerCsv(bytes: ByteArray): CsvImportResult =
        LedgerCsv.importBytes(bytes)

    fun exportLedgerCsv(entries: List<io.github.yukinoshelly.buptlife.core.model.LedgerEntry>): ByteArray =
        LedgerCsv.exportUtf8Bom(entries)

    fun validateGatewayUrl(url: String): CampusResult<Unit> =
        DomainGuard.validateRemoteUploadSourceUrl(url).map { }
}
