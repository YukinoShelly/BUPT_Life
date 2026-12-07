package io.github.yukinoshelly.buptlife.core.campus.ucloud

import io.github.yukinoshelly.buptlife.core.common.CampusError
import io.github.yukinoshelly.buptlife.core.common.CampusResult
import io.github.yukinoshelly.buptlife.core.model.SubmissionStage
import io.github.yukinoshelly.buptlife.core.model.SubmitStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class UcloudAuthClientAndSubmitTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun fakeJwt(expEpochSec: Long): String {
        val header = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"alg":"HS256"}""".toByteArray(StandardCharsets.UTF_8))
        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"exp":$expEpochSec}""".toByteArray(StandardCharsets.UTF_8))
        return "$header.$payload.sig"
    }

    // ==================== POSITIVE & NEGATIVE: CAS TICKET URL GUARD ====================
    @Test
    fun casTicketPositiveAndStrictNegativeVectors() {
        // Positive
        assertEquals("ST-12345-abc.bupt", CasTicket.extractCallbackTicket("https://ucloud.bupt.edu.cn/?ticket=ST-12345-abc.bupt"))
        assertEquals("ST-999", CasTicket.extractCallbackTicket("https://ucloud.bupt.edu.cn:443?ticket=ST-999"))
        assertTrue(CasTicket.isSchoolUrl("https://auth.bupt.edu.cn/authserver/login"))
        // Negative (all attack/malformed variants)
        assertNull(CasTicket.extractCallbackTicket("http://ucloud.bupt.edu.cn/?ticket=ST-123"))
        assertNull(CasTicket.extractCallbackTicket("https://ucloud.bupt.edu.cn.evil.com/?ticket=ST-123"))
        assertNull(CasTicket.extractCallbackTicket("https://a@ucloud.bupt.edu.cn/?ticket=ST-123"))
        assertNull(CasTicket.extractCallbackTicket("https://ucloud.bupt.edu.cn:8443/?ticket=ST-123"))
        assertNull(CasTicket.extractCallbackTicket("https://ucloud.bupt.edu.cn/work?ticket=ST-123"))
        assertNull(CasTicket.extractCallbackTicket("https://ucloud.bupt.edu.cn/#?ticket=ST-123"))
        assertNull(CasTicket.extractCallbackTicket("https://ucloud.bupt.edu.cn/?ticket=PT-123"))
        assertNull(CasTicket.extractCallbackTicket("https://ucloud.bupt.edu.cn/?ticket=ST-1&ticket=ST-2"))
        assertNull(CasTicket.extractCallbackTicket("https://ucloud.bupt.edu.cn/?ticket=ST-1%202"))
        assertFalse(CasTicket.isSchoolUrl("https://evil.com/authserver/login"))
    }

    // ==================== POSITIVE & NEGATIVE: 3-STEP OAUTH + CONCURRENT SINGLE-FLIGHT REFRESH ====================
    @Test
    fun threeStepOAuthPositiveAndEmptyRolesNegative() = runTest {
        val now = 1_800_000_000L
        val fixedClock = Clock.fixed(Instant.ofEpochSecond(now), ZoneOffset.UTC)
        val auth = UcloudAuth(server.url("/").toString(), InMemoryUcloudSessionStore(), clock = fixedClock)

        server.enqueue(MockResponse().setBody("""{"access_token":"${fakeJwt(now + 3600)}","refresh_token":"${fakeJwt(now + 86400)}"}"""))
        server.enqueue(MockResponse().setBody("""{"data":[{"id":"JS005:1528","roleName":"学生"}]}"""))
        server.enqueue(MockResponse().setBody("""{"user_id":"1001","user_name":"2099000001","real_name":"测试同学","access_token":"${fakeJwt(now + 3600)}"}"""))

        val ok = auth.signInWithTicket("ST-mock-12345")
        assertTrue(ok is CampusResult.Ok)
        assertEquals("1001", ok.getOrNull()?.userId)
        assertEquals("JS005:1528", ok.getOrNull()?.roleId)

        // Negative: empty roles must fail cleanly
        server.enqueue(MockResponse().setBody("""{"access_token":"${fakeJwt(now + 3600)}","refresh_token":"${fakeJwt(now + 86400)}"}"""))
        server.enqueue(MockResponse().setBody("""{"data":[]}"""))
        val emptyRoles = auth.signInWithTicket("ST-mock-empty")
        assertTrue(emptyRoles.errorOrNull() is CampusError.BadCredentials)
    }

    @Test
    fun fiveConcurrentExpiredCallersTriggerExactlyOneSingleFlightRefresh() = runTest {
        val now = 1_800_000_000L
        val refreshCalls = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path?.contains("/ykt-basics/oauth/token") == true) {
                    refreshCalls.incrementAndGet()
                    Thread.sleep(60)
                    return MockResponse().setBody(
                        """{"user_id":"1001","user_name":"2099000001","real_name":"测试同学","access_token":"${fakeJwt(now + 3600)}","refresh_token":"${fakeJwt(now + 86400)}"}""",
                    )
                }
                return MockResponse().setResponseCode(404)
            }
        }
        // Access token expires within 30s (< 60s skew rule!), refresh token valid
        val store = InMemoryUcloudSessionStore(
            UcloudTokenSession("1001", "2099000001", "测试同学", fakeJwt(now + 30), fakeJwt(now + 86400), "JS005:1"),
        )
        val auth = UcloudAuth(server.url("/").toString(), store, clock = Clock.fixed(Instant.ofEpochSecond(now), ZoneOffset.UTC))

        val results = (1..5).map { async { auth.ensureValidSession() } }.awaitAll()
        assertTrue(results.all { it is CampusResult.Ok })
        assertEquals("Single-flight lock must issue exactly 1 refresh request", 1, refreshCalls.get())
    }

    // ==================== POSITIVE & NEGATIVE: GOING SITE, UNDONE, WORKS, DETAIL, DOMAIN GUARD ====================
    @Test
    fun ucloudGoingSiteUndoneWorksAndDetailEndToEndPositive() = runTest {
        val now = 1_800_000_000L
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path.orEmpty()
                return when {
                    p.startsWith("/ykt-site/site/list/student/current") -> MockResponse().setBody(
                        """{"success":true,"data":{"records":[{"id":"1902837465102938471","siteName":"计算机网络","teachers":[{"name":"张教授"}]},{"id":"1902837465102938472","siteName":"失效测试课","teachers":["李老师"]}]}}""",
                    )
                    p.startsWith("/blade-chat/web/chat/myCourse") -> MockResponse().setBody(
                        """{"success":true,"data":[{"siteId":"1902837465102938471","startTime":"09:50","endTime":"11:25"}]}""",
                    )
                    p.startsWith("/ykt-site/site/student/undone") -> MockResponse().setBody(
                        """{"success":true,"data":{"undoneNum":2,"undoneList":[
                            {"activityId":"1987654321098765401","activityName":"实验三","type":3,"endTime":"2026-12-08 23:59:00"},
                            {"activityId":"1987654321098765406","activityName":"已过期作业","type":3,"endTime":"2026-12-01 23:59:00"}
                        ]}}""",
                    )
                    p.startsWith("/ykt-site/work/student/list") -> {
                        val body = request.body.readUtf8()
                        if (body.contains("1902837465102938472")) {
                            MockResponse().setResponseCode(500).setBody("upstream fail")
                        } else {
                            MockResponse().setBody(
                                """{"success":true,"data":{"records":[
                                    {"id":"1987654321098765401","assignmentTitle":"实验三","assignmentStatus":99,"assignmentEndTime":"2026-12-08 23:59:00"},
                                    {"id":"1987654321098765407","assignmentTitle":"实验二","assignmentStatus":0,"submitTime":"2026-12-01 20:00:00"}
                                ]}}""",
                            )
                        }
                    }
                    p.startsWith("/ykt-site/work/detail") -> {
                        if (p.contains("1987654321098765406")) {
                            MockResponse().setBody("""{"success":true,"data":{"id":"1987654321098765406","assignmentTitle":"已过期作业","assignmentStatus":99,"assignmentType":0,"isOvertimeCommit":1,"assignmentEndTime":"2026-12-01 23:59:00"}}""")
                        } else {
                            MockResponse().setBody("""{"success":true,"data":{"id":"1987654321098765401","assignmentTitle":"实验三","assignmentStatus":99,"assignmentType":0,"isOvertimeCommit":0,"totalNum":60,"noSubmitNum":15,"assignmentResource":[{"resourceId":"r1"}]}}""")
                        }
                    }
                    p.startsWith("/ykt-site/work/submit-view") -> MockResponse().setBody("""{"success":true,"data":{"assignmentComment":"良好"}}""")
                    p.startsWith("/blade-source/resource/list/byId") -> MockResponse().setBody("""{"success":true,"data":[{"id":"r1","name":"guide.pdf","ext":"pdf"}]}""")
                    p.startsWith("/blade-source/resource/preview-url") -> MockResponse().setBody("""{"success":true,"data":{"previewUrl":"https://apiucloud.bupt.edu.cn/file/guide.pdf"}}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val store = InMemoryUcloudSessionStore(
            UcloudTokenSession("1001", "2099000001", "测试同学", fakeJwt(now + 3600), fakeJwt(now + 86400), "JS005:1"),
        )
        val auth = UcloudAuth(server.url("/").toString(), store, clock = Clock.fixed(Instant.ofEpochSecond(now), ZoneOffset.UTC))
        val client = UcloudClient(auth, server.url("/").toString())

        // 1. goingSite resolves course name & teacher from siteMap
        val going = client.goingSites().getOrNull()!!
        assertEquals(1, going.size)
        assertEquals("计算机网络", going.single().courseName)
        assertEquals("张教授", going.single().teachers)

        // 2. undoneList resolves missing courseInfo via reverse search & detects expired isOvertimeCommit=1
        val undone = client.undoneList(LocalDateTime.of(2026, 12, 7, 10, 0)).getOrNull()!!
        assertEquals(2, undone.size)
        assertEquals("计算机网络", undone.first { it.id == "1987654321098765401" }.courseName)
        assertFalse(undone.first { it.id == "1987654321098765406" }.lateAllowed)

        // 3. worksPatrol tolerates 1 failed course while reporting submitted + unsubmitted
        val patrol = client.worksPatrol().getOrNull()!!
        assertEquals(2, patrol.courseCount)
        assertEquals(1, patrol.submitted.size)
        assertEquals(1, patrol.unsubmitted.size)
        assertEquals(listOf("失效测试课"), patrol.failedCourses)

        // 4. homeworkDetail merges detail + submit-view + resources + previewUrl
        val detail = client.homeworkDetail("1987654321098765401").getOrNull()!!
        assertEquals(45, detail.submittedNum)
        assertEquals("良好", detail.comment)
        assertEquals("https://apiucloud.bupt.edu.cn/file/guide.pdf", detail.attachments.single().previewUrl)
    }

    @Test
    fun attachmentNegativeRejectsNonSchoolDomainAndOversizedStream() = runTest {
        val now = 1_800_000_000L
        val store = InMemoryUcloudSessionStore(
            UcloudTokenSession("1001", "2099000001", "测试同学", fakeJwt(now + 3600), fakeJwt(now + 86400), "JS005:1"),
        )
        val auth = UcloudAuth(server.url("/").toString(), store, clock = Clock.fixed(Instant.ofEpochSecond(now), ZoneOffset.UTC))

        // Negative 1: non-bupt domain must fail WITHOUT hitting network
        val strictClient = UcloudClient(auth, server.url("/").toString(), allowLocalhostAttachmentsForTest = false)
        val forbidden = strictClient.downloadAttachment("https://evil.example.com/steal.pdf")
        assertTrue(forbidden.errorOrNull() is CampusError.Forbidden)
        assertEquals(0, server.requestCount)

        // Negative 2: stream exceeding maxBytes aborts immediately even with chunked body
        server.enqueue(MockResponse().setChunkedBody(okio.Buffer().write(ByteArray(2048)), 256))
        val testClient = UcloudClient(auth, server.url("/").toString(), allowLocalhostAttachmentsForTest = true)
        val tooLarge = testClient.downloadAttachment(server.url("/huge.bin").toString(), maxBytes = 1024L)
        assertTrue(tooLarge.errorOrNull() is CampusError.FileTooLarge)
    }

    // ==================== POSITIVE & NEGATIVE: R7 SUBMISSION STATE MACHINE ====================
    @Test
    fun submissionCoordinatorEnforcesConfirmationBreakpointReuseAndUnknownVerify() = runTest {
        val now = 1_800_000_000L
        val uploadCount = AtomicInteger(0)
        val submitCount = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path.orEmpty()
                return when {
                    p.startsWith("/blade-source/resource/upload/biz") -> {
                        val n = uploadCount.incrementAndGet()
                        if (n == 2) MockResponse().setBody("""{"success":false,"msg":"临时上传故障"}""")
                        else MockResponse().setBody("""{"success":true,"data":"res_$n"}""")
                    }
                    p.startsWith("/blade-source/resource/preview-url") -> MockResponse().setBody("""{"success":true,"data":{"previewUrl":""}}""")
                    p.startsWith("/ykt-site/work/submit-view") -> MockResponse().setBody("""{"success":true,"data":{"submitTime":"2026-12-07 14:00:00"}}""")
                    p.startsWith("/ykt-site/work/submit") -> {
                        submitCount.incrementAndGet()
                        // Simulate network timeout on submit!
                        MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.NO_RESPONSE)
                    }
                    p.startsWith("/ykt-site/work/detail") -> MockResponse().setBody(
                        """{"success":true,"data":{"id":"hw1","assignmentTitle":"实验三","assignmentStatus":0,"submitTime":"2026-12-07 14:00:00"}}""",
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val fastClient = OkHttpClient.Builder().readTimeout(300, TimeUnit.MILLISECONDS).build()
        val store = InMemoryUcloudSessionStore(
            UcloudTokenSession("1001", "2099000001", "测试同学", fakeJwt(now + 3600), fakeJwt(now + 86400), "JS005:1"),
        )
        val auth = UcloudAuth(server.url("/").toString(), store, fastClient, Clock.fixed(Instant.ofEpochSecond(now), ZoneOffset.UTC))
        val client = UcloudClient(auth, server.url("/").toString(), fastClient)
        val coord = SubmissionCoordinator(client)

        val draft = SubmissionSession(
            assignmentId = "hw1",
            accountId = "1001",
            content = "done",
            files = listOf(
                PendingUploadFile("a.pdf", "application/pdf", byteArrayOf(1, 2)),
                PendingUploadFile("b.zip", "application/zip", byteArrayOf(3, 4)),
            ),
        )

        // Negative: cannot submit directly from DRAFT without confirmation
        val skippedConfirm = coord.confirmAndSubmit(draft)
        assertTrue(skippedConfirm.lastError is CampusError.Forbidden)

        // Attempt 1: file 1 uploads (res_1), file 2 fails -> FAILED while preserving res_1
        val confirmed1 = coord.requestConfirmation(draft).getOrNull()!!
        val failedUpload = coord.confirmAndSubmit(confirmed1)
        assertEquals(SubmissionStage.FAILED, failedUpload.stage)
        assertEquals("res_1", failedUpload.files[0].uploadedResourceId)
        assertNull(failedUpload.files[1].uploadedResourceId)

        // Attempt 2: file 1 is REUSED (no duplicate upload), file 2 uploads, submit times out -> UNKNOWN
        val confirmed2 = coord.requestConfirmation(failedUpload).getOrNull()!!
        val unknown = coord.confirmAndSubmit(confirmed2)
        assertEquals(SubmissionStage.UNKNOWN, unknown.stage)
        assertEquals("File 1 must not be uploaded twice", 3, uploadCount.get())
        assertEquals(1, submitCount.get())

        // Negative (R7): UNKNOWN state MUST forbid requesting confirmation / resubmitting directly
        assertTrue(coord.requestConfirmation(unknown).errorOrNull() is CampusError.Forbidden)

        // Positive (R7): verifyUnknownSubmission confirms via detail/submit-view -> SUCCEEDED
        val verified = coord.verifyUnknownSubmission(unknown)
        assertEquals(SubmissionStage.SUCCEEDED, verified.stage)
    }
}
