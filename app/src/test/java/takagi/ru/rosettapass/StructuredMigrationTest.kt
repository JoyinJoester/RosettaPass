package takagi.ru.rosettapass

import org.junit.Assert.*
import org.junit.Test
import okio.ByteString.Companion.toByteString
import takagi.ru.rosettapass.codec.*
import takagi.ru.rosettapass.codec.keepass.KeePassFormatAdapter
import takagi.ru.rosettapass.codec.otp.OtpVerification
import takagi.ru.rosettapass.model.*

class StructuredMigrationTest {
    @Test fun keepassRetainsBinaryHistoryTagsAndStructuredRecords() {
        val old = VaultItem(type = ItemType.SSH_KEY, title = "old", structuredFields = mapOf("privateKey" to " old key \n"),
            createdAt = 1700000000000, modifiedAt = 1700000100000)
        val item = old.copy(title = "current", tags = listOf("work", "中文"),
            attachments = listOf(VaultAttachment("../not-extracted.bin", byteArrayOf(0, 1, -1, 2).toByteString())),
            history = listOf(old), structuredFields = mapOf("privateKey" to " new key \n", "publicKey" to "public"))
        val exported = ConversionAudit.exportVerified(listOf(item), FormatId.KEEPASS_KDBX, "test-only-master")
        val read = KeePassFormatAdapter.importKdbx(exported.bytes, "test-only-master", null, "fixture").items.single()
        java.io.File("build/compatibility/structured.kdbx").apply { parentFile.mkdirs(); writeBytes(exported.bytes) }
        assertEquals(item.type, read.type)
        assertEquals(item.structuredFields, read.structuredFields)
        assertEquals(item.tags, read.tags)
        assertEquals(item.attachments, read.attachments)
        assertEquals(old.structuredFields, read.history.single().structuredFields)
        assertEquals(old.modifiedAt, read.history.single().modifiedAt)
        assertTrue(ConversionAudit.inspect(item, FormatId.BITWARDEN_JSON).fields.any { it.key == "attachments" && it.outcome == FieldOutcome.LOST })
    }
    @Test fun bitwardenIdentityAndSshRemainNativeTypes() {
        val records = listOf(
            VaultItem(type = ItemType.IDENTITY, title = "identity", structuredFields = mapOf("firstName" to " sample ", "passportNumber" to " TEST ")),
            VaultItem(type = ItemType.SSH_KEY, title = "ssh", structuredFields = mapOf("privateKey" to " key\n", "publicKey" to "pub", "keyFingerprint" to "fp")))
        val bytes = ConversionAudit.exportVerified(records, FormatId.BITWARDEN_JSON, null).bytes
        java.io.File("build/compatibility/structured-bitwarden.json").apply { parentFile.mkdirs(); writeBytes(bytes) }
        val read = FormatRegistry.importBytes(bytes, "fixture.json", FormatId.BITWARDEN_JSON).items
        records.zip(read).forEach { (a, b) -> assertEquals(a.type, b.type); assertEquals(a.structuredFields, b.structuredFields) }
    }
    @Test fun onePasswordDocumentTagsAndHistoryUseNativeReferences() {
        val data = """{"accounts":[{"vaults":[{"attrs":{"name":"Work"},"items":[{"categoryUuid":"001","overview":{"title":"Fixture","tags":["tag"]},"details":{"password":" current ","passwordHistory":[{"value":" old ","time":1700000000}],"documentAttributes":{"documentId":"synthetic-id","fileName":"test.bin","decryptedSize":4}}}]}]}]}"""
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { zip ->
            for((name, bytes) in listOf("export.data" to data.toByteArray(), "files/synthetic-id___test.bin" to byteArrayOf(0, 1, 2, -1))) {
                zip.putNextEntry(java.util.zip.ZipEntry(name)); zip.write(bytes); zip.closeEntry()
            }
        }
        val bundle = FormatRegistry.importBytes(out.toByteArray(), "native.1pux", FormatId.ONEPASSWORD_1PUX)
        val item = bundle.items.single()
        assertEquals(listOf("tag"), item.tags)
        assertEquals(" old ", item.history.single().password)
        assertEquals(1700000000000, item.history.single().modifiedAt)
        assertEquals(byteArrayOf(0, 1, 2, -1).toByteString(), item.attachments.single().content)
        assertTrue(bundle.warnings.isEmpty())
        assertEquals(1, bundle.accounting.attachments)
        val verified = ConversionAudit.exportVerified(listOf(item), FormatId.KEEPASS_KDBX, "test-only-master")
        val restored = FormatRegistry.importBytes(verified.bytes, "converted.kdbx", FormatId.KEEPASS_KDBX, "test-only-master").items.single()
        assertEquals(item.attachments, restored.attachments)
        assertEquals(" old ", restored.history.single().password)
    }
    @Test fun rfc4226And6238Vectors() {
        val secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
        val expected = listOf("755224", "287082", "359152", "969429", "338314", "254676", "287922", "162583", "399871", "520489")
        expected.forEachIndexed { i, value -> assertEquals(value, OtpVerification.code(OtpCredential(secret, otpType = OtpType.HOTP, counter = i.toLong()), 0)) }
        assertEquals("94287082", OtpVerification.code(OtpCredential(secret, digits = 8), 59))
        val s256 = takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec.encodeBase32("12345678901234567890123456789012".toByteArray())
        val s512 = takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec.encodeBase32("1234567890123456789012345678901234567890123456789012345678901234".toByteArray())
        assertEquals("46119246", OtpVerification.code(OtpCredential(s256, digits = 8, algorithm = "SHA256"), 59))
        assertEquals("90693936", OtpVerification.code(OtpCredential(s512, digits = 8, algorithm = "SHA512"), 59))
        assertThrows(IllegalArgumentException::class.java) { OtpVerification.code(OtpCredential("BAD!"), 0) }
        assertThrows(IllegalArgumentException::class.java) { OtpVerification.uri(OtpCredential("BAD!"), "synthetic") }
    }
    @Test fun onePasswordExportUsesNativeDocumentsAndSafePathsForEveryAttachment() {
        val item = VaultItem(type = ItemType.LOGIN, title = "Attached login", username = " user ", password = " pass ",
            folder = "Work", attachments = listOf(
                VaultAttachment("../same.bin", byteArrayOf(0, 1, -1).toByteString()),
                VaultAttachment("../same.bin", byteArrayOf(0, 2, -1).toByteString())))
        val exported = ConversionAudit.exportVerified(listOf(item), FormatId.ONEPASSWORD_1PUX, null)
        java.io.File("build/compatibility/attachments.1pux").apply { parentFile.mkdirs(); writeBytes(exported.bytes) }
        val read = FormatRegistry.importBytes(exported.bytes, "attachments.1pux", FormatId.ONEPASSWORD_1PUX)
        assertEquals(3, exported.readableCount)
        assertEquals(item.attachments, read.items.first().attachments)
        assertEquals(" pass ", read.items.first().password)
        assertEquals(item.attachments, read.items.drop(1).map { it.attachments.single() })
        assertTrue(read.warnings.isEmpty())
        assertTrue(exported.warnings.any { it.contains("linked Document") })
        assertEquals(FieldOutcome.PRESERVED, ConversionAudit.inspect(item, FormatId.ONEPASSWORD_1PUX).fields.single { it.key == "attachments" }.outcome)
        java.util.zip.ZipInputStream(exported.bytes.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while(entry != null) { assertFalse(entry.name.contains("..")); entry = zip.nextEntry }
        }
        // Repeated equal input IDs must not produce duplicate ZIP paths or document identifiers.
        assertEquals(6, ConversionAudit.exportVerified(listOf(item, item), FormatId.ONEPASSWORD_1PUX, null).readableCount)
    }
}
