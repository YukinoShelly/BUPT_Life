package io.github.yukinoshelly.buptlife.core.campus.jwgl

import io.github.yukinoshelly.buptlife.core.common.CampusError
import io.github.yukinoshelly.buptlife.core.common.CampusResult
import io.github.yukinoshelly.buptlife.core.model.ClassroomSlot
import io.github.yukinoshelly.buptlife.core.model.Course
import io.github.yukinoshelly.buptlife.core.model.CourseWithMeetings
import io.github.yukinoshelly.buptlife.core.model.Exam
import io.github.yukinoshelly.buptlife.core.model.Grade
import io.github.yukinoshelly.buptlife.core.model.Meeting
import io.github.yukinoshelly.buptlife.core.model.Source
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters
import java.util.TreeSet

data class TimetableSnapshot(
    val termId: String,
    val firstMonday: LocalDate,
    val totalWeeks: Int,
    val courses: List<CourseWithMeetings>,
    val skippedRows: Int,
) {
    /** R8 protection: if partial/skipped rows exist, never overwrite a non-empty local timetable. */
    fun canApplyTo(hasExistingJwglTimetable: Boolean): Boolean =
        skippedRows == 0 || !hasExistingJwglTimetable
}

object JwglParsers {
    private val DATE_RE = Regex("""^(20\d{2})[-/.年](\d{1,2})[-/.月](\d{1,2})(?!\d)""")
    private val COMPACT_DATE_RE = Regex("""^(20\d{2})(\d{2})(\d{2})(?!\d)""")
    private val TIME_RE = Regex("""(\d{1,2}):(\d{2})(?::[0-5]\d)?""")
    private val COMPACT_TIME_RE = Regex("""^(\d{2})(\d{2})$""")
    private val WEEK_NUM_RE = Regex("""第?0*([1-9]\d?)(?:教学周|周)?""")
    private val CLASS_TIME_RE = Regex("""^([1-7])(\d{2})(\d{2})$""")

    fun parseTeachingWeeks(response: JsonObject): CampusResult<Set<Int>> {
        val data = JwglJson.array(response, "data")
            ?: return CampusResult.Err(CampusError.Parse("weeks", "缺少教学周数组"))
        val weeks = TreeSet<Int>()
        for (el in data) {
            val obj = el as? JsonObject ?: continue
            val raw = JwglJson.text(obj, "week", "weekNumber", "zc")
            val num = WEEK_NUM_RE.find(raw)?.groupValues?.get(1)?.toIntOrNull()
            if (num != null && num in 1..60) weeks.add(num)
        }
        return if (weeks.isEmpty()) {
            CampusResult.Err(CampusError.Parse("weeks", "教学周列表为空"))
        } else {
            CampusResult.Ok(weeks)
        }
    }

    fun parseDefaultTimetableMode(response: JsonObject): CampusResult<String> {
        val modes = JwglJson.array(response, "data")
            ?: return CampusResult.Err(CampusError.Parse("mode", "缺少课表时间模式列表"))
        var selected = ""
        for (el in modes) {
            val obj = el as? JsonObject ?: continue
            if (JwglJson.text(obj, "mrms") != "1") continue
            val id = JwglJson.text(obj, "kbjcmsid")
            if (id.isEmpty() || (selected.isNotEmpty() && selected != id)) {
                return CampusResult.Err(CampusError.Parse("mode", "默认课表时间模式存在歧义"))
            }
            selected = id
        }
        return CampusResult.Ok(selected)
    }

    fun parseDate(raw: String): LocalDate? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        DATE_RE.find(s)?.let { m ->
            return runCatching {
                LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
            }.getOrNull()
        }
        COMPACT_DATE_RE.find(s)?.let { m ->
            return runCatching {
                LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
            }.getOrNull()
        }
        return null
    }

    fun parseTime(raw: String): LocalTime? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        TIME_RE.find(s)?.let { m ->
            return runCatching { LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt()) }.getOrNull()
        }
        COMPACT_TIME_RE.matchEntire(s)?.let { m ->
            return runCatching { LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt()) }.getOrNull()
        }
        return null
    }

    fun parseDayOfWeek(raw: String): DayOfWeek? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        return when (s) {
            "1", "周一", "星期一", "一" -> DayOfWeek.MONDAY
            "2", "周二", "星期二", "二" -> DayOfWeek.TUESDAY
            "3", "周三", "星期三", "三" -> DayOfWeek.WEDNESDAY
            "4", "周四", "星期四", "四" -> DayOfWeek.THURSDAY
            "5", "周五", "星期五", "五" -> DayOfWeek.FRIDAY
            "6", "周六", "星期六", "六" -> DayOfWeek.SATURDAY
            "7", "0", "周日", "星期日", "星期天", "日" -> DayOfWeek.SUNDAY
            else -> null
        }
    }

    fun parseExams(response: JsonObject): CampusResult<List<Exam>> {
        val data = JwglJson.array(response, "data")
            ?: return CampusResult.Err(CampusError.Parse("exams", "考试数据不是数组"))
        val dedup = LinkedHashMap<String, Exam>()
        for (el in data) {
            val obj = el as? JsonObject ?: return CampusResult.Err(CampusError.Parse("exams", "考试记录格式损坏"))
            val courseName = JwglJson.text(obj, "courseName", "examName", "examTitle", "kcmc", "ksmc")
            if (courseName.isEmpty()) continue
            val date = parseDate(JwglJson.text(obj, "examDate", "ksrq", "date", "examDay"))
            val timeRange = JwglJson.text(obj, "examTime", "examinationTime", "kssj", "time", "timeRange")
            var start = parseTime(JwglJson.text(obj, "startTime", "examBeginTime", "examStartTime", "kssjk", "kssjks"))
            var end = parseTime(JwglJson.text(obj, "endTime", "examEndTime", "jssj", "kssjjs"))
            if (start == null && timeRange.contains("-")) {
                val parts = timeRange.split("-")
                if (parts.size >= 2) {
                    start = parseTime(parts[0])
                    end = parseTime(parts[1])
                }
            }
            val location = JwglJson.text(obj, "examPlace", "examLocation", "examRoom", "classroomName", "ksdd", "jsmc", "location")
            val seat = JwglJson.text(obj, "seatNumber", "seatNo", "seat", "zwh", "kszwh")
            val type = JwglJson.text(obj, "examType", "type", "kslx").ifEmpty { "考试" }
            val explicitId = JwglJson.text(obj, "examId", "arrangementId", "examArrangeId", "ksapId", "ksapid")
            val key = explicitId.ifEmpty { sha256Short("$courseName|${date ?: ""}|${start ?: ""}") }
            dedup[key] = Exam(key, courseName, date, start, end, location, seat, type)
        }
        return CampusResult.Ok(dedup.values.toList())
    }

    fun parseGrades(termId: String, response: JsonObject): CampusResult<List<Grade>> {
        val dataEl = response["data"]
        val list = when (dataEl) {
            is JsonArray -> dataEl
            is JsonObject -> JwglJson.array(dataEl, "list", "scores", "grades", "records") ?: JsonArray(emptyList())
            else -> return CampusResult.Err(CampusError.Parse("grades", "成绩数据结构非法"))
        }
        val grades = mutableListOf<Grade>()
        for (el in list) {
            val obj = el as? JsonObject ?: continue
            val name = JwglJson.text(obj, "courseName", "kcmc", "name")
            if (name.isEmpty()) continue
            val code = JwglJson.text(obj, "courseCode", "kch", "code")
            val scoreStr = JwglJson.text(obj, "score", "grade", "finalScore", "cj", "zcj")
            val credit = JwglJson.text(obj, "credit", "credits", "xf").toBigDecimalOrNull() ?: BigDecimal.ZERO
            val gpa = JwglJson.text(obj, "gpa", "GPA", "jd", "termGPA").toBigDecimalOrNull()
            val courseType = JwglJson.text(obj, "courseType", "kcxz", "type").ifEmpty { "课程" }
            grades += Grade(
                id = "${termId}_${code.ifEmpty { name }}",
                termId = termId,
                courseCode = code,
                courseName = name,
                credit = credit,
                score = scoreStr,
                numericScore = scoreStr.toBigDecimalOrNull(),
                gpa = gpa,
                courseType = courseType,
            )
        }
        return CampusResult.Ok(grades)
    }

    fun parseTodayClassrooms(response: JsonObject): CampusResult<List<ClassroomSlot>> {
        val data = JwglJson.array(response, "data")
            ?: return CampusResult.Err(CampusError.Parse("classrooms", "缺少空教室数组"))
        val slots = mutableListOf<ClassroomSlot>()
        for (el in data) {
            val obj = el as? JsonObject ?: continue
            val nodeName = JwglJson.text(obj, "NODENAME", "nodeName")
            val nodeTime = JwglJson.text(obj, "NODETIME", "nodeTime")
            val parts = nodeTime.split("-", "–", "~")
            val start = parts.getOrNull(0)?.let(::parseTime) ?: LocalTime.of(8, 0)
            val end = parts.getOrNull(1)?.let(::parseTime) ?: start.plusMinutes(95)
            val roomsEl = obj["CLASSROOMS"] ?: obj["classrooms"]
            val rooms = when (roomsEl) {
                is JsonArray -> roomsEl.mapNotNull { (it as? JsonPrimitive)?.content?.trim()?.takeIf(String::isNotEmpty) }
                is JsonPrimitive -> roomsEl.content.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                else -> emptyList()
            }
            if (nodeName.isNotEmpty()) {
                slots += ClassroomSlot(nodeName, start, end, rooms)
            }
        }
        return CampusResult.Ok(slots.sortedBy { it.startTime })
    }

    internal fun parseClassTime(raw: String): Triple<DayOfWeek, Int, Int>? {
        val m = CLASS_TIME_RE.matchEntire(raw.trim()) ?: return null
        val day = DayOfWeek.of(m.groupValues[1].toInt())
        val startSec = m.groupValues[2].toInt()
        val endSec = m.groupValues[3].toInt()
        if (startSec < 1 || endSec < startSec) return null
        return Triple(day, startSec, endSec)
    }

    private fun sha256Short(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.take(8).joinToString("") { "%02x".format(it) }
    }
}

/**
 * Multi-week defensive timetable assembler:
 * - Supports both `courses[]` list format and Sunday-first 7-bucket `item[0..6]` grouped format
 * - Verifies stale header week labels against concrete date evidence; rejects foreign week/term pages
 * - Preserves overlapping courses in the same time slot and enforces `canApply` protection on partial rows
 */
object TimetableAssembler {
    private data class MeetingKey(
        val courseId: String,
        val name: String,
        val teacher: String,
        val location: String,
        val day: DayOfWeek,
        val startTime: LocalTime,
        val endTime: LocalTime,
    )

    private data class MeetingAcc(
        val weeks: TreeSet<Int> = TreeSet(),
        var startSection: Int? = null,
        var endSection: Int? = null,
    )

    private data class RawRow(val obj: JsonObject?, val bucketDay: DayOfWeek?)

    private data class WeekPage(
        val requestedWeek: Int,
        val payload: JsonObject,
        val headerWeek: Int?,
        val dateMap: Map<DayOfWeek, LocalDate>,
        val rows: List<RawRow>,
    )

    fun assemble(
        weeks: Set<Int>,
        weekPayloads: Map<Int, JsonObject>,
    ): CampusResult<TimetableSnapshot> {
        if (weeks.isEmpty() || weeks.min() < 1 || weeks.max() > 60) {
            return CampusResult.Err(CampusError.Parse("weeks", "无效的教学周范围"))
        }

        val verifiedPages = mutableListOf<WeekPage>()
        val unverifiedPages = mutableListOf<WeekPage>()
        var termId = ""
        var firstMonday: LocalDate? = null

        for (w in weeks.sorted()) {
            val resp = weekPayloads[w]
                ?: return CampusResult.Err(CampusError.Parse("week-$w", "缺少第 $w 周课表响应"))
            val dataArr = JwglJson.array(resp, "data")
                ?: return CampusResult.Err(CampusError.Parse("week-$w", "缺少 data 数组"))
            if (dataArr.isEmpty()) continue // Legal holiday/empty week

            val weekly = dataArr[0] as? JsonObject
                ?: return CampusResult.Err(CampusError.Parse("week-$w", "周课表结构非法"))

            val pageTerm = JwglJson.text(weekly, "term", "semester", "semesterId", "xnxq", "xnxq01id")
            if (termId.isNotEmpty() && pageTerm.isNotEmpty() && termId != pageTerm) {
                return CampusResult.Err(CampusError.Parse("term-changed", "第 $w 周返回了不同学期 $pageTerm"))
            }
            if (pageTerm.isNotEmpty()) termId = pageTerm

            val headerRaw = JwglJson.text(weekly, "week", "weekNumber", "zc", "nowWeek")
            val headerWeek = Regex("""\d+""").find(headerRaw)?.value?.toIntOrNull()

            val dateMap = mutableMapOf<DayOfWeek, LocalDate>()
            JwglJson.array(weekly, "date")?.forEach { el ->
                val dObj = el as? JsonObject ?: return@forEach
                val dow = JwglParsers.parseDayOfWeek(JwglJson.text(dObj, "xqid", "weekDay"))
                val date = JwglParsers.parseDate(JwglJson.text(dObj, "mxrq", "date", "calendarDate"))
                if (dow != null && date != null) dateMap[dow] = date
            }

            val rows = extractRows(weekly)
                ?: return CampusResult.Err(CampusError.Parse("course-list", "第 $w 周缺少 courses/item 列表"))

            val page = WeekPage(w, weekly, headerWeek, dateMap, rows)
            if (headerWeek == null || headerWeek == w) {
                verifiedPages += page
                val anchored = anchorMonday(dateMap, w)
                if (anchored != null) {
                    if (firstMonday != null && firstMonday != anchored) {
                        return CampusResult.Err(CampusError.Parse("date-conflict", "第 $w 周日期与已锚定学期起始日冲突"))
                    }
                    firstMonday = anchored
                }
            } else {
                unverifiedPages += page
            }
        }

        // Verify mismatched-header pages using concrete dates (handles stale header labels safely)
        for (page in unverifiedPages) {
            val expectedMonday = firstMonday?.plusWeeks((page.requestedWeek - 1).toLong())
            if (expectedMonday != null && page.dateMap.isNotEmpty()) {
                val expectedEnd = expectedMonday.plusDays(6)
                val allInRequestedWeek = page.dateMap.values.all { !it.isBefore(expectedMonday) && !it.isAfter(expectedEnd) }
                if (allInRequestedWeek) {
                    verifiedPages += page
                    continue
                }
            }
            return CampusResult.Err(
                CampusError.Parse(
                    "week-mismatch",
                    "请求第 ${page.requestedWeek} 周但返回第 ${page.headerWeek} 周且无有效日期自证",
                ),
            )
        }

        val meetings = LinkedHashMap<MeetingKey, MeetingAcc>()
        var skippedRows = 0

        for (page in verifiedPages) {
            var validInPage = 0
            for (rawRow in page.rows) {
                val obj = rawRow.obj
                if (obj == null) {
                    skippedRows++
                    continue
                }
                val name = JwglJson.text(obj, "courseName", "kcmc", "name")
                val classTime = JwglParsers.parseClassTime(JwglJson.text(obj, "classTime"))
                val day = classTime?.first
                    ?: JwglParsers.parseDayOfWeek(JwglJson.text(obj, "weekDay", "xqid", "weekday"))
                    ?: rawRow.bucketDay
                val startTime = JwglParsers.parseTime(JwglJson.text(obj, "startTime", "kssj"))
                val endTime = JwglParsers.parseTime(JwglJson.text(obj, "endTIme", "endTime", "jssj"))
                if (name.isEmpty() || day == null || startTime == null || endTime == null || !endTime.isAfter(startTime)) {
                    skippedRows++
                    continue
                }
                val startSec = classTime?.second ?: JwglJson.text(obj, "startSection", "ksjc").toIntOrNull()
                val endSec = classTime?.third ?: JwglJson.text(obj, "endSection", "jsjc").toIntOrNull()
                val courseId = JwglJson.text(obj, "jx0404id", "jx0408id").ifEmpty { "jwgl-${name.hashCode()}" }
                val teacher = JwglJson.text(obj, "teacherName", "teacher")
                val location = JwglJson.text(obj, "location", "classroomName", "jsmc")
                val key = MeetingKey(courseId, name, teacher, location, day, startTime, endTime)
                val acc = meetings.computeIfAbsent(key) { MeetingAcc() }
                acc.weeks.add(page.requestedWeek)
                if (startSec != null && acc.startSection == null) acc.startSection = startSec
                if (endSec != null && acc.endSection == null) acc.endSection = endSec
                validInPage++
            }
            if (page.rows.isNotEmpty() && validInPage == 0) {
                return CampusResult.Err(CampusError.Parse("course-row", "第 ${page.requestedWeek} 周全部课程记录无效"))
            }
        }

        if (meetings.isEmpty()) {
            return CampusResult.Err(CampusError.Parse("no-courses", "未解析到任何有效课程"))
        }

        val groupedCourses = meetings.entries.groupBy { it.key.courseId }.map { (courseId, entries) ->
            val first = entries.first().key
            val course = Course(courseId, first.name, first.teacher, Source.JWGL)
            val mList = entries.mapIndexed { idx, (k, acc) ->
                val sSec = acc.startSection ?: 1
                val eSec = acc.endSection ?: (sSec + 1)
                Meeting(
                    id = "${courseId}_$idx",
                    courseId = courseId,
                    dayOfWeek = k.day,
                    startSection = sSec,
                    endSection = eSec,
                    startTime = k.startTime,
                    endTime = k.endTime,
                    weeks = acc.weeks.toSet(),
                    location = k.location,
                )
            }
            CourseWithMeetings(course, mList)
        }

        return CampusResult.Ok(
            TimetableSnapshot(
                termId = termId.ifEmpty { "jwgl-current" },
                firstMonday = firstMonday ?: LocalDate.of(2026, 9, 7),
                totalWeeks = weeks.max(),
                courses = groupedCourses,
                skippedRows = skippedRows,
            ),
        )
    }

    private fun extractRows(weekly: JsonObject): List<RawRow>? {
        val list = JwglJson.array(weekly, "courses", "courseList")
        if (list != null) {
            return list.map { RawRow(it as? JsonObject, null) }
        }
        val grouped = JwglJson.array(weekly, "item") ?: return null
        val rows = mutableListOf<RawRow>()
        // Official JWGL grouped format: index 0 = Sunday, 1..6 = Monday..Saturday
        grouped.forEachIndexed { dayIndex, dayBucket ->
            val dayOfWeek = if (dayIndex == 0) DayOfWeek.SUNDAY else DayOfWeek.of(dayIndex.coerceIn(1, 6))
            val slots = dayBucket as? JsonArray ?: return@forEachIndexed
            for (slot in slots) {
                when (slot) {
                    is JsonArray -> slot.forEach { entry ->
                        if (entry is JsonObject) rows += RawRow(entry, dayOfWeek)
                    }
                    is JsonObject -> rows += RawRow(slot, dayOfWeek)
                    else -> Unit // null slots are legal empty timetable cells
                }
            }
        }
        return rows
    }

    private fun anchorMonday(dateMap: Map<DayOfWeek, LocalDate>, week: Int): LocalDate? {
        val sample = dateMap.values.firstOrNull() ?: return null
        val thisMonday = sample.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return thisMonday.minusWeeks((week - 1).toLong())
    }
}
