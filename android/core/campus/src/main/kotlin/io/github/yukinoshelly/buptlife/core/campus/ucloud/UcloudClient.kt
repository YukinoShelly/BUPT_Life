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
        const val MAX_ATTACHMENT_BYTES: Long = 100L * 1024L * 1024L
        const val MAX_EXPIRED_LOOKUPS = 20
        const val BATCH_CONCURRENCY = 5
        private val JSON_MT = "application/json; charset=utf-8".toMediaType()
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()

        fun parseBeijingDateTime(raw: String): LocalDateTime? {
            val s = raw.trim()
            if (s.isEmpty()) return null
            // Support millisecond epoch timestamps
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
            val req = Request.Builder()
                .url(url)
                .post("{}".toRequestBody(JSON_MT))
                .header("Authorization", UcloudAuth.PORTAL_BASIC)
                .header("Blade-Auth", session.accessToken)
                .build()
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
            val req = studentGet(url.toString(), session.accessToken)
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
                val id = JwglJson.text(obj, "activityId", "id")
                val title = JwglJson.text(obj, "activityName", "title")
                if (id.isEmpty() || title.isEmpty()) return@mapNotNull null
                val typeCode = JwglJson.text(obj, "type").toIntOrNull() ?: 0
                val type = when (typeCode) {
                    2 -> ActivityType.SURVEY
                    3 -> ActivityType.HOMEWORK
                    4 -> ActivityType.QUIZ
                    else -> ActivityType.OTHER
                }
                Activity(
                    id = id,
                    siteId = JwglJson.text(obj, "siteId"),
                    courseName = JwglJson.text(obj, "siteName", "courseName"),
                    teachers = "",
                    chapterName = "",
                    title = title,
                    type = type,
                    beginTime = null,
                    dueTime = parseBeijingDateTime(JwglJson.text(obj, "endTime", "assignmentEndTime")),
                    status = SubmitStatus.NOT_SUBMITTED,
                    lateAllowed = true, // refined below for expired entries via bounded detail lookups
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
                        siteId = found.siteId,
                        courseName = found.name,
                        teachers = found.teachers,
                    )
                }
            }

            // Bounded expired detail probe (MAX_EXPIRED_LOOKUPS = 20, batch = 5) to classify isOvertimeCommit
            val expiredIndices = parsed.indices
                .filter { idx -> val d = parsed[idx].dueTime; d != null && d.isBefore(now) }
                .take(MAX_EXPIRED_LOOKUPS)
            for (batch in expiredIndices.chunked(BATCH_CONCURRENCY)) {
                val details = coroutineScope {
                    batch.map { idx ->
                        async { idx to fetchDetailInternal(session, parsed[idx].id).getOrNull() }
                    }.awaitAll()
                }
                for ((idx, det) in details) {
                    if (det != null) {
                        parsed[idx] = parsed[idx].copy(
                            lateAllowed = det.lateAllowed,
                            status = det.status,
                            isGroupWork = det.isGroupWork,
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
                            if (work.status == SubmitStatus.SUBMITTED || work.status == SubmitStatus.GRADED || work.submitTime != null) {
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

    /** Parallel detail + submit-view + resource metadata + preview URLs (batch=5). */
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
                val req = Request.Builder().url(rawUrl).get().build()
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
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", filename, bytes.toRequestBody(mimeType.toMediaType()))
                .addFormDataPart("userId", session.userId)
                .addFormDataPart("bizType", "3")
                .build()
            val req = Request.Builder()
                .url("${apiBaseUrl.trimEnd('/')}/blade-source/resource/upload/biz")
                .post(body)
                .header("Authorization", UcloudAuth.PORTAL_BASIC)
                .header("Blade-Auth", session.accessToken)
                .build()
            val root = when (val r = executeApiJson(req)) {
                is CampusResult.Ok -> r.value
                is CampusResult.Err -> return@withAuthenticatedRetry r
            }
            val success = JwglJson.text(root, "success").equals("true", ignoreCase = true)
            val resourceId = JwglJson.text(root, "data")
            if (!success || resourceId.isEmpty()) {
                return@withAuthenticatedRetry CampusResult.Err(
                    CampusError.MutationFailed("upload", JwglJson.text(root, "msg").ifEmpty { "附件上传失败" }),
                )
            }
            // Preview lookup failure must NOT turn a completed upload into failure (prevents duplicate orphan uploads)
            val preview = fetchPreviewUrlInternal(resourceId).getOrNull()
            CampusResult.Ok(UploadResult(resourceId, preview, filename))
        }

    /** Submit personal assignment (`/ykt-site/work/submit`). */
    suspend fun submitAssignment(
        assignmentId: String,
        content: String,
        attachmentIds: List<String>,
    ): CampusResult<Unit> = withAuthenticatedRetry { session ->
        val payload = buildJsonObject {
            put("assignmentId", assignmentId)
            put("assignmentType", 0)
            put("assignmentContent", content.trimEnd())
            put("attachmentIds", buildJsonArray { attachmentIds.forEach { add(JsonPrimitive(it)) } })
            put("userId", session.userId)
            put("groupId", "")
            put("commitId", "")
        }
        val req = Request.Builder()
            .url("${apiBaseUrl.trimEnd('/')}/ykt-site/work/submit")
            .post(payload.toString().toRequestBody(JSON_MT))
            .header("Authorization", UcloudAuth.PORTAL_BASIC)
            .header("Blade-Auth", session.accessToken)
            .build()
        val root = when (val r = executeApiJson(req)) {
            is CampusResult.Ok -> r.value
            is CampusResult.Err -> return@withAuthenticatedRetry r
        }
        if (!JwglJson.text(root, "success").equals("true", ignoreCase = true)) {
            return@withAuthenticatedRetry CampusResult.Err(
                CampusError.MutationFailed("submit", JwglJson.text(root, "msg").ifEmpty { "作业提交失败" }),
            )
        }
        CampusResult.Ok(Unit)
    }

    private suspend fun listCurrentCoursesInternal(session: UcloudTokenSession): CampusResult<List<UcloudCourse>> {
        val url = "${apiBaseUrl.trimEnd('/')}/ykt-site/site/list/student/current".toHttpUrl()
            .newBuilder()
            .addQueryParameter("size", "999")
            .addQueryParameter("current", "1")
            .addQueryParameter("userId", session.userId)
            .addQueryParameter("siteRoleCode", "2")
            .build()
        val req = Request.Builder()
            .url(url)
            .get()
            .header("Authorization", UcloudAuth.PORTAL_BASIC)
            .header("Blade-Auth", session.accessToken)
            .build()
        return executeApiJson(req).map { root ->
            val data = root["data"] as? JsonObject
            val records = data?.get("records") as? JsonArray ?: JsonArray(emptyList())
            records.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = JwglJson.text(obj, "id", "siteId")
                val name = JwglJson.text(obj, "siteName", "courseName")
                if (id.isEmpty() || name.isEmpty()) return@mapNotNull null
                val teachersArr = obj["teachers"] as? JsonArray
                val teachers = teachersArr?.mapNotNull { t ->
                    when (t) {
                        is JsonPrimitive -> t.content.trim().takeIf(String::isNotEmpty)
                        is JsonObject -> JwglJson.text(t, "name", "teacherName").takeIf(String::isNotEmpty)
                        else -> null
                    }
                }?.distinct()?.joinToString("、")
                    ?: JwglJson.text(obj, "teacherNames", "teacherName")
                UcloudCourse(id, name, teachers)
            }
        }
    }

    private suspend fun fetchCourseWorksInternal(
        session: UcloudTokenSession,
        course: UcloudCourse,
    ): CampusResult<List<Activity>> {
        val payload = buildJsonObject {
            put("siteId", course.siteId)
            put("current", 1)
            put("size", 200)
        }
        val req = Request.Builder()
            .url("${apiBaseUrl.trimEnd('/')}/ykt-site/work/student/list")
            .post(payload.toString().toRequestBody(JSON_MT))
            .header("Authorization", UcloudAuth.PORTAL_BASIC)
            .header("Blade-Auth", session.accessToken)
            .build()
        return executeApiJson(req).map { root ->
            val records = (root["data"] as? JsonObject)?.get("records") as? JsonArray ?: JsonArray(emptyList())
            records.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = JwglJson.text(obj, "id", "assignmentId")
                val title = JwglJson.text(obj, "assignmentTitle", "title")
                if (id.isEmpty() || title.isEmpty()) return@mapNotNull null
                val submitTime = parseBeijingDateTime(JwglJson.text(obj, "submitTime", "commitTime"))
                val statusStr = JwglJson.text(obj, "assignmentStatus", "studentAssignmentStatus")
                val status = when {
                    statusStr == "0" || submitTime != null -> SubmitStatus.SUBMITTED
                    statusStr == "99" -> SubmitStatus.NOT_SUBMITTED
                    else -> SubmitStatus.UNKNOWN
                }
                Activity(
                    id = id,
                    siteId = course.siteId,
                    courseName = course.name,
                    teachers = course.teachers,
                    chapterName = JwglJson.text(obj, "chapterName"),
                    title = title,
                    type = ActivityType.HOMEWORK,
                    beginTime = parseBeijingDateTime(JwglJson.text(obj, "assignmentBeginTime")),
                    dueTime = parseBeijingDateTime(JwglJson.text(obj, "assignmentEndTime", "endTime")),
                    status = status,
                    lateAllowed = JwglJson.text(obj, "isOvertimeCommit") == "0",
                    content = "",
                    submitTime = submitTime,
                )
            }
        }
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

        if (ActivityType.HOMEWORK in types) {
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
                val req = Request.Builder().url(url).get()
                    .header("Authorization", UcloudAuth.PORTAL_BASIC)
                    .header("Blade-Auth", session.accessToken)
                    .build()
                val arr = (executeApiJson(req).getOrNull()?.get("data") as? JsonObject)?.get("records") as? JsonArray
                arr?.mapNotNull { (it as? JsonObject)?.let { o -> JwglJson.text(o, "id").takeIf(String::isNotEmpty) } }.orEmpty()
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
                val req = Request.Builder().url(url).get()
                    .header("Authorization", UcloudAuth.PORTAL_BASIC)
                    .header("Blade-Auth", session.accessToken)
                    .build()
                val arr = (executeApiJson(req).getOrNull()?.get("data") as? JsonObject)?.get("records") as? JsonArray
                arr?.mapNotNull { (it as? JsonObject)?.let { o -> JwglJson.text(o, "id").takeIf(String::isNotEmpty) } }.orEmpty()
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
        val req = Request.Builder()
            .url("${apiBaseUrl.trimEnd('/')}/ykt-site/work/student/list")
            .post(payload.toString().toRequestBody(JSON_MT))
            .header("Authorization", UcloudAuth.PORTAL_BASIC)
            .header("Blade-Auth", session.accessToken)
            .build()
        val arr = (executeApiJson(req).getOrNull()?.get("data") as? JsonObject)?.get("records") as? JsonArray
        return arr?.mapNotNull { (it as? JsonObject)?.let { o -> JwglJson.text(o, "id", "assignmentId").takeIf(String::isNotEmpty) } }.orEmpty()
    }

    private suspend fun fetchDetailInternal(session: UcloudTokenSession, assignmentId: String): CampusResult<Activity> =
        coroutineScope {
            val detailDeferred = async {
                val url = "${apiBaseUrl.trimEnd('/')}/ykt-site/work/detail".toHttpUrl()
                    .newBuilder().addQueryParameter("assignmentId", assignmentId).build()
                executeApiJson(studentGet(url.toString(), session.accessToken))
            }
            val submitViewDeferred = async {
                val url = "${apiBaseUrl.trimEnd('/')}/ykt-site/work/submit-view".toHttpUrl()
                    .newBuilder().addQueryParameter("assignmentId", assignmentId).build()
                executeApiJson(
                    Request.Builder().url(url).get()
                        .header("Authorization", UcloudAuth.PORTAL_BASIC)
                        .header("Blade-Auth", session.accessToken)
                        .build(),
                ).getOrNull()?.get("data") as? JsonObject
            }

            val detailRoot = when (val r = detailDeferred.await()) {
                is CampusResult.Ok -> r.value
                is CampusResult.Err -> return@coroutineScope r
            }
            val data = detailRoot["data"] as? JsonObject
                ?: return@coroutineScope CampusResult.Err(CampusError.Parse("detail", "缺少作业详情 data"))
            val submitView = submitViewDeferred.await()

            val statusStr = JwglJson.text(data, "assignmentStatus", "studentAssignmentStatus")
            val submitTimeStr = JwglJson.text(data, "submitTime").ifEmpty { JwglJson.text(submitView, "submitTime") }
            val scoreStr = JwglJson.text(data, "assignmentScore").ifEmpty { JwglJson.text(submitView, "assignmentScore") }.ifEmpty { null }
            val status = when {
                scoreStr != null && scoreStr != "0" -> SubmitStatus.GRADED
                statusStr == "0" || submitTimeStr.isNotEmpty() -> SubmitStatus.SUBMITTED
                statusStr == "99" -> SubmitStatus.NOT_SUBMITTED
                else -> SubmitStatus.UNKNOWN
            }

            val rawRes = data["assignmentResource"] as? JsonArray ?: JsonArray(emptyList())
            val resIds = rawRes.mapNotNull { (it as? JsonObject)?.let { o -> JwglJson.text(o, "resourceId", "id").takeIf(String::isNotEmpty) } }.distinct()
            val attachments = if (resIds.isNotEmpty()) {
                fetchResourcesInternal(session, resIds)
            } else {
                emptyList()
            }

            val rawMap = data.entries.associate { (k, v) -> k to v.toString().trim('"') }
            val assignmentType = JwglJson.text(data, "assignmentType")
            val groupId = JwglJson.text(data, "groupId")
            val teamId = JwglJson.text(data, "teamId")
            val isGroup = assignmentType != "0" && assignmentType.isNotEmpty() ||
                (groupId.isNotEmpty() && groupId != "0") || (teamId.isNotEmpty() && teamId != "0")
            val totalNum = JwglJson.text(data, "totalNum").toIntOrNull() ?: 0
            val noSubmitNum = JwglJson.text(data, "noSubmitNum").toIntOrNull() ?: 0

            CampusResult.Ok(
                Activity(
                    id = JwglJson.text(data, "id", "assignmentId").ifEmpty { assignmentId },
                    siteId = JwglJson.text(data, "siteId"),
                    courseName = JwglJson.text(data, "siteName", "className"),
                    teachers = JwglJson.text(data, "teacherName"),
                    chapterName = JwglJson.text(data, "chapterName"),
                    title = JwglJson.text(data, "assignmentTitle", "title"),
                    type = ActivityType.HOMEWORK,
                    beginTime = parseBeijingDateTime(JwglJson.text(data, "assignmentBeginTime")),
                    dueTime = parseBeijingDateTime(JwglJson.text(data, "assignmentEndTime", "endTime")),
                    status = status,
                    lateAllowed = JwglJson.text(data, "isOvertimeCommit") == "0",
                    isGroupWork = isGroup,
                    content = JwglJson.text(data, "assignmentContent"),
                    totalNum = totalNum,
                    submittedNum = (totalNum - noSubmitNum).coerceAtLeast(0),
                    submitTime = parseBeijingDateTime(submitTimeStr),
                    score = scoreStr,
                    comment = JwglJson.text(data, "assignmentComment").ifEmpty { JwglJson.text(submitView, "assignmentComment") }.ifEmpty { null },
                    attachments = attachments,
                    rawFields = rawMap,
                ),
            )
        }

    private suspend fun fetchResourcesInternal(session: UcloudTokenSession, resourceIds: List<String>): List<ActivityAttachment> {
        val url = "${apiBaseUrl.trimEnd('/')}/blade-source/resource/list/byId".toHttpUrl()
            .newBuilder().addQueryParameter("resourceIds", resourceIds.joinToString(",")).build()
        val req = Request.Builder().url(url).get()
            .header("Authorization", UcloudAuth.PORTAL_BASIC)
            .header("Blade-Auth", session.accessToken)
            .build()
        val arr = executeApiJson(req).getOrNull()?.get("data") as? JsonArray ?: return emptyList()
        val previews = mutableMapOf<String, String>()
        for (batch in resourceIds.chunked(BATCH_CONCURRENCY)) {
            val urls = coroutineScope {
                batch.map { id -> async { id to fetchPreviewUrlInternal(id).getOrNull() } }.awaitAll()
            }
            for ((id, pUrl) in urls) {
                if (!pUrl.isNullOrEmpty()) previews[id] = pUrl
            }
        }
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = JwglJson.text(obj, "id", "storageId")
            val name = JwglJson.text(obj, "name")
            val ext = JwglJson.text(obj, "ext")
            if (id.isEmpty()) return@mapNotNull null
            ActivityAttachment(id, name, ext, "", previews[id].orEmpty())
        }
    }

    private suspend fun fetchPreviewUrlInternal(resourceId: String): CampusResult<String> {
        val url = "${apiBaseUrl.trimEnd('/')}/blade-source/resource/preview-url".toHttpUrl()
            .newBuilder().addQueryParameter("resourceId", resourceId).build()
        return executeApiJson(Request.Builder().url(url).get().build()).map { root ->
            JwglJson.text(root["data"] as? JsonObject, "previewUrl")
        }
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

    private fun studentGet(url: String, accessToken: String): Request = Request.Builder()
        .url(url)
        .get()
        .header("Authorization", UcloudAuth.PORTAL_BASIC)
        .header("Blade-Auth", accessToken)
        .header("tenant-id", UcloudAuth.TENANT_ID)
        .header("identity", UcloudAuth.STUDENT_IDENTITY)
        .header("pragma", "no-cache")
        .header("Referer", "https://ucloud.bupt.edu.cn/")
        .build()

    private suspend fun executeApiJson(request: Request): CampusResult<JsonObject> = withContext(Dispatchers.IO) {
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
                    ?: return@withContext CampusResult.Err(CampusError.Parse("ucloud-json", "响应不是有效 JSON"))
                if (JwglJson.text(parsed, "code") == "401") {
                    return@withContext CampusResult.Err(CampusError.SessionExpired)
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
                lastError = CampusError.Forbidden("必须先经过确认页才允许提交（R7）"),
            )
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
        return when (val sub = client.submitAssignment(session.assignmentId, session.content, resourceIds)) {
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
