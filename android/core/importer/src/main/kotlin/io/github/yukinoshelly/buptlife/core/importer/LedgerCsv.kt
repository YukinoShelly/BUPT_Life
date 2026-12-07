package io.github.yukinoshelly.buptlife.core.importer

import io.github.yukinoshelly.buptlife.core.model.EntryType
import io.github.yukinoshelly.buptlife.core.model.LedgerEntry
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.time.LocalDate

data class CsvImportResult(
    val entries: List<LedgerEntry>,
    val skippedRows: Int,
    val detectedCharset: String,
)

/**
 * v1.x-compatible Ledger CSV importer/exporter:
 * - Auto-detects UTF-8 BOM, strict UTF-8, or GBK fallback
 * - Supports both Chinese and English headers
 * - RFC 4180 quote/comma escaping; skips malformed rows safely with accurate count
 */
object LedgerCsv {
    private val AMOUNT_RE = Regex("""^[0-9]{1,10}(\.[0-9]{1,2})?$""")

    fun exportUtf8Bom(entries: List<LedgerEntry>): ByteArray {
        val sb = StringBuilder("\uFEFF")
        sb.append("日期,类型,分类,金额,备注\r\n")
        for (e in entries) {
            val typeStr = if (e.type == EntryType.INCOME) "收入" else "支出"
            val yuan = BigDecimal.valueOf(e.amountCents, 2).toPlainString()
            sb.append(csvField(e.date.toString())).append(',')
                .append(csvField(typeStr)).append(',')
                .append(csvField(e.category)).append(',')
                .append(csvField(yuan)).append(',')
                .append(csvField(e.note)).append("\r\n")
        }
        return sb.toString().toByteArray(StandardCharsets.UTF_8)
    }

    fun importBytes(raw: ByteArray): CsvImportResult {
        val (charset, text) = decodeText(raw)
        val clean = text.removePrefix("\uFEFF")
        val lines = clean.replace("\r\n", "\n").replace('\r', '\n').split('\n').filter { it.isNotBlank() }
        if (lines.isEmpty()) return CsvImportResult(emptyList(), 0, charset)

        val firstCells = parseCsvLine(lines.first())
        val hasHeader = firstCells.any {
            it.contains("日期") || it.equals("date", ignoreCase = true) ||
                it.contains("金额") || it.equals("amount", ignoreCase = true)
        }
        val startIdx = if (hasHeader) 1 else 0
        val entries = mutableListOf<LedgerEntry>()
        var skipped = 0
        var idSeq = 1L

        for (i in startIdx until lines.size) {
            val cols = parseCsvLine(lines[i])
            if (cols.size < 4) {
                skipped++
                continue
            }
            val date = runCatching { LocalDate.parse(cols[0].trim()) }.getOrNull()
            val type = when (cols[1].trim().lowercase()) {
                "收入", "income", "+" -> EntryType.INCOME
                "支出", "expense", "-" -> EntryType.EXPENSE
                else -> null
            }
            val category = cols[2].trim()
            val amtRaw = cols[3].trim()
            val cents = if (AMOUNT_RE.matches(amtRaw)) {
                BigDecimal(amtRaw).movePointRight(2).longValueExact()
            } else -1L
            val note = cols.getOrNull(4)?.trim().orEmpty()

            if (date == null || type == null || category.isEmpty() || cents <= 0L) {
                skipped++
                continue
            }
            entries += LedgerEntry(idSeq++, type, category, cents, date, note)
        }
        return CsvImportResult(entries, skipped, charset)
    }

    private fun decodeText(raw: ByteArray): Pair<String, String> {
        if (raw.size >= 3 && raw[0] == 0xEF.toByte() && raw[1] == 0xBB.toByte() && raw[2] == 0xBF.toByte()) {
            return "UTF-8-BOM" to String(raw, StandardCharsets.UTF_8)
        }
        val strictUtf8 = runCatching {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(raw))
                .toString()
        }.getOrNull()
        if (strictUtf8 != null) return "UTF-8" to strictUtf8
        val gbk = Charset.forName("GBK")
        return "GBK" to String(raw, gbk)
    }

    private fun csvField(value: String): String {
        val needsQuote = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuote) "\"${value.replace("\"", "\"\"")}\"" else value
    }

    internal fun parseCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length && line[i + 1] == '"') {
                        cur.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    cur.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        out += cur.toString()
                        cur.setLength(0)
                    }
                    else -> cur.append(ch)
                }
            }
            i++
        }
        out += cur.toString()
        return out
    }
}
