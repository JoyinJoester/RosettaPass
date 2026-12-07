package takagi.ru.rosettapass

import org.junit.Test
import org.junit.Assert.*
import takagi.ru.rosettapass.codec.ConversionAudit
import takagi.ru.rosettapass.model.*
import java.io.File

/** Public synthetic artifacts consumed by the independent official-importer and device harnesses. */
class InteropCorpusTest {
    @Test fun generateFilesForIndependentConsumers() {
        val otp = OtpCredential("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", "Rosetta Interop", "synthetic@example.invalid", period = 60, digits = 8, algorithm = "SHA256")
        val rows = listOf(
            VaultItem(type = ItemType.LOGIN, title = "Synthetic Login", username = " user ", password = "  synthetic,\"secret\"\r\nline2  ",
                urls = listOf("https://example.invalid"), notes = " note\r\nend ", folder = "Work", totp = otp),
            VaultItem(type = ItemType.LOGIN, title = "Simple Login", username = "second", password = " plain-secret ", urls = listOf("https://second.invalid")),
            VaultItem(type = ItemType.NOTE, title = "Synthetic Note", notes = " recovery codes "),
            VaultItem(type = ItemType.CARD, title = "Synthetic Card", card = CardCredential(number = "4111111111111111", code = "001", expMonth = "08", expYear = "2030"))
        )
        val output = File("build/compatibility").apply { mkdirs() }
        for (format in FormatId.entries.filter { it.canExport && it != FormatId.CXF_SYSTEM }) {
            val result = try { ConversionAudit.exportVerified(rows, format, "test-master-password") }
                catch (error: IllegalArgumentException) { throw IllegalArgumentException("Format ${format.name}: ${error.message}", error) }
            assertTrue(result.readableCount > 0)
            File(output, "${format.name}.${format.defaultExtension}").writeBytes(result.bytes)
        }
    }
}
