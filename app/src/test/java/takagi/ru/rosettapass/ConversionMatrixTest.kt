package takagi.ru.rosettapass

import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.codec.readVaultBytes
import takagi.ru.rosettapass.model.*

class ConversionMatrixTest {
    private val items = listOf(
        VaultItem(type = ItemType.LOGIN, title = "登录 Ω", username = " user ", password = " 密码,\" \r\n ",
            urls = listOf("https://example.invalid"), notes = "note", totp = OtpCredential("JBSWY3DPEHPK3PXP", "Example", "user")),
        VaultItem(type = ItemType.NOTE, title = "Recovery", notes = " code1\ncode2 "),
        VaultItem(type = ItemType.TOTP, title = "OTP", totp = OtpCredential("JBSWY3DPEHPK3PXP", "OTP", "bob")),
        VaultItem(type = ItemType.CARD, title = "Test card", card = CardCredential(number = "4111111111111111", code = "001", expMonth = "08", expYear = "2030"))
    )

    @Test fun everyExportableFileHasExpectedRecordsAndIntactCredentials() {
        for (format in FormatId.entries.filter { it.canExport && it != FormatId.CXF_SYSTEM }) {
            val bytes = FormatRegistry.exportBytes(items, format, " synthetic master ").first
            val restored = FormatRegistry.importBytes(bytes, "fixture.${format.defaultExtension}", format, " synthetic master ")
            assertEquals("$format record count", FormatRegistry.forecastCompatibility(items, format, false).exportableCount, restored.items.size)
            if (ItemType.LOGIN in format.supportedTypes) {
                // Firefox's native schema has no title column; find the login by its preserved account.
                val login = restored.items.single { it.username == items[0].username }
                assertEquals("$format password", items[0].password, login.password)
                assertEquals("$format username", items[0].username, login.username)
            }
        }
    }

    @Test fun passwordProtectedFormatsRejectWrongPasswordsAndTampering() {
        for (format in listOf(FormatId.KEEPASS_KDBX, FormatId.BITWARDEN_JSON_ENCRYPTED, FormatId.MONICA_ZIP_ENCRYPTED)) {
            val bytes = FormatRegistry.exportBytes(items, format, "correct password").first
            assertThrows("$format wrong password", Exception::class.java) {
                FormatRegistry.importBytes(bytes, "fixture", format, "wrong password")
            }
            val corrupted = bytes.copyOf(bytes.size / 2)
            assertThrows("$format truncation", Exception::class.java) {
                FormatRegistry.importBytes(corrupted, "fixture", format, "correct password")
            }
            assertEquals(4, FormatRegistry.importBytes(bytes, "fixture", format, "correct password").items.size)
        }
    }

    @Test fun inputLimitChecksActualStreamLength() {
        assertArrayEquals(ByteArray(32) { it.toByte() }, ByteArray(32) { it.toByte() }.inputStream().readVaultBytes(32))
        assertThrows(IllegalArgumentException::class.java) { ByteArray(33).inputStream().readVaultBytes(32) }
    }
}
