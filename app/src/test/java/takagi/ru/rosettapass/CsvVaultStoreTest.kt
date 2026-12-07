package takagi.ru.rosettapass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import takagi.ru.rosettapass.codec.csv.CsvColumn
import takagi.ru.rosettapass.codec.csv.CustomCsv
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.model.OtpCredential
import takagi.ru.rosettapass.model.VaultItem
import takagi.ru.rosettapass.state.CsvOrganizerEngine
import takagi.ru.rosettapass.state.CsvVaultStore
import java.io.File
import javax.crypto.KeyGenerator

class CsvVaultStoreTest {
    @get:Rule val tempDir = TemporaryFolder()

    private fun testKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun autoDetectDelimiterAndChineseEnglishColumnMapping() {
        val csv = "标题;账号;密码;网址;分组;备注\nGitHub;joyin@example.com;SuperSecret#1;https://github.com/login;开发;主账号\n"
        val bytes = csv.toByteArray(Charsets.UTF_8)

        assertEquals(';', CsvOrganizerEngine.detectDelimiter(bytes))
        val mapping = CsvOrganizerEngine.suggestedMapping(bytes)
        assertEquals(';', mapping.delimiter)
        assertEquals(CsvColumn.TITLE, mapping.columns[0])
        assertEquals(CsvColumn.USERNAME, mapping.columns[1])
        assertEquals(CsvColumn.PASSWORD, mapping.columns[2])
        assertEquals(CsvColumn.URL, mapping.columns[3])
        assertEquals(CsvColumn.FOLDER, mapping.columns[4])
        assertEquals(CsvColumn.NOTES, mapping.columns[5])

        val bundle = CustomCsv.import(bytes, "test.csv", mapping)
        assertEquals(1, bundle.items.size)
        assertEquals("GitHub", bundle.items.single().title)
        assertEquals("SuperSecret#1", bundle.items.single().password)
        assertEquals("开发", bundle.items.single().folder)

        val exported = CsvOrganizerEngine.exportStandardCsv(bundle.items).toString(Charsets.UTF_8)
        assertTrue(exported.contains("GitHub,https://github.com/login,joyin@example.com,SuperSecret#1,主账号,开发,"))
    }

    @Test
    fun encryptedCsvVaultStorePersistsWithoutPlaintextAndDetectsTampering() {
        val key = testKey()
        val dir = tempDir.newFolder("csv_vaults")
        val store = CsvVaultStore(dir) { key }

        val items = listOf(
            VaultItem(
                id = "row-1",
                type = ItemType.LOGIN,
                title = "Monica Companion",
                username = "alice@example.com",
                password = "UltraSecretPassword!99",
                urls = listOf("https://monica.invalid"),
                folder = "Core",
                tags = listOf("work"),
                totp = OtpCredential(secret = "JBSWY3DPEHPK3PXP", issuer = "Monica", accountName = "alice")
            )
        )

        val saved = store.saveVault("Work CSV", items, markCxfReady = true)
        assertEquals(1, saved.itemCount)
        assertEquals(1, saved.totpCount)
        assertTrue(saved.cxfReady)

        // Verify ZERO plaintext passwords or titles exist on disk
        dir.listFiles().orEmpty().forEach { f ->
            val rawText = f.readBytes().toString(Charsets.ISO_8859_1)
            assertFalse("Plaintext password leaked to disk!", rawText.contains("UltraSecretPassword!99"))
            assertFalse("Plaintext secret leaked to disk!", rawText.contains("JBSWY3DPEHPK3PXP"))
            assertFalse("Plaintext vault name leaked to disk!", rawText.contains("Work CSV"))
        }

        val summaries = store.listSummaries()
        assertEquals(1, summaries.size)
        assertEquals("Work CSV", summaries.single().name)

        val cxfReady = store.loadCxfReadyVault()
        assertNotNull(cxfReady)
        assertEquals("UltraSecretPassword!99", cxfReady!!.items.single().password)
        assertEquals("JBSWY3DPEHPK3PXP", cxfReady.items.single().totp?.secret)

        // Tamper with payload ciphertext -> GCM auth must fail
        val payloadFile = File(dir, "${saved.id}.rpcsv")
        val bytes = payloadFile.readBytes()
        bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 0xFF).toByte()
        payloadFile.writeBytes(bytes)
        try {
            store.loadVault(saved.id)
            fail("Expected GCM verification failure on tampered file")
        } catch (_: Exception) {
        }

        store.deleteVault(saved.id)
        assertTrue(store.listSummaries().isEmpty())
        assertNull(store.loadCxfReadyVault())
    }
}
