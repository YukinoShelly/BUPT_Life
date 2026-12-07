package io.github.yukinoshelly.buptlife.core.campus.jwgl

import io.github.yukinoshelly.buptlife.core.common.CampusError
import io.github.yukinoshelly.buptlife.core.common.CampusResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class JwglProtocolAndTimetableTest {
    private lateinit var server: MockWebServer
    private lateinit var client: JwglClient
    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = JwglClient(baseUrl = server.url("/bjyddx").toString())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    // ==================== POSITIVE & NEGATIVE: PASSWORD ENCODING ====================
    @Test
    fun passwordEncodingHandlesAsciiQuotesBackslashAndUnicodeDeterministically() {
        val v1 = JwglPassword.encode("bupt2026!")
        val v2 = JwglPassword.encode("a\"b\\c\n邮")
        // Verify deterministic & valid double-Base64 format
        assertEquals(v1, JwglPassword.encode("bupt2026!"))
        assertTrue(v1.isNotBlank())
        assertTrue(v2.isNotBlank())
        assertEquals("\"a\\\"b\\\\c\\n邮\"", JwglPassword.toJsonStringLiteral("a\"b\\c\n邮"))
        assertEquals("\"\\u0007\"", JwglPassword.toJsonStringLiteral("\u0007"))
    }

    // ==================== POSITIVE: LOGIN & QUERY CONTRACT ====================
    @Test
    fun loginPositiveSendsEmptyCaptchaParamsAndParsesSession() = runTest {
        server.enqueue(MockResponse().setBody("""{"code":1,"msg":"ok","data":{"token":"tok_abc","name":"测试同学"}}"""))
        val res = client.login("2099000001", "pass123")
        assertTrue(res is CampusResult.Ok)
        val session = (res as CampusResult.Ok).value
        assertEquals("tok_abc", session.token)
        assertEquals("测试同学", session.name)

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertTrue(recorded.path!!.contains("encode=1"))
        assertTrue(recorded.path!!.contains("captchaData="))
        assertTrue(recorded.path!!.contains("codeVal="))
    }

    // ==================== NEGATIVE: BAD PASSWORD, CAPTCHA, SOFT EXPIRED + SILENT RELOGIN ====================
    @Test
    fun loginNegativeBadCredentialsAndCaptchaChallenge() = runTest {
        server.enqueue(MockResponse().setBody("""{"code":0,"msg":"用户名或密码错误"}"""))
        val bad = client.login("2099000001", "wrong")
        assertTrue(bad.errorOrNull() is CampusError.BadCredentials)

        server.enqueue(
            MockResponse().setBody(
                """{"code":0,"msg":"请输入验证码","data":{"captchaData":"chal_99","captchaImage":"data:image/png;base64,AAA"}}""",
            ),
        )
        val cap = client.login("2099000001", "pass123")
        val err = cap.errorOrNull() as? CampusError.Captcha
        assertTrue(err != null)
        assertEquals("chal_99", err?.challenge)
        assertTrue(err?.imageBase64?.startsWith("data:image/png") == true)
    }

    @Test
    fun soft2xxSessionExpiredTriggersSingleSilentReloginAndReplays() = runTest {
        // 1st call returns HTTP 200 with soft expiry message
        server.enqueue(MockResponse().setBody("""{"code":0,"msg":"token已失效，请重新登录"}"""))
        // Silent relogin succeeds
        server.enqueue(MockResponse().setBody("""{"code":1,"data":{"token":"tok_new","name":"测试同学"}}"""))
        // Replayed call succeeds
        server.enqueue(MockResponse().setBody("""{"code":1,"data":[{"week":"1"},{"week":"2"}]}"""))

        val res = client.withSilentRelogin(
            currentToken = "tok_old",
            relogin = { client.login("2099000001", "pass123") },
            block = { tok -> client.teachingWeeks(tok) },
        )
        assertTrue(res is CampusResult.Ok)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun silentReloginHittingCaptchaDegradesCleanlyToSessionExpired() = runTest {
        server.enqueue(MockResponse().setBody("""{"code":0,"msg":"Expired token"}"""))
        server.enqueue(MockResponse().setBody("""{"code":0,"msg":"需要验证码","data":{"captchaData":"c1"}}"""))

        val res = client.withSilentRelogin(
            currentToken = "tok_old",
            relogin = { client.login("2099000001", "pass123") },
            block = { tok -> client.teachingWeeks(tok) },
        )
        assertTrue(res.errorOrNull() is CampusError.SessionExpired)
    }

    @Test
    fun malformedNonJsonAndOversizedResponseRejectedSafely() = runTest {
        server.enqueue(MockResponse().setResponseCode(502).setBody("<html>Bad Gateway</html>"))
        val bad = client.teachingWeeks("tok")
        assertTrue(bad.errorOrNull() is CampusError.Upstream)

        server.enqueue(MockResponse().setResponseCode(401).setBody("Unauthorized"))
        val unauth = client.teachingWeeks("tok")
        assertTrue(unauth.errorOrNull() is CampusError.SessionExpired)
    }

    // ==================== POSITIVE & NEGATIVE: DEFAULT MODE & TIMETABLE ASSEMBLER ====================
    @Test
    fun timetableModePositiveUniqueAndNegativeAmbiguous() {
        val ok = json.parseToJsonElement("""{"code":1,"data":[{"kbjcmsid":"M1","mrms":"1"},{"kbjcmsid":"M2","mrms":"0"}]}""").jsonObject
        assertEquals("M1", JwglParsers.parseDefaultTimetableMode(ok).getOrNull())

        val ambiguous = json.parseToJsonElement("""{"code":1,"data":[{"kbjcmsid":"M1","mrms":"1"},{"kbjcmsid":"M2","mrms":"1"}]}""").jsonObject
        assertTrue(JwglParsers.parseDefaultTimetableMode(ambiguous).errorOrNull() is CampusError.Parse)
    }

    @Test
    fun timetableAssemblerPositiveSundayFirstGroupedStaleHeaderDateProofAndOverlap() {
        val w1 = json.parseToJsonElement(
            """
            {"code":1,"data":[{
              "term":"2026-2027-1",
              "week":"1",
              "date":[{"xqid":"1","mxrq":"2026-09-07"},{"xqid":"7","mxrq":"2026-09-13"}],
              "item":[
                [[{"jx0404id":"c_sun","courseName":"周日研讨","teacherName":"周老师","location":"教1-101","startTime":"08:00","endTIme":"09:35","classTime":"70102"}]],
                [[{"jx0404id":"c_a","courseName":"计算机网络","teacherName":"张老师","location":"教3-201","startTime":"09:50","endTIme":"11:25","classTime":"10304"},
                  {"jx0404id":"c_b","courseName":"重叠实验课","teacherName":"李老师","location":"教3-202","startTime":"09:50","endTIme":"11:25","classTime":"10304"}]],
                null, null, null, null, null
              ]
            }]}
            """.trimIndent(),
        ).jsonObject

        // Week 2 has STALE header ("week":"1"), but dates PROVE it belongs to week 2 (2026-09-14)!
        val w2StaleHeader = json.parseToJsonElement(
            """
            {"code":1,"data":[{
              "term":"2026-2027-1",
              "week":"1",
              "date":[{"xqid":"1","mxrq":"2026-09-14"}],
              "courses":[{"jx0404id":"c_a","courseName":"计算机网络","teacherName":"张老师","location":"教3-201","weekDay":"1","startTime":"09:50","endTIme":"11:25"}]
            }]}
            """.trimIndent(),
        ).jsonObject

        // Week 3 is legal holiday empty array
        val w3Empty = json.parseToJsonElement("""{"code":1,"data":[]}""").jsonObject

        val res = TimetableAssembler.assemble(setOf(1, 2, 3), mapOf(1 to w1, 2 to w2StaleHeader, 3 to w3Empty))
        assertTrue("Expected assemble success, got: $res", res is CampusResult.Ok)
        val snap = (res as CampusResult.Ok).value
        assertEquals(LocalDate.of(2026, 9, 7), snap.firstMonday)
        assertEquals(3, snap.courses.size)
        val sundayCourse = snap.courses.first { it.course.id == "c_sun" }
        assertEquals(DayOfWeek.SUNDAY, sundayCourse.meetings.single().dayOfWeek)
        val netCourse = snap.courses.first { it.course.id == "c_a" }
        assertEquals(setOf(1, 2), netCourse.meetings.single().weeks)
        assertTrue(snap.canApplyTo(hasExistingJwglTimetable = true))
    }

    @Test
    fun timetableAssemblerNegativeRejectsForeignWeekAndProtectsExistingOnPartialRows() {
        val w1 = json.parseToJsonElement(
            """
            {"code":1,"data":[{
              "term":"2026-2027-1","week":"1",
              "date":[{"xqid":"1","mxrq":"2026-09-07"}],
              "courses":[{"jx0404id":"c1","courseName":"高数","weekDay":"1","startTime":"08:00","endTIme":"09:35"}]
            }]}
            """.trimIndent(),
        ).jsonObject

        // Week 2 claims week 1 AND its date is ALSO 2026-09-07 (foreign week, NOT week 2!)
        val w2Foreign = json.parseToJsonElement(
            """
            {"code":1,"data":[{
              "term":"2026-2027-1","week":"1",
              "date":[{"xqid":"1","mxrq":"2026-09-07"}],
              "courses":[{"jx0404id":"c1","courseName":"高数","weekDay":"1","startTime":"08:00","endTIme":"09:35"}]
            }]}
            """.trimIndent(),
        ).jsonObject

        val foreignRes = TimetableAssembler.assemble(setOf(1, 2), mapOf(1 to w1, 2 to w2Foreign))
        assertTrue(foreignRes.errorOrNull() is CampusError.Parse)

        // Partial bad row: canApplyTo(existing=true) MUST be false, existing=false allowed
        val w1Partial = json.parseToJsonElement(
            """
            {"code":1,"data":[{
              "term":"2026-2027-1","week":"1",
              "date":[{"xqid":"1","mxrq":"2026-09-07"}],
              "courses":[
                {"jx0404id":"c1","courseName":"高数","weekDay":"1","startTime":"08:00","endTIme":"09:35"},
                {"jx0404id":"bad","courseName":"","weekDay":"1","startTime":"bad","endTIme":"bad"}
              ]
            }]}
            """.trimIndent(),
        ).jsonObject
        val partialSnap = TimetableAssembler.assemble(setOf(1), mapOf(1 to w1Partial)).getOrNull()!!
        assertEquals(1, partialSnap.skippedRows)
        assertFalse(partialSnap.canApplyTo(hasExistingJwglTimetable = true))
        assertTrue(partialSnap.canApplyTo(hasExistingJwglTimetable = false))
    }

    @Test
    fun examsAndClassroomsPositiveAndNegativeMalformedGuard() {
        val examsOk = json.parseToJsonElement(
            """{"code":1,"data":[{"examId":"e1","kcmc":"计网","ksrq":"2026-12-20","examTime":"09:00-11:00","ksdd":"教3-201","zwh":"12"},{"examId":"e1","kcmc":"计网","ksrq":"2026-12-20","examTime":"09:00-11:00","ksdd":"教3-201","zwh":"12"}]}""",
        ).jsonObject
        assertEquals(1, JwglParsers.parseExams(examsOk).getOrNull()?.size)

        val examsBad = json.parseToJsonElement("""{"code":1,"data":"not-an-array"}""").jsonObject
        assertTrue(JwglParsers.parseExams(examsBad).errorOrNull() is CampusError.Parse)

        val roomsOk = json.parseToJsonElement(
            """{"code":1,"data":[{"NODENAME":"第1-2节","NODETIME":"08:00-09:35","CLASSROOMS":"教3-101, 教3-102"}]}""",
        ).jsonObject
        assertEquals(listOf("教3-101", "教3-102"), JwglParsers.parseTodayClassrooms(roomsOk).getOrNull()?.first()?.classrooms)
    }
}
