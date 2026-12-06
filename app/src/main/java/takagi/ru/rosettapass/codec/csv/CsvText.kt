package takagi.ru.rosettapass.codec.csv

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Never replace undecodable bytes inside a password with U+FFFD. */
object CsvText {
    fun decode(bytes: ByteArray): String {
        val utf16le = bytes.size >= 2 && bytes[0] == 0xff.toByte() && bytes[1] == 0xfe.toByte()
        val utf16be = bytes.size >= 2 && bytes[0] == 0xfe.toByte() && bytes[1] == 0xff.toByte()
        val charset = when { utf16le -> Charsets.UTF_16LE; utf16be -> Charsets.UTF_16BE; else -> Charsets.UTF_8 }
        val offset = if (utf16le || utf16be) 2 else 0
        return try {
            charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString().removePrefix("\uFEFF")
        } catch (_: java.nio.charset.CharacterCodingException) {
            throw IllegalArgumentException("CSV 编码无法识别，请使用浏览器原始 UTF-8 导出文件 / Use the browser's original UTF-8 CSV export")
        }
    }
}
