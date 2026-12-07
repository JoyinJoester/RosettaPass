package takagi.ru.rosettapass

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.codec.cxf.CxfCredentialCodec
import takagi.ru.rosettapass.model.*
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SourceAccountingTest {
    @Test fun sourceAttachmentAndHistoryCountsIncludeSkippedItems() {
        val proton = """{"version":"1.0","vaults":{"test":{"name":"test","items":[
            {"state":1,"files":[{},{}],"data":{"type":"login","metadata":{"name":"synthetic"},"content":{"itemUsername":"u","password":"p"}}},
            {"state":1,"files":[{}],"data":{"type":"unknown"}},
            {"state":2,"files":[{}]}
        ]}}}"""
        val imported = FormatRegistry.importBytes(proton.toByteArray(), "proton.json", FormatId.PROTON_PASS_JSON)
        assertEquals(SourceAccounting(3, 1, 2, downgraded = 1, attachments = 4), imported.accounting)
        assertEquals("p", imported.items.single().password)
        val bitwarden = """{"encrypted":false,"items":[{"type":99,"name":"unknown","attachments":[{}],"passwordHistory":[{"password":"old"}]}]}"""
        val skipped = FormatRegistry.importBytes(bitwarden.toByteArray(), "bitwarden.json", FormatId.BITWARDEN_JSON)
        assertEquals(SourceAccounting(1, 0, 1, attachments = 1, history = 1), skipped.accounting)
    }

    @Test fun sourceCountsIncludeSkippedBrowserAndAuthenticatorRecords() {
        val browser = FormatRegistry.importBytes("url,username,password\nhttps://example.invalid,u,p\nchrome://FirefoxAccounts,internal,p\n".toByteArray(), "firefox.csv", FormatId.FIREFOX_CSV)
        assertEquals(SourceAccounting(2, 1, 1), browser.accounting)
        val stratum = """{"Authenticators":[
            {"Type":2,"Algorithm":0,"Issuer":"Synthetic","Secret":"JBSWY3DPEHPK3PXP"},
            {"Type":999,"Algorithm":0,"Secret":"JBSWY3DPEHPK3PXP"},
            {"Type":2,"Algorithm":99,"Secret":"JBSWY3DPEHPK3PXP"},
            {"Type":3,"Algorithm":0,"Secret":"0123456789abcdef","Pin":"1234"},
            {}]}"""
        val parsed = FormatRegistry.importBytes(stratum.toByteArray(), "fixture.json", FormatId.STRATUM_BACKUP)
        assertEquals(SourceAccounting(5, 2, 3), parsed.accounting)
        assertEquals("0123456789abcdef", parsed.items.last().totp!!.secret)
        assertTrue(parsed.warnings.isNotEmpty())
    }

    @Test fun monicaCountsInvalidAndDeletedRecordsWithoutCountingManifest() {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            val records = mapOf(
                "database_export.json" to """{"version":1,"source":"LOCAL"}""",
                "passwords/password_1.json" to """{"id":1,"title":"fixture","username":"u","password":"p"}""",
                "passwords/password_2.json" to """{"id":2,"title":"trash","isDeleted":true}""",
                "passwords/password_3.json" to "{invalid",
                "attachments/fixture.bin" to "synthetic")
            records.forEach { (name, data) -> zip.putNextEntry(ZipEntry(name)); zip.write(data.toByteArray()); zip.closeEntry() }
        }
        val bundle = FormatRegistry.importBytes(output.toByteArray(), "fixture.zip", FormatId.MONICA_ZIP)
        assertEquals(SourceAccounting(3, 1, 2, attachments = 1), bundle.accounting)
        assertEquals("p", bundle.items.single().password)
    }

    @Test fun cxfCountsPartialRecordsAndRejectsUnknownOtpParameters() {
        val source = VaultItem(type = ItemType.LOGIN, title = "synthetic", username = "u", password = "p",
            totp = OtpCredential("JBSWY3DPEHPK3PXP"))
        val encoded = CxfCredentialCodec.encode(listOf(source))
        assertTrue(encoded.contains("\"sha1\""))
        val invalidAlgorithm = CxfCredentialCodec.decode(encoded.replace("\"sha1\"", "\"sha999\""))
        assertEquals(SourceAccounting(1, 1, 0, downgraded = 1), invalidAlgorithm.accounting)
        assertNull(invalidAlgorithm.items.single().totp)
        assertEquals("p", invalidAlgorithm.items.single().password)
        val invalidPeriod = CxfCredentialCodec.decode(encoded.replace("\"period\":30", "\"period\":4294967296"))
        assertNull(invalidPeriod.items.single().totp)
        assertEquals(1, invalidPeriod.skipped[CxfCredentialCodec.SkipReason.UNSUPPORTED_TOTP])
    }

    @Test fun filteredAuthenticatorCountsAndArchiveCountsRemainAccurate() {
        val raw = """{"encrypted":false,"items":[{"type":1,"name":"password","login":{"username":"u","password":"p"}},{"type":1,"name":"OTP","login":{"totp":"otpauth://totp/a?secret=JBSWY3DPEHPK3PXP"}}]}"""
        val auth = FormatRegistry.importBytes(raw.toByteArray(), "fixture.json", FormatId.BITWARDEN_AUTH_JSON)
        assertEquals(SourceAccounting(2, 1, 1), auth.accounting)
        val proton = java.io.File("src/test/resources/native/proton.zip").readBytes()
        val zip = FormatRegistry.importBytes(proton, "proton.zip", FormatId.PROTON_PASS_JSON)
        assertTrue(zip.accounting.complete)
        assertEquals(1, zip.accounting.total)
    }
}
