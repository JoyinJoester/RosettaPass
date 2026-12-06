package takagi.ru.rosettapass.codec.csv

import java.io.BufferedReader

/** RFC 4180 CSV reader/writer supporting multi-line quoted fields, reused from Monica. */
object CsvRecords {
    fun read(reader: BufferedReader): String? {
        val record = StringBuilder()
        var inQuotes = false
        while (true) {
            if (record.length % 4096 == 0) takagi.ru.rosettapass.codec.ConversionWork.checkpoint()
            val next = reader.read()
            if (next == -1) {
                require(!inQuotes) { "CSV contains an unterminated quoted field" }
                return if (record.isEmpty()) null else record.toString()
            }
            val ch = next.toChar()
            if (ch == '"') inQuotes = !inQuotes
            if (!inQuotes && (ch == '\r' || ch == '\n')) {
                if (ch == '\r') {
                    reader.mark(1)
                    if (reader.read() != '\n'.code) reader.reset()
                }
                return record.toString()
            }
            record.append(ch)
        }
    }

    fun fields(record: String, delimiter: Char = ','): List<String> {
        require(delimiter in listOf(',', ';', '\t'))
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var closedQuote = false
        var index = 0
        while (index < record.length) {
            if (index % 4096 == 0) takagi.ru.rosettapass.codec.ConversionWork.checkpoint()
            when (val ch = record[index]) {
                '"' -> {
                    if (inQuotes && index + 1 < record.length && record[index + 1] == '"') {
                        current.append('"')
                        index++
                    } else {
                        require(inQuotes || (current.isEmpty() && !closedQuote)) { "Unexpected quote in CSV field" }
                        if (inQuotes) closedQuote = true
                        inQuotes = !inQuotes
                    }
                }
                delimiter -> {
                    if (inQuotes) current.append(ch)
                    else {
                        result += current.toString()
                        current.clear()
                        closedQuote = false
                    }
                }
                else -> {
                    require(!closedQuote || inQuotes) { "Unexpected text after a quoted CSV field" }
                    current.append(ch)
                }
            }
            index++
        }
        require(!inQuotes) { "CSV contains an unterminated quoted field" }
        result += current.toString()
        return result
    }

    fun escape(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"${value.replace("\"", "\"\"")}\"" else value
    }

    fun row(vararg columns: String): String = columns.joinToString(",") { escape(it) }

    /** Only inspect the header. Separators inside quoted credentials never influence detection. */
    fun delimiter(header: String): Char = listOf(',', ';', '\t').maxBy { separator ->
        runCatching { fields(header, separator).size }.getOrDefault(0)
    }
}
