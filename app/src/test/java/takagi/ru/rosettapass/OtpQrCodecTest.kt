package takagi.ru.rosettapass

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.codec.otp.*
import takagi.ru.rosettapass.model.*
import java.net.URLDecoder
import java.util.Base64

class OtpQrCodecTest {
    private val fixtures = Json.parseToJsonElement(javaClass.getResource("/otp-qr-fixtures.json")!!.readText()).jsonObject
    private fun fixture(name: String) = fixtures.getValue(name).jsonPrimitive.content
    private fun payload(name: String) = OtpQrCodec.parse(fixture(name))
    private fun rejects(reason: OtpQrError? = null, action: () -> Unit) {
        try { action(); fail("Expected an invalid payload to be rejected") }
        catch (error: OtpQrException) { if (reason != null) assertEquals(reason, error.reason) }
    }

    @Test fun standardParametersAndEncodedPlusArePreserved() {
        val otp = payload("standard").credentials.single()
        assertEquals("alice+test@example.com", otp.accountName)
        assertEquals("SHA256", otp.algorithm)
        assertEquals(8, otp.digits)
        assertEquals(60, otp.period)
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", otp.secret)
    }

    @Test fun googleMultiAccountPayloadPreservesTotpAndHotp() {
        val tokens = payload("migration").credentials
        assertEquals(3, tokens.size)
        assertEquals("alice@example.com", tokens[0].accountName)
        assertEquals("测试用户", tokens[1].accountName)
        assertEquals("SHA512", tokens[1].algorithm)
        assertEquals(8, tokens[1].digits)
        assertEquals(OtpType.HOTP, tokens[2].otpType)
        assertEquals(123456789L, tokens[2].counter)
        assertTrue(tokens.all { it.secret == "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ" })
    }

    @Test fun batchesCanArriveOutOfOrderButCannotImportUntilComplete() {
        var collection = OtpQrCollection().add(listOf(payload("part1")))
        assertFalse(collection.canImport)
        assertEquals(1, collection.missingParts)
        rejects(OtpQrError.INCOMPLETE) { collection.bundle("test") }
        collection = collection.add(listOf(payload("part1"), payload("part0")))
        assertTrue(collection.canImport)
        assertEquals(listOf("first", "second"), collection.credentials.map { it.accountName })
        assertEquals(2, collection.bundle("test").items.size)
    }

    @Test fun conflictsDoNotMutateEarlierScanAndDuplicateOrdinaryCodesAreIgnored() {
        val collection = OtpQrCollection().add(listOf(payload("part0")))
        rejects(OtpQrError.CONFLICT) { collection.add(listOf(payload("conflict"))) }
        assertEquals("first", collection.credentials.single().accountName)
        assertEquals(1, collection.missingParts)
        assertEquals(1, OtpQrCollection().add(listOf(payload("standard"), payload("standard"))).credentials.size)
    }

    @Test fun allExportTargetsPreserveQrCredentials() {
        val bundle = OtpQrCollection().add(listOf(payload("migration"), payload("standard"))).bundle("test")
        for (format in listOf(FormatId.MONICA_ZIP, FormatId.KEEPASS_KDBX, FormatId.AEGIS_JSON, FormatId.OTP_URI_TXT)) {
            val exported = FormatRegistry.exportBytes(bundle.items, format, "test-only-password").first
            val imported = FormatRegistry.importBytes(exported, "test.${format.defaultExtension}", format, "test-only-password")
            assertEquals(format.name, bundle.items.map { it.totp }.toSet(), imported.items.map { it.totp }.toSet())
        }
    }

    @Test fun migrationTextFilesAreDetectedAndIncompleteFilesRejected() {
        val bytes = (fixture("part0") + "\n" + fixture("part1")).toByteArray()
        assertEquals(FormatId.OTP_URI_TXT, FormatRegistry.detectFormat(bytes, "migration.txt"))
        assertEquals(2, FormatRegistry.importBytes(bytes, "migration.txt").items.size)
        rejects(OtpQrError.INCOMPLETE) { FormatRegistry.importBytes(fixture("part0").toByteArray(), "migration.txt") }
    }

    @Test fun corruptAndUnsupportedInputCannotSilentlyUseDefaults() {
        rejects(OtpQrError.UNSUPPORTED) { payload("unsupported") }
        for (text in listOf("https://example.com", "otpauth-migration://offline?data=!!!", fixture("standard") + "&secret=AAAA",
            fixture("standard").replace("digits=8", "digits=7"), fixture("standard").replace("period=60", "period=-1"),
            fixture("standard").replace("SHA256", "MD5"), fixture("standard").replace("totp/", "hotp/"))) {
            rejects { OtpQrCodec.parse(text) }
        }
        rejects(OtpQrError.TOO_LARGE) { OtpQrCodec.parse("x".repeat(65537)) }
        rejects { OtpQrCodec.parse(fixture("migration") + "&data=AAAA") }
    }

    @Test fun truncatedProtobufAndOverflowLengthsAreRejectedWithoutLeakingPayload() {
        val raw = Base64.getDecoder().decode(URLDecoder.decode(fixture("migration").substringAfter("data="), "UTF-8"))
        for (length in listOf(1, 3, 10, raw.size - 1)) {
            val uri = "otpauth-migration://offline?data=" + Base64.getEncoder().encodeToString(raw.copyOf(length))
            rejects { OtpQrCodec.parse(uri) }
        }
        val bad = byteArrayOf(10, -1, -1, -1, -1, 15)
        rejects { OtpQrCodec.parse("otpauth-migration://offline?data=" + Base64.getEncoder().encodeToString(bad)) }
        try { OtpQrCodec.parse("otpauth://totp/secret-account?secret=not-a-secret") }
        catch (error: Exception) { assertFalse(error.message.orEmpty().contains("secret-account")) }
    }
}
