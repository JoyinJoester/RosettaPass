package takagi.ru.rosettapass

import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.codec.csv.*
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.ui.components.matches

class BrowserCsvTest {
    private val secret = " \t密,\"码\r\nsecond\rthird\nlast "
    private val user = " user+测试@example.com "
    private val url = "https://example.invalid/a,b?q=a%2Bb&x=1"
    private fun import(text: String, format: FormatId? = null) = FormatRegistry.importBytes(text.toByteArray(), "passwords.csv", format)
    private fun csv(vararg fields: String) = CsvRecords.row(*fields)

    @Test fun officialViaSerializerFixtureKeepsPasswordAndNoteExactly() {
        val source = javaClass.getResource("/browser/via-7.5.0.csv")!!.readBytes()
        val item = FormatRegistry.importBytes(source, "pass.csv", FormatId.VIA_CSV).items.single()
        assertEquals(" synthetic-user ", item.username)
        assertEquals(" \tsynthetic,\"password\"\r\nline2 ", item.password)
        assertEquals(" note\nend ", item.notes)
        val exported = FormatRegistry.exportBytes(listOf(item), FormatId.VIA_CSV).first
        assertTrue(exported.decodeToString().startsWith("name,url,username,password,note\r\n"))
        assertEquals(item.notes, FormatRegistry.importBytes(exported, "pass.csv").items.single().notes)
    }

    @Test fun chromiumAndViaHeadersPreserveCredentialsWithoutMonicaMisclassification() {
        for (title in listOf("name,url,username,password", "name,url,username,password,note")) {
            val line = csv("中文网站", url, user, secret) + if (title.endsWith(",note")) ",note" else ""
            val input = "$title\r\n$line\r\n"
            assertEquals(FormatId.CHROME_CSV, import(input).sourceFormat)
            for (format in listOf(null, FormatId.VIA_CSV, FormatId.CHROME_CSV)) {
                val item = import(input, format).items.single()
                assertEquals(user, item.username); assertEquals(secret, item.password); assertEquals(listOf(url), item.urls)
            }
        }
    }

    @Test fun firefoxNativeMetadataSurvivesKeePassAndBackToFirefox() {
        val header = "url,username,password,httpRealm,formActionOrigin,guid,timeCreated,timeLastUsed,timePasswordChanged"
        val values = listOf(url, user, secret, "Members", "https://example.invalid/login", "{test-guid}", "1600000000000", "1700000000000", "1650000000000")
        val source = import(header + "\r\n" + csv(*values.toTypedArray()))
        assertEquals(FormatId.FIREFOX_CSV, source.sourceFormat)
        assertEquals(1600000000000L, source.items.single().createdAt)
        assertEquals(1650000000000L, source.items.single().modifiedAt)
        val kdbx = FormatRegistry.exportBytes(source.items, FormatId.KEEPASS_KDBX, "fixture").first
        val restored = FormatRegistry.importBytes(kdbx, "fixture.kdbx", password = "fixture")
        val firefox = FormatRegistry.exportBytes(restored.items, FormatId.FIREFOX_CSV).first.decodeToString()
        val reader = firefox.reader().buffered()
        assertEquals(header, CsvRecords.read(reader))
        assertEquals(values, CsvRecords.fields(CsvRecords.read(reader)!!))
    }

    @Test fun safariIsNotMisidentifiedAsOnePasswordAndRetainsTotpAndNotes() {
        val otp = "otpauth://totp/Example:alice?secret=JBSWY3DPEHPK3PXP&issuer=Example&algorithm=SHA256&digits=8&period=60"
        val input = "Title,Url,Username,Password,Notes,OTPAuth\n" + csv("Apple", url, user, secret, " note\r\nend ", otp)
        val bundle = import(input)
        assertEquals(FormatId.SAFARI_CSV, bundle.sourceFormat)
        val item = bundle.items.single()
        assertEquals("SHA256", item.totp!!.algorithm); assertEquals(8, item.totp!!.digits); assertEquals(60, item.totp!!.period)
        val output = FormatRegistry.exportBytes(bundle.items, FormatId.MONICA_ZIP).first
        val restored = FormatRegistry.importBytes(output, "vault.zip").items.single()
        assertEquals(secret, restored.password); assertEquals(item.totp, restored.totp); assertEquals(item.notes, restored.notes)
        val native = FormatRegistry.exportBytes(bundle.items, FormatId.SAFARI_CSV).first
        assertEquals(item.totp, FormatRegistry.importBytes(native, "apple.csv").items.single().totp)
    }

    @Test fun bomUtf16AndRegionalDelimitersNeverChangeValues() {
        for (delimiter in listOf(',', ';', '\t')) {
            fun row(vararg fields: String) = fields.joinToString(delimiter.toString()) { "\"${it.replace("\"", "\"\"")}\"" }
            val data = row("名称", "网址", "账号", "密码", "备注") + "\r\n" + row("中文网站", url, user, secret, " \n备注 ")
            for (bytes in listOf(("\uFEFF" + data).toByteArray(), byteArrayOf(-1, -2) + data.toByteArray(Charsets.UTF_16LE),
                byteArrayOf(-2, -1) + data.toByteArray(Charsets.UTF_16BE))) {
                val item = FormatRegistry.importBytes(bytes, "passwords.csv").items.single()
                assertEquals(user, item.username); assertEquals(secret, item.password); assertEquals(url, item.urls.single())
                assertEquals(" \n备注 ", item.notes)
            }
        }
    }

    @Test fun missingOrConflictingColumnsAndBrokenEncodingFailAtomically() {
        for (input in listOf("url,username\nurl,user", "url,username,password,password\nu,a,b,c", "url,username,password,密码\nu,a,b,c",
            "url,username,password\nu,a", "url,username,password\nu,a,b,c", "url,username,password\nu,a,\"broken")) {
            assertThrows(IllegalArgumentException::class.java) { import(input) }
        }
        val malformed = "url,username,password\nu,a,".toByteArray() + byteArrayOf(0xc3.toByte(), 0x28)
        assertThrows(IllegalArgumentException::class.java) { FormatRegistry.importBytes(malformed, "test.csv") }
        assertThrows(IllegalArgumentException::class.java) { import("Title,URL,Username,Password,OTPAuth\na,u,n,p,otpauth://bad") }
    }

    @Test fun firefoxInternalAccountsAreSkippedAndOldHostnameAliasWorks() {
        val bundle = import("hostname,username,password,httpRealm\nchrome://FirefoxAccounts,sync,token,\nhttps://example.invalid,alice,p,realm")
        assertEquals(1, bundle.items.size); assertEquals("https://example.invalid", bundle.items.single().urls.single())
        assertEquals(1, bundle.warnings.size)
    }

    @Test fun emptyPasswordAndWhitespaceOnlyValuesAreNotDropped() {
        val bundle = import("name,url,username,password\nempty,https://empty.invalid, ,\nspaces,https://spaces.invalid, ,   \n")
        assertEquals(2, bundle.items.size)
        assertEquals("", bundle.items[0].password); assertEquals("   ", bundle.items[1].password)
        assertEquals(" ", bundle.items[0].username)
    }

    @Test fun browserExportLossesAreVisibleAndNamesAreSearchable() {
        val item = VaultItem(type = ItemType.LOGIN, title = "Login", username = user, password = secret,
            urls = listOf(url, "https://second.invalid"), notes = "note", customFields = listOf(CustomField("Browser:other", "metadata")))
        for (format in listOf(FormatId.VIA_CSV, FormatId.FIREFOX_CSV)) {
            val forecast = FormatRegistry.forecastCompatibility(listOf(item), format, true)
            assertEquals(format == FormatId.FIREFOX_CSV, forecast.warnings.any { "备注" in it })
            assertTrue(forecast.warnings.any { "第一个网址" in it })
            assertTrue(forecast.warnings.any { "扩展字段" in it })
            assertEquals(secret, FormatRegistry.importBytes(FormatRegistry.exportBytes(listOf(item), format).first, "test.csv", format).items.single().password)
        }
        for (name in listOf("Chrome", "Edge", "Brave", "Opera", "Vivaldi")) assertTrue(FormatId.CHROME_CSV.matches(name))
        assertTrue(FormatId.VIA_CSV.matches("Via")); assertTrue(FormatId.FIREFOX_CSV.matches("火狐")); assertTrue(FormatId.SAFARI_CSV.matches("Apple"))
    }
}
