package takagi.ru.rosettapass

import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.codec.csv.CsvRecords
import takagi.ru.rosettapass.model.*

class CsvIntegrityTest {
    @Test fun allLoginCsvDialectsPreserveCredentialBytes() {
        val source = VaultItem(type = ItemType.LOGIN, title = "边界,\"quoted\"", username = " user ",
            password = " \t密,\"码\r\nsecond\rthird\nlast ", notes = " leading\r\ntrailing ")
        for (format in listOf(FormatId.CHROME_CSV, FormatId.BITWARDEN_CSV, FormatId.KEEPASS_CSV,
            FormatId.ONEPASSWORD_CSV, FormatId.PROTON_PASS_CSV)) {
            val bytes = FormatRegistry.exportBytes(listOf(source), format).first
            val restored = FormatRegistry.importBytes(bytes, "fixture.csv", format).items.single()
            assertEquals("$format password", source.password, restored.password)
            assertEquals("$format username", source.username, restored.username)
            assertEquals("$format notes", source.notes, restored.notes)
        }
    }

    @Test fun rejectsUnterminatedQuotesInsteadOfImportingDamagedPassword() {
        assertThrows(IllegalArgumentException::class.java) {
            FormatRegistry.importBytes("name,url,username,password\na,b,c,\"broken".toByteArray(), "bad.csv")
        }
    }

    @Test fun rejectsUnknownTextAndUnlabelledExtraFields() {
        for (text in listOf("not a vault", "random,headers\na,b", "name,password\na,b,secret")) {
            assertThrows(text, IllegalArgumentException::class.java) {
                FormatRegistry.importBytes(text.toByteArray(), "bad.csv")
            }
        }
    }

    @Test fun bitwardenCustomFieldKeepsValueWhitespace() {
        val csv = "name,login_username,login_password,fields\n" +
            CsvRecords.row("Test", "user", "pass", "Recovery:  value with spaces ")
        val field = FormatRegistry.importBytes(csv.toByteArray(), "bw.csv").items.single().customFields.single()
        assertEquals(" value with spaces ", field.value)
    }
}
