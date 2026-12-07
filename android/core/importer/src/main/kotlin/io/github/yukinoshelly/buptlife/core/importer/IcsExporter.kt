package io.github.yukinoshelly.buptlife.core.importer

import io.github.yukinoshelly.buptlife.core.common.CampusError
import io.github.yukinoshelly.buptlife.core.common.CampusResult
import io.github.yukinoshelly.buptlife.core.model.CourseWithMeetings
import io.github.yukinoshelly.buptlife.core.model.Term
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * RFC 5545 compliant iCalendar exporter with:
 * - Deterministic UUIDv3 per class occurrence (prevents duplicate imports)
 * - Proper character escaping (\, ;, ,, \n)
 * - Exact UTF-8 75-octet codepoint-safe line folding (never splits multi-byte CJK/Emoji)
 */
object IcsExporter {
    private val CAMPUS_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    private val UTC_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'", Locale.ROOT)
        .withZone(ZoneOffset.UTC)

    fun export(
        term: Term,
        courses: List<CourseWithMeetings>,
        now: Instant = Instant.now(),
    ): CampusResult<String> {
        if (term.totalWeeks !in 1..60) {
            return CampusResult.Err(CampusError.Parse("ics-export", "学期周数超出有效范围（1–60）"))
        }
        val sb = StringBuilder()
        sb.append("BEGIN:VCALENDAR\r\n")
        sb.append("VERSION:2.0\r\n")
        sb.append("PRODID:-//BUPT Life v2//Timetable//ZH-CN\r\n")
        sb.append("CALSCALE:GREGORIAN\r\n")

        val seen = HashSet<String>()
        for (week in 1..term.totalWeeks) {
            val weekMonday = term.startDate.plusWeeks((week - 1).toLong())
            for (cwm in courses) {
                if (cwm.course.hidden) continue
                for (m in cwm.meetings) {
                    if (week !in m.weeks) continue
                    val date = weekMonday.plusDays((m.dayOfWeek.value - 1).toLong())
                    val stableKey = "$date\n${m.startTime}\n${m.endTime}\n${cwm.course.name}\n${m.location}\n${cwm.course.teacher}"
                    if (!seen.add(stableKey)) continue

                    val uid = UUID.nameUUIDFromBytes(stableKey.toByteArray(StandardCharsets.UTF_8)).toString()
                    val startUtc = UTC_FMT.format(date.atTime(m.startTime).atZone(CAMPUS_ZONE).toInstant())
                    val endUtc = UTC_FMT.format(date.atTime(m.endTime).atZone(CAMPUS_ZONE).toInstant())

                    sb.append("BEGIN:VEVENT\r\n")
                    appendFoldedLine(sb, "UID:$uid@bupt-life.local")
                    appendFoldedLine(sb, "DTSTAMP:${UTC_FMT.format(now)}")
                    appendFoldedLine(sb, "DTSTART:$startUtc")
                    appendFoldedLine(sb, "DTEND:$endUtc")
                    appendFoldedLine(sb, "SUMMARY:${escape(cwm.course.name)}")
                    if (m.location.isNotBlank()) appendFoldedLine(sb, "LOCATION:${escape(m.location)}")
                    if (cwm.course.teacher.isNotBlank()) appendFoldedLine(sb, "DESCRIPTION:${escape("教师：${cwm.course.teacher}")}")
                    sb.append("END:VEVENT\r\n")
                }
            }
        }
        if (seen.isEmpty()) {
            return CampusResult.Err(CampusError.Parse("ics-export", "没有可导出的有效排课记录"))
        }
        sb.append("END:VCALENDAR\r\n")
        return CampusResult.Ok(sb.toString())
    }

    internal fun escape(text: String): String = text
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace("\n", "\\n")

    internal fun appendFoldedLine(out: StringBuilder, line: String) {
        var bytes = 0
        var i = 0
        while (i < line.length) {
            val cp = line.codePointAt(i)
            val width = when {
                cp <= 0x7F -> 1
                cp <= 0x7FF -> 2
                cp <= 0xFFFF -> 3
                else -> 4
            }
            if (bytes + width > 75) {
                out.append("\r\n ")
                bytes = 1
            }
            out.appendCodePoint(cp)
            bytes += width
            i += Character.charCount(cp)
        }
        out.append("\r\n")
    }
}
