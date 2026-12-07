package takagi.ru.rosettapass.codec.csv

import takagi.ru.rosettapass.codec.ConversionWork
import takagi.ru.rosettapass.model.*
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

enum class CsvColumn { IGNORE, TITLE, USERNAME, PASSWORD, URL, NOTES, FOLDER, OTP, CUSTOM }
data class CsvMapping(val encoding: String = "AUTO", val delimiter: Char = ',', val header: Boolean = true,
    val columns: Map<Int, CsvColumn> = emptyMap())
data class CsvPreview(val headings: List<String>, val rows: List<List<String>>)

object CustomCsv {
    val encodings = listOf("AUTO", "UTF-8", "UTF-16LE", "UTF-16BE", "windows-1252", "GB18030", "Big5")
    fun preview(bytes: ByteArray, mapping: CsvMapping): CsvPreview = parse(bytes, mapping, 5)

    private fun parse(bytes: ByteArray, mapping: CsvMapping, limit: Int): CsvPreview {
        require(bytes.size <= 64 * 1024 * 1024) { "CSV exceeds 64 MiB" }
        require(mapping.encoding in encodings)
        val text = if(mapping.encoding == "AUTO") CsvText.decode(bytes) else
            Charset.forName(mapping.encoding).newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
        return text.reader().buffered().use { reader ->
            val first = CsvRecords.read(reader)?.let { CsvRecords.fields(it, mapping.delimiter) }
                ?: error("CSV is empty")
            require(first.size in 1..100) { "CSV must have 1–100 columns" }
            val headings = if(mapping.header) first else first.indices.map { "Column ${it + 1}" }
            val rows = mutableListOf<List<String>>()
            if(!mapping.header) rows += first
            while(rows.size < limit) {
                ConversionWork.checkpoint()
                val record = CsvRecords.read(reader) ?: break
                if(record.isEmpty()) continue
                val fields = CsvRecords.fields(record, mapping.delimiter)
                require(fields.size == headings.size) { "CSV row ${rows.size + 1} has a different column count" }
                rows += fields
            }
            if(limit == 100_000) require(CsvRecords.read(reader) == null) { "CSV exceeds 100,000 records" }
            CsvPreview(headings, rows)
        }
    }

    fun import(bytes: ByteArray, name: String, mapping: CsvMapping): VaultBundle {
        val data = parse(bytes, mapping, 100_000)
        val active = mapping.columns.filterValues { it != CsvColumn.IGNORE }
        require(active.isNotEmpty()) { "Choose at least one column" }
        require(active.keys.all { it in data.headings.indices }) { "Column mapping does not match this file" }
        require(active.values.filter { it !in setOf(CsvColumn.URL, CsvColumn.CUSTOM) }.groupingBy { it }.eachCount().all { it.value == 1 }) { "A field can only have one source column" }
        val items = data.rows.mapIndexed { index, row ->
            ConversionWork.checkpoint()
            fun value(column: CsvColumn) = active.entries.firstOrNull { it.value == column }?.let { row[it.key] }.orEmpty()
            val otpText = value(CsvColumn.OTP)
            val otp = if(otpText.isEmpty()) null else (takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec.parseOtpAuthUri(otpText)
                ?: error("Invalid OTP in row ${index + 1}"))
            VaultItem(type = if(value(CsvColumn.PASSWORD).isEmpty() && value(CsvColumn.USERNAME).isEmpty() && otp != null) ItemType.TOTP else ItemType.LOGIN,
                title = value(CsvColumn.TITLE).ifEmpty { "Record ${index + 1}" }, username = value(CsvColumn.USERNAME),
                password = value(CsvColumn.PASSWORD), notes = value(CsvColumn.NOTES), folder = value(CsvColumn.FOLDER), totp = otp,
                urls = active.filterValues { it == CsvColumn.URL }.keys.sorted().map { row[it] }.filter { it.isNotEmpty() },
                customFields = active.filterValues { it == CsvColumn.CUSTOM }.keys.sorted().map { CustomField(data.headings[it], row[it], true) })
        }
        val ignored = data.headings.indices.count { active[it] == null && data.rows.any { row -> row[it].isNotEmpty() } }
        return VaultBundle(name, FormatId.CHROME_CSV, items,
            if(ignored == 0) emptyList() else listOf("自定义 CSV 忽略了 $ignored 个非空列 / Custom CSV ignored $ignored populated columns"),
            SourceAccounting(data.rows.size, items.size))
    }
}
