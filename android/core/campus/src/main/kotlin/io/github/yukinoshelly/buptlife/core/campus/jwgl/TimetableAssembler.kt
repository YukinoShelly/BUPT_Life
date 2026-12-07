package io.github.yukinoshelly.buptlife.core.campus.jwgl

import io.github.yukinoshelly.buptlife.core.common.CampusError
import io.github.yukinoshelly.buptlife.core.common.CampusResult
import io.github.yukinoshelly.buptlife.core.model.BuptBellSchedule
import io.github.yukinoshelly.buptlife.core.model.ClassroomSlot
import io.github.yukinoshelly.buptlife.core.model.Course
import io.github.yukinoshelly.buptlife.core.model.CourseWithMeetings
import io.github.yukinoshelly.buptlife.core.model.Exam
import io.github.yukinoshelly.buptlife.core.model.Grade
import io.github.yukinoshelly.buptlife.core.model.Meeting
import io.github.yukinoshelly.buptlife.core.model.Source
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal
import java.security.MessageDigest
import java.text.Normalizer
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
    private val WEEK_NUM_RE = Regex("""^第?0*([1-9]\d?)(?:教学周|周)?$""")
    // Supports 1-, 2-, 3-, 4-section classTime codes (e.g. "101", "10102", "1060708", "1091011")
    private val CLASS_TIME_RE = Regex("""^([1-7])((?:\d{2})+)$""")

    internal fun normalize(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFKC).trim()

    fun parseTeachingWeeks(response: JsonObject): CampusResult<Set<Int>> {
        val data = JwglJson.array(response, "data")
            ?: return CampusResult.Err(CampusError.Parse("weeks", "缺少教学周数组"))
        val weeks = TreeSet<Int>()
        for (el in data) {
            val obj = el as? JsonObject ?: continue
            val raw = normalize(JwglJson.text(obj, "week", "weekNumber", "zc")).replace(Regex("""\s+"""), "")
            val num = WEEK_NUM_RE.matchEntire(raw)?.groupValues?.get(1)?.toIntOrNull()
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
        val s = normalize(raw)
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
        val s = normalize(raw)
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
        val s = normalize(raw).replaceFirst(Regex("""^0+(?=\d+$)"""), "")
        if (s.isEmpty()) return null
        return when (s) {
            "1", "周一", "星期一", "礼拜一", "一" -> DayOfWeek.MONDAY
            "2", "周二", "星期二", "礼拜二", "二" -> DayOfWeek.TUESDAY
            "3", "周三", "星期三", "礼拜三", "三" -> DayOfWeek.WEDNESDAY
            "4", "周四", "星期四", "礼拜四", "四" -> DayOfWeek.THURSDAY
            "5", "周五", "星期五", "礼拜五", "五" -> DayOfWeek.FRIDAY
            "6", "周六", "星期六", "礼拜六", "六" -> DayOfWeek.SATURDAY
            "7", "0", "周日", "周天", "星期日", "星期天", "礼拜日", "礼拜天", "日", "天" -> DayOfWeek.SUNDAY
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
            val timeRange = normalize(JwglJson.text(obj, "examTime", "examinationTime", "kssj", "time", "timeRange"))
            var start = parseTime(JwglJson.text(obj, "startTime", "examBeginTime", "examStartTime", "kssjk", "kssjks"))
            var end = parseTime(JwglJson.text(obj, "endTime", "examEndTime", "jssj", "kssjjs"))
            if (start == null && (timeRange.contains("-") || timeRange.contains("~") || timeRange.contains("–"))) {
                val parts = timeRange.split("-", "~", "–", "—")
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
            val nodeTime = normalize(JwglJson.text(obj, "NODETIME", "nodeTime"))
            val parts = nodeTime.split("-", "–", "~")
            val start = parts.getOrNull(0)?.let(::parseTime) ?: LocalTime.of(8, 0)
            val end = parts.getOrNull(1)?.let(::parseTime) ?: start.plusMinutes(95)
            val roomsEl = obj["CLASSROOMS"] ?: obj["classrooms"]
            val rooms = when (roomsEl) {
                is JsonArray -> roomsEl.mapNotNull { (it as? JsonPrimitive)?.content?.trim()?.takeIf(String::isNotEmpty) }.distinct()
                is JsonPrimitive -> roomsEl.content.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                else -> emptyList()
            }
            if (nodeName.isNotEmpty()) {
                slots += ClassroomSlot(nodeName, start, end, rooms)
            }
        }
        return CampusResult.Ok(slots.sortedBy { it.startTime })
    }

    internal fun parseClassTime(raw: String): Triple<DayOfWeek, Int, Int>? {
        val norm = normalize(raw)
        val m = CLASS_TIME_RE.matchEntire(norm) ?: return null
        val day = DayOfWeek.of(m.groupValues[1].toInt())
        val sections = m.groupValues[2].chunked(2).mapNotNull { it.toIntOrNull() }
        if (sections.isEmpty()) return null
        val startSec = sections.first()
        val endSec = sections.last()
        if (startSec < 1 || endSec < startSec || endSec > 20) return null
        return Triple(day, startSec, endSec)
    }

    private fun sha256Short(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.take(8).joinToString("") { "%02x".format(it) }
    }
}

/**
 * Multi-week defensive timetable assembler (aligned with v1.3.3 `PersonalTimetable.java`):
 * - Strict per-week isolation: each requested week's meetings are anchored to that week only
 * - Supports NFKC fullwidth normalization (`第１－２周（单）`, `1-16(周)`, `08:00`)
 * - Supports both flat `courses[]`/`item[]` lists and Sunday-first 7-bucket `item[0..6]` grouped slots
 * - Uses `TermCalendar` + `CalendarDay` to prevent foreign-week date pollution and resolve non-ISO `xqid`/`weekDay`
 * - Preserves genuinely overlapping courses in the same week & slot, and enforces R8 protection on partial rows
 */
object TimetableAssembler {
    private val WEEK_NUMBER_RE = Regex("""^第?0*([1-9]\d?)(?:教学周|周)?$""")
    // Matches "1-16", "第1-16周", "1-16(周)", "1-16(全周)", "1-8(单)", "1-8(单周)", "1-8单周", "3周"
    private val WEEK_RANGE_RE = Regex(
        """^第?(\d{1,2})(?:周?[-–—−~至]第?(\d{1,2}))?周?(?:\((?:([单双])周?|全?周)\)|([单双])周?)?$""",
    )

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

    private data class RawRow(val obj: JsonObject?, val bucketDay: Int)

    private data class PendingMeeting(
        val obj: JsonObject,
        val title: String,
        val weekdayKey: String,
        val classTime: Triple<DayOfWeek, Int, Int>?,
        val startTime: LocalTime,
        val endTime: LocalTime,
        val week: Int,
    )

    private class CalendarDay(row: JsonObject, val date: LocalDate) {
        val key: String = dayKey(JwglJson.text(row, "xqid", "weekDay", "weekday"))
        val week: Int
        val untagged: Boolean
        val allMarker: Boolean

        init {
            val label = JwglParsers.normalize(JwglJson.text(row, "zc", "week", "weekNumber"))
            week = weekNumber(label)
            untagged = isPlaceholder(label)
            allMarker = label.equals("all", ignoreCase = true)
        }
    }

    private class WeekPage(
        val payload: JsonObject,
        courseList: JsonArray,
        val week: Int,
        officialList: Boolean,
    ) {
        val rows = mutableListOf<RawRow>()
        val reportedWeek: String = JwglJson.text(payload, "week", "weekNumber", "zc", "nowWeek")
        val dates = mutableListOf<CalendarDay>()
        val foreignCalendarWeeks = HashSet<LocalDate>()

        init {
            for (i in 0 until courseList.size) {
                val el = courseList[i]
                val bucket = if (officialList) el as? JsonArray else null
                if (bucket == null) {
                    if (!officialList || el !is JsonNull) {
                        rows += RawRow(el as? JsonObject, 0)
                    }
                    continue
                }
                // Official student `item[0..6]` stores Sunday at index 0, Monday..Saturday at 1..6
                val bucketDay = if (courseList.size == 7) (if (i == 0) 7 else i) else 0
                for (j in 0 until bucket.size) {
                    val slotEl = bucket[j]
                    val slot = slotEl as? JsonArray
                    if (slot == null) {
                        if (slotEl !is JsonNull) {
                            rows += RawRow(slotEl as? JsonObject, bucketDay)
                        }
                        continue
                    }
                    // A period slot can contain several genuinely overlapping courses in the same week
                    for (k in 0 until slot.size) {
                        val entryEl = slot[k]
                        if (entryEl !is JsonNull) {
                            // Deeper nested arrays become null -> counted as skippedRows rather than silently imported
                            rows += RawRow(entryEl as? JsonObject, bucketDay)
                        }
                    }
                }
            }

            JwglJson.array(payload, "date", "dates", "days")?.forEach { el ->
                val row = el as? JsonObject ?: return@forEach
                val date = JwglParsers.parseDate(JwglJson.text(row, "mxrq", "date", "calendarDate")) ?: return@forEach
                val day = CalendarDay(row, date)
                dates += day
                if (day.week > 0 && day.week != week) {
                    foreignCalendarWeeks += mondayOfDate(date)
                }
            }
        }

        fun headerMatches(): Boolean = weekNumber(reportedWeek) == week
        fun headerMissing(): Boolean = isPlaceholder(JwglParsers.normalize(reportedWeek))
        fun hasRequestedDateTag(): Boolean = dates.any { it.week == week }
        fun belongsToForeignCalendar(day: CalendarDay): Boolean = mondayOfDate(day.date) in foreignCalendarWeeks

        fun hasKnownWeekDates(monday: LocalDate?): Boolean {
            if (monday == null) return false
            var matches = false
            for (d in dates) {
                val within = fallsWithinWeek(d.date, monday)
                if (d.untagged && !within) return false
                if (within && (d.untagged || d.allMarker)) matches = true
            }
            return matches
        }

        fun hasDatedCourseIn(monday: LocalDate?): Boolean {
            if (monday == null) return false
            return rows.any { raw ->
                val obj = raw.obj ?: return@any false
                val date = JwglParsers.parseDate(JwglJson.text(obj, "mxrq", "date", "calendarDate"))
                fallsWithinWeek(date, monday)
            }
        }
    }

    private class TermCalendar {
        val observedDays = HashMap<String, Int>()
        var firstMonday: LocalDate? = null
        var hasNumericWeekday = false
        var isoWeekdayCodes = true

        fun readDates(page: WeekPage): CampusResult<Map<String, LocalDate>> {
            val result = HashMap<String, LocalDate>()
            val hasRequestedTag = page.hasRequestedDateTag()
            val anchorFromUntagged = !hasRequestedTag && (page.headerMatches() || page.headerMissing())
            var accepted = false

            for (day in page.dates) {
                if (day.week == page.week || (anchorFromUntagged && day.untagged && !page.belongsToForeignCalendar(day))) {
                    anchor(day.date, page.week).let { if (it is CampusResult.Err) return it }
                    index(day, page.week, result).let { if (it is CampusResult.Err) return it }
                    accepted = true
                }
            }
            val monday = mondayOf(page.week)
            for (day in page.dates) {
                if ((day.allMarker || (!anchorFromUntagged && day.untagged)) &&
                    fallsWithinWeek(day.date, monday) &&
                    (hasRequestedTag || !page.belongsToForeignCalendar(day))
                ) {
                    index(day, page.week, result).let { if (it is CampusResult.Err) return it }
                    accepted = true
                }
            }
            if (!accepted && page.foreignCalendarWeeks.isNotEmpty()) {
                val code = if (page.headerMissing() && monday == null) "anchor-missing" else "week-mismatch"
                return CampusResult.Err(CampusError.Parse(code, "第 ${page.week} 周返回的日期属于其他周次"))
            }
            return CampusResult.Ok(result)
        }

        private fun index(day: CalendarDay, week: Int, result: MutableMap<String, LocalDate>): CampusResult<Unit> {
            if (day.key.isEmpty()) return CampusResult.Ok(Unit)
            val prev = result.put(day.key, day.date)
            if (prev != null && prev != day.date) {
                return CampusResult.Err(CampusError.Parse("date-conflict", "第 $week 周星期映射存在日期冲突"))
            }
            val weekday = day.date.dayOfWeek.value
            observedDays.merge(day.key, weekday) { first, next -> if (first == next) first else 0 }
            if (day.key.matches(Regex("""\d+"""))) {
                hasNumericWeekday = true
                isoWeekdayCodes = isoWeekdayCodes && (day.key == weekday.toString())
            }
            return CampusResult.Ok(Unit)
        }

        fun mondayOf(week: Int): LocalDate? = firstMonday?.plusWeeks((week - 1).toLong())

        fun anchor(day: LocalDate, week: Int): CampusResult<Unit> {
            val candidate = mondayOfDate(day).minusWeeks((week - 1).toLong())
            if (firstMonday != null && firstMonday != candidate) {
                return CampusResult.Err(CampusError.Parse("date-conflict", "第 $week 周日期与已锚定学期起始日冲突"))
            }
            firstMonday = candidate
            return CampusResult.Ok(Unit)
        }

        fun dayOfWeek(key: String): DayOfWeek? {
            val observed = observedDays[key]
            if (observed != null) {
                return if (observed in 1..7) DayOfWeek.of(observed) else null
            }
            if (key.matches(Regex("""周[1-7]"""))) {
                return DayOfWeek.of(key[1] - '0')
            }
            if (hasNumericWeekday && isoWeekdayCodes && key.matches(Regex("""[1-7]"""))) {
                return DayOfWeek.of(key[0] - '0')
            }
            if (!hasNumericWeekday && key.matches(Regex("""[1-7]"""))) {
                return DayOfWeek.of(key[0] - '0')
            }
            return null
        }
    }

    fun assemble(
        weeks: Set<Int>,
        weekPayloads: Map<Int, JsonObject>,
    ): CampusResult<TimetableSnapshot> {
        if (weeks.isEmpty() || weeks.min() < 1 || weeks.max() > 60) {
            return CampusResult.Err(CampusError.Parse("weeks", "无效的教学周范围"))
        }

        val calendar = TermCalendar()
        val meetings = LinkedHashMap<MeetingKey, MeetingAcc>()
        val pending = mutableListOf<PendingMeeting>()
        val unverifiedPages = mutableListOf<WeekPage>()
        var termId = ""
        var skippedRows = 0
        var firstIssue: CampusError.Parse? = null

        fun recordIssue(code: String, message: String) {
            skippedRows++
            if (firstIssue == null) firstIssue = CampusError.Parse(code, message)
        }

        fun addMeeting(
            obj: JsonObject,
            title: String,
            day: DayOfWeek,
            classTime: Triple<DayOfWeek, Int, Int>?,
            startTime: LocalTime,
            endTime: LocalTime,
            week: Int,
        ) {
            val startSec = classTime?.second ?: JwglJson.text(obj, "startSection", "ksjc").toIntOrNull()
            val endSec = classTime?.third ?: JwglJson.text(obj, "endSection", "jsjc").toIntOrNull()
            val courseId = JwglJson.text(obj, "jx0404id", "jx0408id").ifEmpty { "jwgl-${title.hashCode()}" }
            val teacher = JwglJson.text(obj, "teacherName", "teacher")
            val location = JwglJson.text(obj, "location", "classroomName", "jsmc")
            val key = MeetingKey(courseId, title, teacher, location, day, startTime, endTime)
            val acc = meetings.computeIfAbsent(key) { MeetingAcc() }
            acc.weeks.add(week)
            if (startSec != null && acc.startSection == null) acc.startSection = startSec
            if (endSec != null && acc.endSection == null) acc.endSection = endSec
        }

        fun importWeek(page: WeekPage, inferMissingDates: Boolean): CampusResult<Unit> {
            val pageTerm = JwglJson.text(page.payload, "term", "semester", "semesterId", "xnxq", "xnxq01id")
            if (termId.isNotEmpty() && pageTerm.isNotEmpty() && termId != pageTerm) {
                return CampusResult.Err(CampusError.Parse("term-changed", "第 ${page.week} 周返回了不同学期 $pageTerm"))
            }
            if (pageTerm.isNotEmpty()) termId = pageTerm

            val dates = if (inferMissingDates) {
                when (val r = calendar.readDates(page)) {
                    is CampusResult.Ok -> r.value
                    is CampusResult.Err -> return r
                }
            } else {
                emptyMap()
            }

            for (rawRow in page.rows) {
                val obj = rawRow.obj
                if (obj == null) {
                    recordIssue("course-row", "第 ${page.week} 周存在格式损坏的课程记录")
                    continue
                }
                val title = JwglJson.text(obj, "courseName", "kcmc", "name")
                val weekday = dayKey(JwglJson.text(obj, "weekDay", "xqid", "weekday"))
                val dateLabel = JwglJson.text(obj, "mxrq", "date", "calendarDate")
                val startLabel = JwglJson.text(obj, "startTime", "kssj")
                val endLabel = JwglJson.text(obj, "endTIme", "endTime", "jssj")
                // Undated & untimed items (e.g. online/thesis placeholders) have no calendar slot
                if (title.isNotEmpty() && weekday.isEmpty() && isPlaceholder(dateLabel) &&
                    isPlaceholder(startLabel) && isPlaceholder(endLabel)
                ) {
                    continue
                }
                val matchRes = matchesRequestedWeek(obj, page.week)
                when (matchRes) {
                    is WeekMatch.No -> continue
                    is WeekMatch.Malformed -> {
                        recordIssue("course-week", "第 ${page.week} 周课程「$title」的上课周次无法识别")
                        continue
                    }
                    is WeekMatch.Yes -> Unit
                }
                if (title.isEmpty()) {
                    recordIssue("course-row", "第 ${page.week} 周存在缺少名称的课程记录")
                    continue
                }
                val startTime = JwglParsers.parseTime(startLabel)
                val endTime = JwglParsers.parseTime(endLabel)
                if (startTime == null || endTime == null || !endTime.isAfter(startTime)) {
                    recordIssue("course-time", "第 ${page.week} 周课程「$title」缺少有效上下课时间")
                    continue
                }
                val explicitDate = JwglParsers.parseDate(dateLabel)
                if (explicitDate == null && !isPlaceholder(dateLabel)) {
                    recordIssue("course-date", "第 ${page.week} 周课程「$title」日期格式无效")
                    continue
                }
                val classTime = JwglParsers.parseClassTime(JwglJson.text(obj, "classTime"))
                val resolvedDate = explicitDate ?: dates[weekday]
                if (resolvedDate != null) {
                    calendar.anchor(resolvedDate, page.week).let { if (it is CampusResult.Err) return it }
                    addMeeting(obj, title, resolvedDate.dayOfWeek, classTime, startTime, endTime, page.week)
                } else {
                    val fallbackKey = when {
                        rawRow.bucketDay in 1..7 -> "周${rawRow.bucketDay}"
                        weekday.isNotEmpty() -> weekday
                        classTime != null -> "周${classTime.first.value}"
                        else -> ""
                    }
                    if (inferMissingDates && fallbackKey.isNotEmpty()) {
                        pending += PendingMeeting(obj, title, fallbackKey, classTime, startTime, endTime, page.week)
                    } else {
                        recordIssue("course-date", "第 ${page.week} 周课程「$title」缺少有效日期或星期")
                    }
                }
            }
            return CampusResult.Ok(Unit)
        }

        // Phase 1: Parse each week's payload; immediately import header-matching weeks
        for (w in weeks.sorted()) {
            val resp = weekPayloads[w]
                ?: return CampusResult.Err(CampusError.Parse("week-$w", "缺少第 $w 周课表响应"))
            val dataEl = resp["data"]
            val weekly: JsonObject = when (dataEl) {
                is JsonObject -> dataEl
                is JsonArray -> {
                    if (dataEl.isEmpty()) continue // Legal holiday / empty week
                    dataEl[0] as? JsonObject
                        ?: return CampusResult.Err(CampusError.Parse("week-$w", "周课表结构非法"))
                }
                else -> return CampusResult.Err(CampusError.Parse("week-$w", "缺少 data 数据"))
            }
            val coursesArr = JwglJson.array(weekly, "courses", "courseList")
            val officialList = coursesArr == null
            val list = coursesArr ?: JwglJson.array(weekly, "item")
                ?: return CampusResult.Err(CampusError.Parse("course-list", "第 $w 周缺少 courses/item 列表"))

            val page = WeekPage(weekly, list, w, officialList)
            if (page.headerMatches()) {
                importWeek(page, inferMissingDates = true).let { if (it is CampusResult.Err) return it }
            } else {
                unverifiedPages += page
            }
        }

        // Phase 2: Verify header-mismatched pages in v1.3.3 priority order:
        // (a) explicit request-week date tag -> (b) missing header -> (c) anchored week date proof
        for (page in unverifiedPages) {
            if (page.hasRequestedDateTag()) {
                importWeek(page, inferMissingDates = true).let { if (it is CampusResult.Err) return it }
            }
        }
        for (page in unverifiedPages) {
            if (!page.hasRequestedDateTag() && page.headerMissing()) {
                importWeek(page, inferMissingDates = true).let { if (it is CampusResult.Err) return it }
            }
        }
        for (page in unverifiedPages) {
            if (page.hasRequestedDateTag() || page.headerMissing()) continue
            val monday = calendar.mondayOf(page.week)
            when {
                page.hasKnownWeekDates(monday) ->
                    importWeek(page, inferMissingDates = true).let { if (it is CampusResult.Err) return it }
                page.hasDatedCourseIn(monday) ->
                    importWeek(page, inferMissingDates = false).let { if (it is CampusResult.Err) return it }
                else ->
                    return CampusResult.Err(
                        CampusError.Parse(
                            "week-mismatch",
                            "请求第 ${page.week} 周但返回第 ${page.reportedWeek} 周且无有效日期自证",
                        ),
                    )
            }
        }

        // Phase 3: Resolve pending rows using observed TermCalendar dayKey mapping
        if (calendar.firstMonday == null && pending.isNotEmpty()) {
            return CampusResult.Err(CampusError.Parse("anchor-missing", "第 ${pending.first().week} 周缺少可用于校准学期的日期"))
        }
        for (entry in pending) {
            val day = calendar.dayOfWeek(entry.weekdayKey) ?: entry.classTime?.first
            if (day == null) {
                recordIssue("course-date", "第 ${entry.week} 周课程「${entry.title}」无法确定星期")
            } else {
                addMeeting(entry.obj, entry.title, day, entry.classTime, entry.startTime, entry.endTime, entry.week)
            }
        }

        if (meetings.isEmpty()) {
            return CampusResult.Err(firstIssue ?: CampusError.Parse("no-courses", "未解析到任何有效课程"))
        }

        val groupedCourses = meetings.entries.groupBy { it.key.courseId }.map { (courseId, entries) ->
            val first = entries.first().key
            val course = Course(courseId, first.name, first.teacher, Source.JWGL)
            val mList = entries.mapIndexed { idx, (k, acc) ->
                val inferred = BuptBellSchedule.inferSectionRange(k.startTime, k.endTime)
                val sSec = (acc.startSection ?: inferred.first).coerceIn(1, 14)
                val eSec = (acc.endSection ?: inferred.second).coerceIn(sSec, 14)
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
                firstMonday = calendar.firstMonday ?: LocalDate.of(2026, 9, 7),
                totalWeeks = weeks.max(),
                courses = groupedCourses,
                skippedRows = skippedRows,
            ),
        )
    }

    private sealed interface WeekMatch {
        data object Yes : WeekMatch
        data object No : WeekMatch
        data object Malformed : WeekMatch
    }

    private fun matchesRequestedWeek(row: JsonObject, week: Int): WeekMatch {
        val selected = TreeSet<Int>()
        val detailsArr = row["classWeekDetails"] as? JsonArray
        val detailLabel = if (detailsArr == null) JwglJson.text(row, "classWeekDetails") else ""
        var hasDetails = false
        if (detailsArr == null) {
            hasDetails = addWeekRanges(selected, detailLabel, requireEveryRange = false)
        } else {
            for (el in detailsArr) {
                val txt = (el as? JsonPrimitive)?.content.orEmpty()
                if (addWeekRanges(selected, txt, requireEveryRange = false)) hasDetails = true
            }
        }
        if (hasDetails) {
            return if (week in selected) WeekMatch.Yes else WeekMatch.No
        }
        val summary = JwglJson.text(row, "classWeek")
        if (addWeekRanges(selected, summary, requireEveryRange = true)) {
            return if (week in selected) WeekMatch.Yes else WeekMatch.No
        }
        val hasRawWeekSpec = !isPlaceholder(summary) || !isPlaceholder(detailLabel) || (detailsArr != null && detailsArr.isNotEmpty())
        return if (hasRawWeekSpec) WeekMatch.Malformed else WeekMatch.Yes
    }

    private fun addWeekRanges(out: MutableSet<Int>, raw: String, requireEveryRange: Boolean): Boolean {
        val clean = JwglParsers.normalize(raw)
            .replace(Regex("""\s+"""), "")
            .replaceFirst(Regex("""^\[(.*)]$"""), "$1")
        if (clean.isEmpty()) return false
        var ok = false
        for (part in clean.split(',', '，', '、', ';', '；')) {
            if (part.isEmpty()) continue
            when (part) {
                "全周", "全学期" -> {
                    for (w in 1..60) out.add(w)
                    ok = true
                }
                "单周" -> {
                    for (w in 1..60 step 2) out.add(w)
                    ok = true
                }
                "双周" -> {
                    for (w in 2..60 step 2) out.add(w)
                    ok = true
                }
                else -> {
                    val m = WEEK_RANGE_RE.matchEntire(part)
                    if (m == null) {
                        if (requireEveryRange && !isPlaceholder(part)) return false
                        continue
                    }
                    val from = m.groupValues[1].toIntOrNull()
                    val to = m.groupValues[2].toIntOrNull() ?: from
                    if (from == null || to == null || from !in 1..60 || to !in from..60) {
                        if (requireEveryRange) return false
                        continue
                    }
                    val parity = m.groupValues[3].ifEmpty { m.groupValues[4] }
                    for (w in from..to) {
                        if (parity.isEmpty() || (parity == "单" && w % 2 == 1) || (parity == "双" && w % 2 == 0)) {
                            out.add(w)
                        }
                    }
                    ok = true
                }
            }
        }
        return ok
    }

    private fun dayKey(raw: String): String {
        val key = JwglParsers.normalize(raw).replaceFirst(Regex("""^0+(?=\d+$)"""), "")
        if (isPlaceholder(key)) return ""
        if (key.matches(Regex("""(?:周|星期|礼拜)[一二三四五六日天1-7]"""))) {
            val last = key.last()
            val idx = "一二三四五六日天".indexOf(last)
            val num = if (idx < 0) (last - '0') else minOf(idx + 1, 7)
            return "周$num"
        }
        return key
    }

    private fun weekNumber(raw: String): Int {
        val clean = JwglParsers.normalize(raw).replace(Regex("""\s+"""), "")
        return WEEK_NUMBER_RE.matchEntire(clean)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    private fun isPlaceholder(label: String): Boolean {
        val s = JwglParsers.normalize(label)
        return s.isEmpty() || s == "-" || s == "--" || s == "[]"
    }

    private fun mondayOfDate(date: LocalDate): LocalDate =
        date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    private fun fallsWithinWeek(date: LocalDate?, monday: LocalDate?): Boolean =
        date != null && monday != null && !date.isBefore(monday) && date.isBefore(monday.plusWeeks(1))
}
