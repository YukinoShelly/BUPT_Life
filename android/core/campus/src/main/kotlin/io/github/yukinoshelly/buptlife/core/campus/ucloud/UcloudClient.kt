package io.github.yukinoshelly.buptlife.core.campus.ucloud

import io.github.yukinoshelly.buptlife.core.campus.jwgl.JwglJson
import io.github.yukinoshelly.buptlife.core.common.CampusError
import io.github.yukinoshelly.buptlife.core.common.CampusResult
import io.github.yukinoshelly.buptlife.core.common.DomainGuard
import io.github.yukinoshelly.buptlife.core.model.Activity
import io.github.yukinoshelly.buptlife.core.model.ActivityAttachment
import io.github.yukinoshelly.buptlife.core.model.ActivityType
import io.github.yukinoshelly.buptlife.core.model.GoingSite
import io.github.yukinoshelly.buptlife.core.model.SubmissionStage
import io.github.yukinoshelly.buptlife.core.model.SubmitStatus
import io.github.yukinoshelly.buptlife.core.model.UcloudCourse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

data class WorksPatrolResult(
    val courseCount: Int,
    val submitted: List<Activity>,
    val unsubmitted: List<Activity>,
    val failedCourses: List<String>,
)

data class UploadResult(
    val resourceId: String,
    val previewUrl: String?,
    val filename: String,
)

class UcloudClient(
    private val auth: UcloudAuth,
    private val apiBaseUrl: String = UcloudAuth.DEFAULT_API_BASE,
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val allowLocalhostAttachmentsForTest: Boolean = false,
) {
    companion object {
        val CAMPUS_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
        const val PORTAL_REFERER = "https://ucloud.bupt.edu.cn/"
        const val MAX_ATTACHMENT_BYTES: Long = 100L * 1024L * 1024L
        const val MAX_EXPIRED_LOOKUPS = 20
        const val BATCH_CONCURRENCY = 5
        private const val PAGE_SIZE = 100
        private const val MAX_PAGES = 20
        private val JSON_MT = "application/json; charset=utf-8".toMediaType()
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        private val SCRIPT_OR_STYLE_RE = Regex("""<(script|style)[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE)
        private val BLOCK_BREAK_RE = Regex("""<(?:br\s*/?|/p|/div|/li|/tr|/h[1-6])[^>]*>""", RegexOption.IGNORE_CASE)
        private val LIST_ITEM_RE = Regex("""<li[^>]*>""", RegexOption.IGNORE_CASE)
        private val HTML_TAG_RE = Regex("""<[^>]+>""")
        private val NUMERIC_ENTITY_RE = Regex("""&#(\d+);""")
        private val HEX_ENTITY_RE = Regex("""&#x([0-9a-fA-F]+);""")

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()

        fun parseBeijingDateTime(raw: String): LocalDateTime? {
            val s = raw.trim()
            if (s.isEmpty()) return null
            if (s.matches(Regex("""^\d{13}$"""))) {
                return Instant.ofEpochMilli(s.toLong()).atZone(CAMPUS_ZONE).toLocalDateTime()
            }
            if (s.length == 10) {
                return runCatching { LocalDate.parse(s).atStartOfDay() }.getOrNull()
            }
            val iso = s.replace(' ', 'T').replaceFirst(Regex("""([+-]\d{2})(\d{2})$"""), "$1:$2")
            return runCatching { OffsetDateTime.parse(iso).atZoneSameInstant(CAMPUS_ZONE).toLocalDateTime() }
                .getOrElse { runCatching { LocalDateTime.parse(iso) }.getOrNull() }
        }

        /** Convert UCloud HTML descriptions/comments into clean readable plain text (pure JVM). */
        fun stripHtml(raw: String): String {
            if (raw.isBlank()) return ""
            var text = SCRIPT_OR_STYLE_RE.replace(raw, "")
            text = LIST_ITEM_RE.replace(text, "\n• ")
            text = BLOCK_BREAK_RE.replace(text, "\n")
            text = HTML_TAG_RE.replace(text, "")
            text = text
                .replace("&nbsp;", " ")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&mdash;", "—")
                .replace("&ndash;", "–")
                .replace("&hellip;", "…")
                .replace("&amp;", "&")
            text = NUMERIC_ENTITY_RE.replace(text) { m ->
                m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
            }
            text = HEX_ENTITY_RE.replace(text) { m ->
                m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
            }
            return text.lines()
                .map { it.trim() }
                .joinToString("\n")
                .replace(Regex("""\n{3,}"""), "\n\n")
                .trim()
        }
    }

    /** Real-time ongoing classes (`goingSite` from bupt-api-collected). */
    suspend fun goingSites(explicitSiteIds: List<String> = emptyList()): CampusResult<List<GoingSite>> =
        withAuthenticatedRetry { session ->
            val courses = when (val cRes = listCurrentCoursesInternal(session)) {
                is CampusResult.Ok -> cRes.value
                is CampusResult.Err -> return@withAuthenticatedRetry cRes
            }
            val siteMap = courses.associateBy { it.siteId }
            val ids = if (explicitSiteIds.isNotEmpty()) explicitSiteIds else courses.map { it.siteId }
            if (ids.isEmpty()) return@withAuthenticatedRetry CampusResult.Ok(emptyList())

            val url = "${apiBaseUrl.trimEnd('/')}/blade-chat/web/chat/myCourse".toHttpUrl()
                .newBuilder()
                .addQueryParameter("siteIds", ids.joinToString(","))
                .build()
            val req = ucloudPost(url.toString(), session.accessToken, "{}".toRequestBody(JSON_MT), student = true)
            executeApiJson(req).map { root ->
                val data = root["data"] as? JsonArray ?: JsonArray(emptyList())
                data.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val sid = JwglJson.text(obj, "siteId")
                    val fallback = siteMap[sid]
                    val name = JwglJson.text(obj, "courseName", "siteName").ifEmpty { fallback?.name.orEmpty() }
                    val teachers = JwglJson.text(obj, "teacherNames", "teacherName").ifEmpty { fallback?.teachers.orEmpty() }
                    val start = parseClock(JwglJson.text(obj, "startTime")) ?: LocalTime.of(8, 0)
                    val end = parseClock(JwglJson.text(obj, "endTime")) ?: start.plusMinutes(95)
                    if (name.isNotEmpty()) GoingSite(sid, name, teachers, start, end) else null
                }
            }
        }

    suspend fun listCurrentCourses(): CampusResult<List<UcloudCourse>> =
        withAuthenticatedRetry { listCurrentCoursesInternal(it) }

    /**
     * Undone list with reverse course lookup (batch=5, early-stop) and bounded expired detail lookup (<=20).
     */
    suspend fun undoneList(now: LocalDateTime = LocalDateTime.now(CAMPUS_ZONE)): CampusResult<List<Activity>> =
        withAuthenticatedRetry { session ->
            val url = "${apiBaseUrl.trimEnd('/')}/ykt-site/site/student/undone".toHttpUrl()
                .newBuilder().addQueryParameter("userId", session.userId).build()
            val req = ucloudGet(url.toString(), session.accessToken, student = true)
            val root = when (val r = executeApiJson(req)) {
                is CampusResult.Ok -> r.value
                is CampusResult.Err -> return@withAuthenticatedRetry r
            }
            val data = root["data"] as? JsonObject
                ?: return@withAuthenticatedRetry CampusResult.Err(CampusError.Parse("undone", "缺少 data 对象"))
            val undoneNum = JwglJson.text(data, "undoneNum").toIntOrNull() ?: 0
            val rawList = data["undoneList"] as? JsonArray
            if (rawList == null) {
                return@withAuthenticatedRetry if (undoneNum == 0) {
                    CampusResult.Ok(emptyList())
                } else {
                    CampusResult.Err(CampusError.Parse("undone", "undoneNum=$undoneNum 但缺少 undoneList"))
                }
            }

            val parsed = rawList.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = JwglJson.text(obj, "activityId", "assignmentId", "id")
                val title = JwglJson.text(obj, "activityName", "assignmentTitle", "title")
                if (id.isEmpty() || title.isEmpty()) return@mapNotNull null
                val courseInfo = obj["courseInfo"] as? JsonObject
                // Match v1.3.3 UcloudSessionClient.java:490 — missing `type` defaults to 3 (HOMEWORK)
                val typeCode = JwglJson.text(obj, "type").toIntOrNull() ?: 3
                val type = when (typeCode) {
                    2 -> ActivityType.SURVEY
                    3 -> ActivityType.HOMEWORK
                    4 -> ActivityType.QUIZ
                    else -> ActivityType.OTHER
                }
                val siteId = JwglJson.text(obj, "siteId", "courseId")
                    .ifEmpty { JwglJson.text(courseInfo, "id", "siteId") }
                val courseName = JwglJson.text(obj, "siteName", "courseName", "className")
                    .ifEmpty { JwglJson.text(courseInfo, "name", "siteName", "courseName") }
                val teachers = extractTeachers(obj).ifEmpty { extractTeachers(courseInfo) }
                Activity(
                    id = id,
                    siteId = siteId,
                    courseName = courseName,
                    teachers = teachers,
                    chapterName = JwglJson.text(obj, "chapterName"),
                    title = title,
                    type = type,
                    beginTime = parseBeijingDateTime(JwglJson.text(obj, "beginTime", "assignmentBeginTime")),
                    dueTime = parseBeijingDateTime(JwglJson.text(obj, "endTime", "assignmentEndTime")),
                    status = SubmitStatus.NOT_SUBMITTED,
                    lateAllowed = true, // refined below for expired HOMEWORK entries via bounded detail lookups
                    content = "",
                )
            }.toMutableList()

            // Reverse course lookup for items missing siteId or courseName
            val unresolved = parsed.filter { it.siteId.isEmpty() || it.courseName.isEmpty() }
            if (unresolved.isNotEmpty()) {
                val resolvedMap = reverseSearchCoursesInternal(session, unresolved)
                for (i in parsed.indices) {
                    val found = resolvedMap[parsed[i].id] ?: continue
                    parsed[i] = parsed[i].copy(
                        siteId = parsed[i].siteId.ifBlank { found.siteId },
                        courseName = parsed[i].courseName.ifBlank { found.name },
                        teachers = parsed[i].teachers.ifBlank { found.teachers },
                    )
                }
            }

            // Bounded expired detail probe (MAX_EXPIRED_LOOKUPS = 20, batch = 5) — ONLY for HOMEWORK (type=3)!
            val expiredIndices = parsed.indices
                .filter { idx ->
                    val item = parsed[idx]
                    val d = item.dueTime
                    item.type == ActivityType.HOMEWORK && d != null && d.isBefore(now)
                }
                .take(MAX_EXPIRED_LOOKUPS)
            for (batch in expiredIndices.chunked(BATCH_CONCURRENCY)) {
                val details = coroutineScope {
                    batch.map { idx ->
                        async { idx to fetchDetailInternal(session, parsed[idx].id).getOrNull() }
                    }.awaitAll()
                }
                for ((idx, det) in details) {
                    if (det != null) {
                        val cur = parsed[idx]
                        // Only promote status when the server explicitly confirmed submission (assignmentStatus == "0")
                        val resolvedStatus = when (det.status) {
                            SubmitStatus.SUBMITTED, SubmitStatus.GRADED -> det.status
                            else -> cur.status
                        }
                        parsed[idx] = cur.copy(
                            siteId = cur.siteId.ifBlank { det.siteId },
                            courseName = cur.courseName.ifBlank { det.courseName },
                            teachers = cur.teachers.ifBlank { det.teachers },
                            chapterName = cur.chapterName.ifBlank { det.chapterName },
                            lateAllowed = det.lateAllowed,
                            status = resolvedStatus,
                            isGroupWork = det.isGroupWork,
                            assignmentType = det.assignmentType,
                            groupId = det.groupId,
                            commitId = det.commitId,
                            content = cur.content.ifBlank { det.content },
                            attachments = cur.attachments.ifEmpty { det.attachments },
                            score = if (resolvedStatus == SubmitStatus.GRADED) det.score else null,
                        )
                    }
                }
            }

            CampusResult.Ok(parsed)
        }

    /** Full-course works patrol (from dsh-bupt-ucloud `ucloud_works`): batch=5, partial-failure tolerant. */
    suspend fun worksPatrol(): CampusResult<WorksPatrolResult> = withAuthenticatedRetry { session ->
        val courses = when (val cRes = listCurrentCoursesInternal(session)) {
            is CampusResult.Ok -> cRes.value
            is CampusResult.Err -> return@withAuthenticatedRetry cRes
        }
        val submitted = mutableListOf<Activity>()
        val unsubmitted = mutableListOf<Activity>()
        val failedCourses = mutableListOf<String>()

        for (batch in courses.chunked(BATCH_CONCURRENCY)) {
            val batchResults = coroutineScope {
                batch.map { course ->
                    async { course to fetchCourseWorksInternal(session, course) }
                }.awaitAll()
            }
            for ((course, res) in batchResults) {
                when (res) {
                    is CampusResult.Err -> failedCourses += course.name
                    is CampusResult.Ok -> {
                        for (work in res.value) {
                            if (work.status == SubmitStatus.SUBMITTED || work.status == SubmitStatus.GRADED) {
                                submitted += work
                            } else {
                                unsubmitted += work
                            }
                        }
                    }
                }
            }
        }
        submitted.sortByDescending { it.submitTime }
        unsubmitted.sortBy { it.dueTime }
        CampusResult.Ok(WorksPatrolResult(courses.size, submitted, unsubmitted, failedCourses))
    }

    /** Detail + conditional submit-view (only when submitted) + resource metadata + preview URLs. */
    suspend fun homeworkDetail(assignmentId: String): CampusResult<Activity> = withAuthenticatedRetry { session ->
        fetchDetailInternal(session, assignmentId)
    }

    /** Reverse search which course owns `activityId` by keyword (batch=5 with early stop). */
    suspend fun searchCourseByKeyword(activityId: String, keyword: String): CampusResult<UcloudCourse?> =
        withAuthenticatedRetry { session ->
            val courses = when (val cRes = listCurrentCoursesInternal(session)) {
                is CampusResult.Ok -> cRes.value
                is CampusResult.Err -> return@withAuthenticatedRetry cRes
            }
            for (batch in courses.chunked(BATCH_CONCURRENCY)) {
                val results = coroutineScope {
                    batch.map { course ->
                        async { course to searchWorkKeywordInternal(session, course.siteId, keyword) }
                    }.awaitAll()
                }
                for ((course, ids) in results) {
                    if (ids.any { it == activityId }) {
                        return@withAuthenticatedRetry CampusResult.Ok(course)
                    }
                }
            }
            CampusResult.Ok(null)
        }

    /** Safe bounded attachment download: enforces *.bupt.edu.cn whitelist & 100MB stream ceiling. */
    suspend fun downloadAttachment(rawUrl: String, maxBytes: Long = MAX_ATTACHMENT_BYTES): CampusResult<ByteArray> =
        withContext(Dispatchers.IO) {
            if (!allowLocalhostAttachmentsForTest) {
                val guard = DomainGuard.validateSchoolAttachmentUrl(rawUrl)
                if (guard is CampusResult.Err) return@withContext guard
            }
            try {
                val req = Request.Builder()
                    .url(rawUrl)
                    .get()
                    .header("Referer", PORTAL_REFERER)
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext CampusResult.Err(CampusError.Upstream(resp.code, null, "附件下载失败 HTTP ${resp.code}"))
                    }
                    readBoundedBytes(resp.body?.byteStream(), maxBytes)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: SocketTimeoutException) {
                CampusResult.Err(CampusError.Timeout)
            } catch (_: IOException) {
                CampusResult.Err(CampusError.Network)
            }
        }

    /** Upload attachment bytes to `/blade-source/resource/upload/biz` with 100 MB ceiling. */
    suspend fun uploadAttachment(filename: String, mimeType: String, bytes: ByteArray): CampusResult<UploadResult> =
        withAuthenticatedRetry { session ->
            if (bytes.size.toLong() > MAX_ATTACHMENT_BYTES) {
                return@withAuthenticatedRetry CampusResult.Err(CampusError.FileTooLarge(MAX_ATTACHMENT_BYTES))
            }
            val safeFilename = filename.replace(Regex("""[\x00-\x1F\x7F\\"]"""), "_")
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", safeFilename, bytes.toRequestBody(mimeType.toMediaType()))
                .addFormDataPart("userId", session.userId)
                .addFormDataPart("bizType", "3")
                .build()
            val req = ucloudPost(
                url = "${apiBaseUrl.trimEnd('/')}/blade-source/resource/upload/biz",
                accessToken = session.accessToken,
                body = body,
                student = true,
            )
            val root = when (val r = executeApiJson(req)) {
                is CampusResult.Ok -> r.value
                is CampusResult.Err -> return@withAuthenticatedRetry r
            }
            val dataObj = root["data"] as? JsonObject
            val resourceId = JwglJson.text(dataObj, "resourceId", "id").ifEmpty { JwglJson.text(root, "data") }
            if (resourceId.isEmpty()) {
                return@withAuthenticatedRetry CampusResult.Err(
                    CampusError.MutationFailed("upload", JwglJson.text(root, "msg").ifEmpty { "附件上传失败" }),
                )
            }
            // Preview lookup failure must NOT turn a completed upload into failure (prevents duplicate orphan uploads)
            val preview = fetchPreviewUrlInternal(session, resourceId).getOrNull()
            CampusResult.Ok(UploadResult(resourceId, preview, filename))
        }

    /** Submit personal or group assignment (`/ykt-site/work/submit`). */
    suspend fun submitAssignment(
        assignmentId: String,
        content: String,
        attachmentIds: List<String>,
        assignmentType: Int = 0,
        groupId: String = "",
        commitId: String = "",
    ): CampusResult<Unit> = withAuthenticatedRetry { session ->
        val payload = buildJsonObject {
            put("assignmentId", assignmentId)
            put("assignmentType", assignmentType)
            put("assignmentContent", content.trimEnd())
            put("attachmentIds", buildJsonArray { attachmentIds.forEach { add(JsonPrimitive(it)) } })
            put("userId", session.userId)
            put("groupId", if (assignmentType == 1) positiveIdOrEmpty(groupId) else "")
            put("commitId", positiveIdOrEmpty(commitId))
        }
        val req = ucloudPost(
            url = "${apiBaseUrl.trimEnd('/')}/ykt-site/work/submit",
            accessToken = session.accessToken,
            body = payload.toString().toRequestBody(JSON_MT),
            student = true,
        )
        when (val r = executeApiJson(req)) {
            is CampusResult.Ok -> CampusResult.Ok(Unit)
            is CampusResult.Err -> r
        }
    }

    private suspend fun listCurrentCoursesInternal(session: UcloudTokenSession): CampusResult<List<UcloudCourse>> {
        val result = LinkedHashMap<String, UcloudCourse>()
        for (page in 1..MAX_PAGES) {
            val url = "${apiBaseUrl.trimEnd('/')}/ykt-site/site/list/student/current".toHttpUrl()
                .newBuilder()
                .addQueryParameter("size", PAGE_SIZE.toString())
                .addQueryParameter("current", page.toString())
                .addQueryParameter("userId", session.userId)
                .addQueryParameter("siteRoleCode", "2")
                .build()
            val req = ucloudGet(url.toString(), session.accessToken, student = true)
            val root = when (val r = executeApiJson(req)) {
                is CampusResult.Ok -> r.value
                is CampusResult.Err -> return r
            }
            val data = root["data"] as? JsonObject
            val records = data?.get("records") as? JsonArray ?: JsonArray(emptyList())
            for (el in records) {
                val obj = el as? JsonObject ?: continue
                val id = JwglJson.text(obj, "id", "siteId")
                val name = JwglJson.text(obj, "siteName", "courseName", "name")
                if (id.isEmpty() || name.isEmpty()) continue
                result[id] = UcloudCourse(id, name, extractTeachers(obj))
            }
            if (isLastPage(data, page, records.size)) {
                return CampusResult.Ok(result.values.toList())
            }
        }
        return CampusResult.Ok(result.values.toList())
    }

    private suspend fun fetchCourseWorksInternal(
        session: UcloudTokenSession,
        course: UcloudCourse,
    ): CampusResult<List<Activity>> {
        val result = LinkedHashMap<String, Activity>()
        for (page in 1..MAX_PAGES) {
            val payload = buildJsonObject {
                put("siteId", course.siteId)
                put("current", page)
                put("size", PAGE_SIZE)
            }
            val req = ucloudPost(
                url = "${apiBaseUrl.trimEnd('/')}/ykt-site/work/student/list",
                accessToken = session.accessToken,
                body = payload.toString().toRequestBody(JSON_MT),
                student = true,
            )
            val root = when (val r = executeApiJson(req)) {
                is CampusResult.Ok -> r.value
                is CampusResult.Err -> return r
            }
            val data = root["data"] as? JsonObject
            val records = data?.get("records") as? JsonArray ?: JsonArray(emptyList())
            for (el in records) {
                val obj = el as? JsonObject ?: continue
                val id = JwglJson.text(obj, "id", "assignmentId", "activityId")
                val title = JwglJson.text(obj, "assignmentTitle", "title", "activityName")
                if (id.isEmpty() || title.isEmpty()) continue
                val statusStr = JwglJson.text(obj, "assignmentStatus", "studentAssignmentStatus")
                val rawSubmitTime = parseBeijingDateTime(JwglJson.text(obj, "submitTime", "commitTime"))
                val status = when (statusStr) {
                    "0" -> SubmitStatus.SUBMITTED
                    "99" -> SubmitStatus.NOT_SUBMITTED
                    else -> if (rawSubmitTime != null) SubmitStatus.SUBMITTED else SubmitStatus.UNKNOWN
                }
                val submitTime = if (status == SubmitStatus.SUBMITTED) rawSubmitTime else null
                result[id] = Activity(
                    id = id,
                    siteId = course.siteId,
                    courseName = course.name,
                    teachers = course.teachers,
                    chapterName = JwglJson.text(obj, "chapterName"),
                    title = title,
                    type = ActivityType.HOMEWORK,
                    beginTime = parseBeijingDateTime(JwglJson.text(obj, "assignmentBeginTime", "beginTime")),
                    dueTime = parseBeijingDateTime(JwglJson.text(obj, "assignmentEndTime", "endTime")),
                    status = status,
                    lateAllowed = JwglJson.text(obj, "isOvertimeCommit") == "0",
                    content = "",
                    submitTime = submitTime,
                )
            }
            if (isLastPage(data, page, records.size)) {
                return CampusResult.Ok(result.values.toList())
            }
        }
        return CampusResult.Ok(result.values.toList())
    }

    private suspend fun reverseSearchCoursesInternal(
        session: UcloudTokenSession,
        items: List<Activity>,
    ): Map<String, UcloudCourse> {
        val courses = listCurrentCoursesInternal(session).getOrNull().orEmpty()
        if (courses.isEmpty()) return emptyMap()
        val wanted = items.map { it.id }.toMutableSet()
        val found = mutableMapOf<String, UcloudCourse>()
        val types = items.map { it.type }.toSet()

        suspend fun scan(fetcher: suspend (UcloudCourse) -> List<String>) {
            for (batch in courses.chunked(BATCH_CONCURRENCY)) {
                if (wanted.isEmpty()) return
                val res = coroutineScope {
                    batch.map { c -> async { c to fetcher(c) } }.awaitAll()
                }
                for ((course, ids) in res) {
                    for (id in ids) {
                        if (wanted.remove(id)) found[id] = course
                    }
                }
            }
        }

        if (ActivityType.HOMEWORK in types || ActivityType.OTHER in types) {
            scan { c -> fetchCourseWorksInternal(session, c).getOrNull().orEmpty().map { it.id } }
        }
        if (ActivityType.QUIZ in types) {
            scan { c ->
                val url = "${apiBaseUrl.trimEnd('/')}/ykt-site/examination/list-stu".toHttpUrl().newBuilder()
                    .addQueryParameter("current", "1")
                    .addQueryParameter("size", "999")
                    .addQueryParameter("status", "-1")
                    .addQueryParameter("siteId", c.siteId)
                    .addQueryParameter("state", "-1")
                    .build()
                val req = ucloudGet(url.toString(), session.accessToken, student = true)
                val arr = (executeApiJson(req).getOrNull()?.get("data") as? JsonObject)?.get("records") as? JsonArray
                arr?.mapNotNull { (it as? JsonObject)?.let { o -> JwglJson.text(o, "id", "examId").takeIf(String::isNotEmpty) } }.orEmpty()
            }
        }
        if (ActivityType.SURVEY in types) {
            scan { c ->
                val url = "${apiBaseUrl.trimEnd('/')}/ykt-activity/survey/page/todo".toHttpUrl().newBuilder()
                    .addQueryParameter("level", "1")
                    .addQueryParameter("size", "999")
                    .addQueryParameter("userId", session.userId)
                    .addQueryParameter("siteId", c.siteId)
                    .build()
                val req = ucloudGet(url.toString(), session.accessToken, student = true)
                val arr = (executeApiJson(req).getOrNull()?.get("data") as? JsonObject)?.get("records") as? JsonArray
                arr?.mapNotNull { (it as? JsonObject)?.let { o -> JwglJson.text(o, "id", "surveyId").takeIf(String::isNotEmpty) } }.orEmpty()
            }
        }
        return found
    }

    private suspend fun searchWorkKeywordInternal(
        session: UcloudTokenSession,
        siteId: String,
        keyword: String,
    ): List<String> {
        val payload = buildJsonObject {
            put("siteId", siteId)
            put("keyword", keyword)
            put("current", 1)
            put("size", 5)
        }
        val req = ucloudPost(
            url = "${apiBaseUrl.trimEnd('/')}/ykt-site/work/student/list",
            accessToken = session.accessToken,
            body = payload.toString().toRequestBody(JSON_MT),
            student = true,
        )
        val arr = (executeApiJson(req).getOrNull()?.get("data") as? JsonObject)?.get("records") as? JsonArray
        return arr?.mapNotNull { (it as? JsonObject)?.let { o -> JwglJson.text(o, "id", "assignmentId").takeIf(String::isNotEmpty) } }.orEmpty()
    }

    private suspend fun fetchDetailInternal(session: UcloudTokenSession, assignmentId: String): CampusResult<Activity> {
        val detailUrl = "${apiBaseUrl.trimEnd('/')}/ykt-site/work/detail".toHttpUrl()
            .newBuilder().addQueryParameter("assignmentId", assignmentId).build()
        val detailRoot = when (val r = executeApiJson(ucloudGet(detailUrl.toString(), session.accessToken, student = true))) {
            is CampusResult.Ok -> r.value
            is CampusResult.Err -> return r
        }
        val data = detailRoot["data"] as? JsonObject
            ?: return CampusResult.Err(CampusError.Parse("detail", "缺少作业详情 data"))

        // Match v1.3.3 CourseData.submissionStatus(): check assignmentStatus FIRST!
        // NOTE: detail["assignmentScore"] on BUPT UCloud is the TOTAL/FULL score (e.g. 100), NOT the student's grade!
        val statusStr = JwglJson.text(data, "assignmentStatus", "studentAssignmentStatus")
        val detailSubmitTimeStr = JwglJson.text(data, "submitTime", "commitTime")
        val baseStatus = when (statusStr) {
            "0" -> SubmitStatus.SUBMITTED
            "99" -> SubmitStatus.NOT_SUBMITTED
            else -> if (detailSubmitTimeStr.isNotEmpty()) SubmitStatus.SUBMITTED else SubmitStatus.UNKNOWN
        }

        val assignmentType = JwglJson.text(data, "assignmentType").toIntOrNull() ?: 0
        val isGroup = assignmentType == 1

        // Query submit-view when already submitted (for earned score/comment) OR when group work needs groupId
        val submitView: JsonObject? = if (baseStatus == SubmitStatus.SUBMITTED || isGroup) {
            val svUrl = "${apiBaseUrl.trimEnd('/')}/ykt-site/work/submit-view".toHttpUrl()
                .newBuilder().addQueryParameter("assignmentId", assignmentId).build()
            executeApiJson(ucloudGet(svUrl.toString(), session.accessToken, student = true))
                .getOrNull()?.get("data") as? JsonObject
        } else {
            null
        }

        val submitTimeStr = if (baseStatus == SubmitStatus.SUBMITTED) {
            detailSubmitTimeStr.ifEmpty { JwglJson.text(submitView, "submitTime", "commitTime") }
        } else {
            ""
        }

        val earnedScore: String? = if (baseStatus == SubmitStatus.SUBMITTED && submitView != null) {
            val correctState = JwglJson.text(submitView, "correctStatus", "isCorrect", "status")
            val rawScore = JwglJson.text(submitView, "stuScore", "studentScore", "finalScore", "score", "assignmentScore")
            when {
                rawScore.isEmpty() -> null
                correctState == "0" -> null // Explicitly marked ungraded
                rawScore == "0" && correctState.isEmpty() -> null
                else -> rawScore
            }
        } else {
            null
        }

        val finalStatus = when {
            baseStatus == SubmitStatus.SUBMITTED && earnedScore != null -> SubmitStatus.GRADED
            else -> baseStatus
        }

        val rawComment = if (baseStatus == SubmitStatus.SUBMITTED) {
            JwglJson.text(submitView, "assignmentComment", "comment")
                .ifEmpty { JwglJson.text(data, "assignmentComment") }
        } else {
            ""
        }

        // Extract attachment baselines directly from detail["assignmentResource"] (matching v1.3.3 CourseData.attachments)
        val rawRes = data["assignmentResource"] as? JsonArray ?: JsonArray(emptyList())
        val baseResources = LinkedHashMap<String, ActivityAttachment>()
        rawRes.forEachIndexed { index, el ->
            val o = el as? JsonObject ?: return@forEachIndexed
            val id = JwglJson.text(o, "resourceId", "id", "storageId")
            if (id.isEmpty()) return@forEachIndexed
            val name = JwglJson.text(o, "resourceName", "fileName", "name", "originalName")
                .ifEmpty { "附件 ${index + 1}" }
            val ext = JwglJson.text(o, "ext", "resourceType").ifEmpty { name.substringAfterLast('.', "") }
            baseResources.putIfAbsent(id, ActivityAttachment(id, name, ext, "", ""))
        }
        val attachments = if (baseResources.isNotEmpty()) {
            fetchResourcesInternal(session, baseResources)
        } else {
            emptyList()
        }

        val rawMap = data.entries.associate { (k, v) -> k to v.toString().trim('"') }
        val groupInfoObj = data["groupInfo"] as? JsonObject
        val resolvedGroupId = if (isGroup) {
            listOf(
                JwglJson.text(data, "groupId", "studentGroupId"),
                JwglJson.text(groupInfoObj, "groupId", "id"),
                JwglJson.text(submitView, "groupId", "studentGroupId"),
                JwglJson.text(data, "teamId"),
            ).map(::positiveIdOrEmpty).firstOrNull { it.isNotEmpty() }.orEmpty()
        } else {
            ""
        }
        val resolvedCommitId = listOf(
            JwglJson.text(data, "commitId"),
            JwglJson.text(submitView, "commitId"),
        ).map(::positiveIdOrEmpty).firstOrNull { it.isNotEmpty() }.orEmpty()
        val totalNum = JwglJson.text(data, "totalNum").toIntOrNull() ?: 0
        val noSubmitNum = JwglJson.text(data, "noSubmitNum").toIntOrNull() ?: 0

        return CampusResult.Ok(
            Activity(
                id = JwglJson.text(data, "id", "assignmentId").ifEmpty { assignmentId },
                siteId = JwglJson.text(data, "siteId", "courseId"),
                courseName = JwglJson.text(data, "siteName", "courseName", "className"),
                teachers = extractTeachers(data),
                chapterName = JwglJson.text(data, "chapterName"),
                title = JwglJson.text(data, "assignmentTitle", "title", "activityName"),
                type = ActivityType.HOMEWORK,
                beginTime = parseBeijingDateTime(JwglJson.text(data, "assignmentBeginTime", "beginTime", "startTime")),
                dueTime = parseBeijingDateTime(JwglJson.text(data, "assignmentEndTime", "endTime")),
                status = finalStatus,
                lateAllowed = JwglJson.text(data, "isOvertimeCommit") == "0",
                isGroupWork = isGroup,
                assignmentType = assignmentType,
                groupId = resolvedGroupId,
                commitId = resolvedCommitId,
                content = stripHtml(JwglJson.text(data, "assignmentContent")),
                totalNum = totalNum,
                submittedNum = (totalNum - noSubmitNum).coerceAtLeast(0),
                submitTime = parseBeijingDateTime(submitTimeStr),
                score = earnedScore,
                comment = stripHtml(rawComment).ifEmpty { null },
                attachments = attachments,
                rawFields = rawMap,
            ),
        )
    }

    private suspend fun fetchResourcesInternal(
        session: UcloudTokenSession,
        baseResources: LinkedHashMap<String, ActivityAttachment>,
    ): List<ActivityAttachment> {
        val resourceIds = baseResources.keys.toList()
        val url = "${apiBaseUrl.trimEnd('/')}/blade-source/resource/list/byId".toHttpUrl()
            .newBuilder().addQueryParameter("resourceIds", resourceIds.joinToString(",")).build()
        val byIdMap = mutableMapOf<String, JsonObject>()
        val arr = executeApiJson(ucloudGet(url.toString(), session.accessToken, student = false))
            .getOrNull()?.get("data") as? JsonArray
        arr?.forEach { el ->
            val obj = el as? JsonObject ?: return@forEach
            val id = JwglJson.text(obj, "id", "storageId", "resourceId")
            if (id.isNotEmpty()) byIdMap[id] = obj
        }

        val previews = mutableMapOf<String, String>()
        for (batch in resourceIds.chunked(BATCH_CONCURRENCY)) {
            val urls = coroutineScope {
                batch.map { id -> async { id to fetchPreviewUrlInternal(session, id).getOrNull() } }.awaitAll()
            }
            for ((id, pUrl) in urls) {
                if (!pUrl.isNullOrEmpty()) previews[id] = pUrl
            }
        }

        return resourceIds.map { id ->
            val base = baseResources.getValue(id)
            val meta = byIdMap[id]
            val name = JwglJson.text(meta, "name", "originalName", "fileName").ifEmpty { base.name }
            val ext = JwglJson.text(meta, "ext").ifEmpty { base.ext }.ifEmpty { name.substringAfterLast('.', "") }
            val rawSize = JwglJson.text(meta, "fileSize", "size", "length").toLongOrNull()
            val sizeLabel = rawSize?.takeIf { it > 0 }?.let(::formatBytes) ?: base.sizeLabel
            val download = JwglJson.text(meta, "downloadUrl", "url")
            val preview = previews[id].orEmpty().ifEmpty { download }
            ActivityAttachment(id, name, ext, sizeLabel, preview, download)
        }
    }

    /** Resolve fresh `(previewUrl, downloadUrl)` pair on demand for an attachment resourceId. */
    suspend fun resolveAttachmentUrls(resourceId: String): CampusResult<Pair<String, String>> =
        withAuthenticatedRetry { session ->
            val byIdUrl = "${apiBaseUrl.trimEnd('/')}/blade-source/resource/list/byId".toHttpUrl()
                .newBuilder().addQueryParameter("resourceIds", resourceId).build()
            val (previewRes, byIdRes) = coroutineScope {
                val p = async { fetchPreviewUrlInternal(session, resourceId).getOrNull().orEmpty() }
                val d = async {
                    val arr = executeApiJson(ucloudGet(byIdUrl.toString(), session.accessToken, student = false))
                        .getOrNull()?.get("data") as? JsonArray
                    arr?.firstOrNull { (it as? JsonObject)?.let { o -> JwglJson.text(o, "id", "storageId", "resourceId") == resourceId } == true }
                        ?.let { it as? JsonObject }
                        ?.let { o -> JwglJson.text(o, "downloadUrl", "url") }
                        .orEmpty()
                }
                p.await() to d.await()
            }
            if (previewRes.isEmpty() && byIdRes.isEmpty()) {
                CampusResult.Err(CampusError.Upstream(404, null, "教学云未返回该附件的预览或下载地址"))
            } else {
                CampusResult.Ok(previewRes.ifEmpty { byIdRes } to byIdRes.ifEmpty { previewRes })
            }
        }

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
        else -> String.format("%.1f MB", bytes.toDouble() / (1024.0 * 1024.0))
    }

    /** Filters out BladeX/UCloud unset sentinel IDs (`""`, `"0"`, `"-1"`, `"null"`). */
    private fun positiveIdOrEmpty(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.isEmpty() || trimmed == "0" || trimmed == "-1" || trimmed.equals("null", ignoreCase = true)) {
            ""
        } else {
            trimmed
        }
    }

    private suspend fun fetchPreviewUrlInternal(session: UcloudTokenSession, resourceId: String): CampusResult<String> {
        val url = "${apiBaseUrl.trimEnd('/')}/blade-source/resource/preview-url".toHttpUrl()
            .newBuilder().addQueryParameter("resourceId", resourceId).build()
        return executeApiJson(ucloudGet(url.toString(), session.accessToken, student = false)).map { root ->
            JwglJson.text(root["data"] as? JsonObject, "previewUrl")
        }
    }

    private fun extractTeachers(obj: JsonObject?): String {
        if (obj == null) return ""
        val teachersArr = obj["teachers"] as? JsonArray
        val fromArr = teachersArr?.mapNotNull { t ->
            when (t) {
                is JsonPrimitive -> t.content.trim().takeIf(String::isNotEmpty)
                is JsonObject -> JwglJson.text(t, "name", "teacherName").takeIf(String::isNotEmpty)
                else -> null
            }
        }?.distinct()?.joinToString("、").orEmpty()
        return fromArr.ifEmpty { JwglJson.text(obj, "teacherNames", "teacherName") }
    }

    private fun isLastPage(data: JsonObject?, page: Int, recordCount: Int): Boolean {
        if (data == null) return true
        val pages = JwglJson.text(data, "pages").toIntOrNull() ?: 0
        val total = JwglJson.text(data, "total").toIntOrNull() ?: -1
        if (pages > 0) return page >= pages
        return if (total >= 0) page.toLong() * PAGE_SIZE >= total else recordCount < PAGE_SIZE
    }

    private suspend fun <T> withAuthenticatedRetry(
        block: suspend (UcloudTokenSession) -> CampusResult<T>,
    ): CampusResult<T> {
        val firstSession = when (val s = auth.ensureValidSession()) {
            is CampusResult.Ok -> s.value
            is CampusResult.Err -> return s
        }
        val firstResult = block(firstSession)
        if (firstResult is CampusResult.Err && firstResult.error is CampusError.SessionExpired) {
            val refreshed = when (val s = auth.ensureValidSession(forceRefresh = true, failedAccessToken = firstSession.accessToken)) {
                is CampusResult.Ok -> s.value
                is CampusResult.Err -> return s
            }
            return block(refreshed)
        }
        return firstResult
    }

    private fun ucloudGet(url: String, accessToken: String, student: Boolean): Request =
        baseRequestBuilder(url, accessToken, student).get().build()

    private fun ucloudPost(url: String, accessToken: String, body: RequestBody, student: Boolean): Request =
        baseRequestBuilder(url, accessToken, student).post(body).build()

    private fun baseRequestBuilder(url: String, accessToken: String, student: Boolean): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json, text/plain, */*")
            .header("Authorization", UcloudAuth.PORTAL_BASIC)
            .header("tenant-id", UcloudAuth.TENANT_ID)
            .header("Referer", PORTAL_REFERER)
        if (accessToken.isNotBlank()) {
            builder.header("Blade-Auth", accessToken)
        }
        if (student) {
            builder.header("identity", UcloudAuth.STUDENT_IDENTITY)
            builder.header("pragma", "no-cache")
        }
        return builder
    }

    private suspend fun executeApiJson(request: Request): CampusResult<JsonObject> = withContext(Dispatchers.IO) {
        try {
            httpClient.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext CampusResult.Err(CampusError.SessionExpired)
                }
                if (resp.code == 429) {
                    return@withContext CampusResult.Err(CampusError.Upstream(429, "429", "教学云请求过于频繁，请稍后重试"))
                }
                if (!resp.isSuccessful) {
                    return@withContext CampusResult.Err(CampusError.Upstream(resp.code, null, "HTTP ${resp.code}"))
                }
                val parsed = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                    ?: return@withContext CampusResult.Err(CampusError.Parse("ucloud-json", "响应不是有效 JSON"))
                val codeStr = JwglJson.text(parsed, "code")
                val codeInt = codeStr.toIntOrNull() ?: 0
                if (codeInt == 401) {
                    return@withContext CampusResult.Err(CampusError.SessionExpired)
                }
                val successStr = JwglJson.text(parsed, "success")
                val errorStr = JwglJson.text(parsed, "error")
                if (successStr.equals("false", ignoreCase = true) ||
                    (codeInt != 0 && codeInt !in 200..299) ||
                    errorStr.isNotEmpty()
                ) {
                    val msg = JwglJson.text(parsed, "msg", "error_description", "error").ifEmpty { "教学云拒绝了本次请求" }
                    return@withContext CampusResult.Err(CampusError.Upstream(resp.code, codeStr.ifEmpty { null }, msg))
                }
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

    private fun readBoundedBytes(stream: java.io.InputStream?, maxBytes: Long): CampusResult<ByteArray> {
        if (stream == null) return CampusResult.Ok(ByteArray(0))
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = stream.read(buf)
            if (n == -1) break
            total += n
            if (total > maxBytes) {
                return CampusResult.Err(CampusError.FileTooLarge(maxBytes))
            }
            out.write(buf, 0, n)
        }
        return CampusResult.Ok(out.toByteArray())
    }

    private fun parseClock(raw: String): LocalTime? {
        val m = Regex("""(\d{1,2}):(\d{2})""").find(raw) ?: return null
        return runCatching { LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt()) }.getOrNull()
    }
}

data class PendingUploadFile(
    val filename: String,
    val mimeType: String,
    val bytes: ByteArray,
    val uploadedResourceId: String? = null,
)

data class SubmissionSession(
    val assignmentId: String,
    val accountId: String,
    val stage: SubmissionStage = SubmissionStage.DRAFT,
    val content: String = "",
    val files: List<PendingUploadFile> = emptyList(),
    val lastError: CampusError? = null,
)

/**
 * R7-compliant idempotent submission state machine:
 * - Enforces explicit confirmation step
 * - Reuses already-uploaded resourceIds across retries
 * - On network timeout transitions to UNKNOWN and FORBIDS direct resubmission until verify() runs
 */
class SubmissionCoordinator(private val client: UcloudClient) {
    fun requestConfirmation(session: SubmissionSession): CampusResult<SubmissionSession> {
        if (session.stage == SubmissionStage.UNKNOWN) {
            return CampusResult.Err(CampusError.Forbidden("提交结果不明确，禁止直接重提，请先执行回查"))
        }
        return CampusResult.Ok(session.copy(stage = SubmissionStage.CONFIRMING, lastError = null))
    }

    suspend fun confirmAndSubmit(session: SubmissionSession): SubmissionSession {
        if (session.stage != SubmissionStage.CONFIRMING) {
            return session.copy(
                lastError = CampusError.Forbidden("请先在确认页核对信息后再提交"),
            )
        }
        if (session.content.isBlank() && session.files.isEmpty()) {
            return session.copy(
                stage = SubmissionStage.FAILED,
                lastError = CampusError.MutationFailed("submit", "请填写作业文字说明或至少添加一个附件"),
            )
        }
        // Pre-submit live eligibility check & resolve assignmentType / groupId / commitId
        var submitType = 0
        var submitGroupId = ""
        var submitCommitId = ""
        when (val live = client.homeworkDetail(session.assignmentId)) {
            is CampusResult.Ok -> {
                val det = live.value
                val now = LocalDateTime.now(UcloudClient.CAMPUS_ZONE)
                val (allowed, reason) = det.canSubmitInApp(now)
                if (!allowed) {
                    return session.copy(
                        stage = SubmissionStage.FAILED,
                        lastError = CampusError.Forbidden(reason ?: "教学云当前未开放此作业的提交"),
                    )
                }
                submitType = det.assignmentType
                submitGroupId = det.groupId
                submitCommitId = det.commitId
            }
            is CampusResult.Err -> {
                if (live.error is CampusError.SessionExpired) {
                    return session.copy(stage = SubmissionStage.FAILED, lastError = live.error)
                }
            }
        }
        val updatedFiles = session.files.toMutableList()
        for (i in updatedFiles.indices) {
            val file = updatedFiles[i]
            if (!file.uploadedResourceId.isNullOrBlank()) continue // Breakpoint reuse!
            when (val up = client.uploadAttachment(file.filename, file.mimeType, file.bytes)) {
                is CampusResult.Ok -> updatedFiles[i] = file.copy(uploadedResourceId = up.value.resourceId)
                is CampusResult.Err -> return session.copy(
                    stage = SubmissionStage.FAILED,
                    files = updatedFiles,
                    lastError = up.error,
                )
            }
        }
        val resourceIds = updatedFiles.mapNotNull { it.uploadedResourceId }
        return when (
            val sub = client.submitAssignment(
                assignmentId = session.assignmentId,
                content = session.content,
                attachmentIds = resourceIds,
                assignmentType = submitType,
                groupId = submitGroupId,
                commitId = submitCommitId,
            )
        ) {
            is CampusResult.Ok -> session.copy(stage = SubmissionStage.SUCCEEDED, files = updatedFiles, lastError = null)
            is CampusResult.Err -> {
                val nextStage = if (sub.error is CampusError.Timeout || sub.error is CampusError.Network) {
                    SubmissionStage.UNKNOWN
                } else {
                    SubmissionStage.FAILED
                }
                session.copy(stage = nextStage, files = updatedFiles, lastError = sub.error)
            }
        }
    }

    suspend fun verifyUnknownSubmission(session: SubmissionSession): SubmissionSession {
        if (session.stage != SubmissionStage.UNKNOWN) return session
        return when (val detail = client.homeworkDetail(session.assignmentId)) {
            is CampusResult.Ok -> {
                if (detail.value.status == SubmitStatus.SUBMITTED || detail.value.status == SubmitStatus.GRADED) {
                    session.copy(stage = SubmissionStage.SUCCEEDED, lastError = null)
                } else {
                    session.copy(stage = SubmissionStage.FAILED, lastError = CampusError.MutationFailed("verify", "回查确认尚未提交成功，可返回修改后重试"))
                }
            }
            is CampusResult.Err -> session.copy(stage = SubmissionStage.UNKNOWN, lastError = detail.error)
        }
    }
}
