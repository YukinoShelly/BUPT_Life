package io.github.yukinoshelly.buptlife.core.importer

import io.github.yukinoshelly.buptlife.core.common.CampusError
import io.github.yukinoshelly.buptlife.core.common.CampusResult
import io.github.yukinoshelly.buptlife.core.model.EntryType
import io.github.yukinoshelly.buptlife.core.model.LedgerEntry
import io.github.yukinoshelly.buptlife.core.model.MockCampusSeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate

class ImporterTest {
    @Test
    fun icsExportPositiveFoldsUtf8Under75OctetsAndNegativeRejectsInvalidTerm() {
        val res = IcsExporter.export(MockCampusSeed.term, MockCampusSeed.courses, Instant.parse("2026-12-07T00:00:00Z"))
        assertTrue(res is CampusResult.Ok)
        val ics = (res as CampusResult.Ok).value
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\n"))
        assertTrue(ics.endsWith("END:VCALENDAR\r\n"))
        // Verify every single RFC 5545 line is <= 75 UTF-8 bytes
        ics.split("\r\n").forEach { line ->
            assertTrue(
                "Line exceeds 75 UTF-8 bytes (${line.toByteArray(StandardCharsets.UTF_8).size}): $line",
                line.toByteArray(StandardCharsets.UTF_8).size <= 75,
            )
        }

        // Negative: invalid totalWeeks & empty course list
        val badWeeks = IcsExporter.export(MockCampusSeed.term.copy(totalWeeks = 0), MockCampusSeed.courses)
        assertTrue(badWeeks.errorOrNull() is CampusError.Parse)
        val emptyCourses = IcsExporter.export(MockCampusSeed.term, emptyList())
        assertTrue(emptyCourses.errorOrNull() is CampusError.Parse)
    }

    @Test
    fun ledgerCsvRoundTripUtf8BomGbkAndBadRowSkipResilience() {
        val original = listOf(
            LedgerEntry(1, EntryType.EXPENSE, "餐饮", 1850, LocalDate.of(2026, 12, 7), "食堂, \"二层\""),
            LedgerEntry(2, EntryType.INCOME, "奖学金", 150000, LocalDate.of(2026, 12, 5), "二等奖"),
        )
        val bytes = LedgerCsv.exportUtf8Bom(original)
        val parsed = LedgerCsv.importBytes(bytes)
        assertEquals("UTF-8-BOM", parsed.detectedCharset)
        assertEquals(0, parsed.skippedRows)
        assertEquals(2, parsed.entries.size)
        assertEquals("食堂, \"二层\"", parsed.entries[0].note)
        assertEquals(1850L, parsed.entries[0].amountCents)

        // GBK + mixed malformed rows (negative resilience)
        val gbkCsv = "日期,类型,分类,金额,备注\r\n2026-12-07,支出,学习,25.50,买书\r\n坏日期,支出,餐饮,-10,非法行\r\n2026-12-07,支出,餐饮,0,零元拒绝\r\n"
        val gbkRes = LedgerCsv.importBytes(gbkCsv.toByteArray(Charset.forName("GBK")))
        assertEquals("GBK", gbkRes.detectedCharset)
        assertEquals(1, gbkRes.entries.size)
        assertEquals(2, gbkRes.skippedRows)
    }
}
