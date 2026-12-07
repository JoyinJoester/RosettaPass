package takagi.ru.rosettapass

import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.codec.*
import takagi.ru.rosettapass.model.*
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ExpandedFormatsTest {
    private val password = "  synthetic,\"secret\"\r\n末尾  "
    private fun format(name: String) = FormatId.valueOf(name)
    private fun zip(vararg files: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> files.forEach { (name, text) ->
            z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry()
        } }
    }.toByteArray()

    @Test fun managerCsvExportsPreserveCredentialsAndNativeColumns() {
        val login = VaultItem(type = ItemType.LOGIN, title = "登录 Ω", username = " user ", password = password,
            urls = listOf("https://example.invalid/path?q=a,b", "https://second.invalid"), folder = "Work", notes = " note\r\n ",
            customFields = listOf(CustomField("PIN", " 001 ", true)), favorite = true)
        for (name in listOf("LASTPASS_CSV", "NORDPASS_CSV", "DASHLANE_CSV")) {
            val target = format(name)
            val exported = ConversionAudit.exportVerified(listOf(login), target, null)
            assertEquals(target, FormatRegistry.detectFormat(exported.bytes, "export.csv"))
            val item = FormatRegistry.importBytes(exported.bytes, "export.csv").items.single()
            assertEquals(name, password, item.password)
            assertEquals(login.username, item.username)
            assertEquals(login.notes, item.notes)
            assertEquals(login.urls.first(), item.urls.first())
            assertTrue(FormatRegistry.forecastCompatibility(listOf(login), target, false).warnings.any { it.contains("CR line") })
            if (name == "NORDPASS_CSV") {
                assertEquals(login.urls, item.urls); assertEquals(login.customFields, item.customFields)
            }
        }
    }

    @Test fun nordpassCardsAndNotesDoNotBecomeEmptyLogins() {
        val target = format("NORDPASS_CSV")
        val items = listOf(VaultItem(type = ItemType.CARD, title = "Card", card = CardCredential(
            cardholderName = " Synthetic ", number = "4111111111111111", code = "001", expMonth = "08", expYear = "2030")),
            VaultItem(type = ItemType.NOTE, title = "Note", notes = " leading\ntrailing "))
        val bytes = ConversionAudit.exportVerified(items, target, null).bytes
        val restored = FormatRegistry.importBytes(bytes, "nordpass.csv").items
        assertEquals(items.map { it.type }, restored.map { it.type })
        assertEquals(items[0].card, restored[0].card)
        assertEquals(items[1].notes, restored[1].notes)
    }

    @Test fun dashlaneArchiveImportsDistinctCategoriesAndReportsUnsupportedFiles() {
        val bytes = zip("credentials.csv" to "username,username2,username3,title,password,note,url,category,otpUrl\nuser,other,,Site,pass,note,https://example.invalid,Work,\n",
            "securenotes.csv" to "title,note\nRecovery, code \n",
            "payments.csv" to "type,account_name,account_holder,cc_number,code,expiration_month,expiration_year\npayment_card,Card,Synthetic,4111111111111111,001,08,2030\n",
            "ids.csv" to "type,number,name\npassport,synthetic,Person\n")
        assertEquals(format("DASHLANE_ZIP"), FormatRegistry.detectFormat(bytes, "renamed.zip"))
        val result = FormatRegistry.importBytes(bytes, "renamed.zip")
        assertEquals(listOf(ItemType.LOGIN, ItemType.NOTE, ItemType.CARD), result.items.map { it.type })
        assertEquals("001", result.items.last().card!!.code)
        assertTrue(result.items.first().customFields.any { it.value == "other" })
        assertTrue(result.warnings.isNotEmpty())
    }

    @Test fun protonNativeZipPreservesVaultFieldsAndSkipsTrashExplicitly() {
        val source = """{"version":"1.0.0","encrypted":false,"vaults":{"v":{"name":"Work","items":[
          {"state":1,"createTime":1700000000,"modifyTime":1700000001,"pinned":true,"data":{"type":"login","metadata":{"name":"Proton","note":" note "},"extraFields":[{"fieldName":"PIN","type":"hidden","data":{"content":" 001 "}}],"content":{"itemUsername":" user ","itemEmail":"email@example.invalid","password":" pass ","urls":["https://a.invalid","https://b.invalid"],"totpUri":"","passkeys":[]}}},
          {"state":2,"data":{"type":"login","metadata":{"name":"Trashed"},"content":{"password":"old"}}},
          {"state":1,"data":{"type":"identity","metadata":{"name":"Person"},"content":{"fullName":"Synthetic"}}}
        ]}}}"""
        val bytes = zip("Proton Pass/data.json" to source)
        assertEquals(format("PROTON_PASS_JSON"), FormatRegistry.detectFormat(bytes, "backup.zip"))
        val result = FormatRegistry.importBytes(bytes, "backup.zip")
        assertEquals(2, result.items.size)
        assertEquals("Synthetic", result.items.single { it.type == ItemType.IDENTITY }.structuredFields["fullName"])
        val item = result.items.single { it.type == ItemType.LOGIN }
        assertEquals(" pass ", item.password); assertEquals(" user ", item.username)
        assertEquals("Work", item.folder); assertEquals(2, item.urls.size)
        assertEquals(1700000000000L, item.createdAt); assertTrue(item.favorite)
        assertTrue(item.customFields.any { it.name == "PIN" && it.value == " 001 " && it.isHidden })
        assertTrue(item.customFields.any { it.value == "email@example.invalid" })
        assertTrue(result.warnings.isNotEmpty())
        assertThrows(Exception::class.java) { FormatRegistry.importBytes(source.replace("\"encrypted\":false", "\"encrypted\":true").toByteArray(), "data.json") }
    }

    @Test fun twoFasPlainAndEncryptedRoundTripAndRejectWrongPassword() {
        val item = VaultItem(type = ItemType.TOTP, title = "Synthetic OTP", username = "alice", folder = "Work",
            totp = OtpCredential("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", "Synthetic", "alice", period = 60, digits = 8, algorithm = "SHA256"))
        for (name in listOf("TWO_FAS_JSON", "TWO_FAS_ENCRYPTED")) {
            val target = format(name)
            val bytes = ConversionAudit.exportVerified(listOf(item), target, " backup password ").bytes
            assertEquals(target, FormatRegistry.detectFormat(bytes, "renamed.bin"))
            val result = FormatRegistry.importBytes(bytes, "renamed.bin", password = " backup password ").items.single()
            assertEquals(item.totp, result.totp); assertEquals(item.folder, result.folder)
            if (target.requiresPasswordOnExport) {
                assertFalse(bytes.decodeToString().contains(item.totp!!.secret))
                assertThrows(Exception::class.java) { FormatRegistry.importBytes(bytes, "backup", password = "wrong") }
            }
        }
    }

    @Test fun enteTextHasStrictParsingAndKeepsTags() {
        val target = format("ENTE_AUTH_TXT")
        val display = java.net.URLEncoder.encode("""{"tags":["Work","Personal"],"note":" note ","pinned":true}""", "UTF-8")
        val source = "otpauth://totp/Example:alice%2Btag?secret=JBSWY3DPEHPK3PXP&issuer=Example&algorithm=SHA256&digits=8&period=60&codeDisplay=$display\n"
        val item = FormatRegistry.importBytes(source.toByteArray(), "ente.txt", target).items.single()
        assertEquals("alice+tag", item.totp!!.accountName)
        assertEquals(60, item.totp!!.period)
        assertEquals("Work", item.folder)
        assertTrue(item.customFields.any { it.name == "Ente:tags" && it.value == "[\"Work\",\"Personal\"]" })
        assertEquals(" note ", item.notes); assertTrue(item.favorite)
        val bytes = ConversionAudit.exportVerified(listOf(item), target, null).bytes
        assertTrue(bytes.decodeToString().contains("codeDisplay="))
        val restored = FormatRegistry.importBytes(bytes, "ente.txt").items.single()
        assertEquals(item.notes, restored.notes); assertEquals(item.folder, restored.folder)
        val steam = item.copy(totp = item.totp!!.copy(otpType = OtpType.STEAM, digits = 5))
        assertTrue(ConversionAudit.exportVerified(listOf(steam), target, null).bytes.decodeToString().startsWith("otpauth://steam/"))
        assertThrows(Exception::class.java) { FormatRegistry.importBytes((source + "otpauth://totp/bad?secret=INVALID1").toByteArray(), "ente.txt", target) }
    }

    @Test fun nativeBitwardenAuthenticatorCsvHandlesItsDocumentedTrailingOtpColumns() {
        // Official Android exporter emits a six-column header but also appends issuer/period/digits.
        val csv = "folder,favorite,type,name,login_uri,login_totp\n,,1,Example,,otpauth://totp/Example:alice?secret=JBSWY3DPEHPK3PXP&issuer=Example&period=60&digits=8,Example,60,8\n"
        assertEquals(FormatId.BITWARDEN_AUTH_CSV, FormatRegistry.detectFormat(csv.toByteArray(), "export.csv"))
        val item = FormatRegistry.importBytes(csv.toByteArray(), "export.csv").items.single()
        assertEquals(60, item.totp!!.period); assertEquals(8, item.totp!!.digits)
        assertThrows(Exception::class.java) { FormatRegistry.importBytes(csv.replace(",Example,60,8", ",Example,30,8").toByteArray(), "export.csv") }
    }

    @Test fun unsupportedAegisTokenDoesNotSilentlyBecomeTotp() {
        val json = """{"db":{"entries":[{"type":"unknown","name":"Synthetic","info":{"secret":"JBSWY3DPEHPK3PXP"}}]}}"""
        val result = FormatRegistry.importBytes(json.toByteArray(), "aegis.json")
        assertTrue(result.items.isEmpty()); assertTrue(result.warnings.isNotEmpty())
        val malformed = json.replace("\"unknown\"", "\"totp\"").replace("\"secret\":", "\"period\":\"bad\",\"secret\":")
        val invalid = FormatRegistry.importBytes(malformed.toByteArray(), "aegis.json")
        assertTrue(invalid.items.isEmpty()); assertTrue(invalid.warnings.isNotEmpty())
    }

    @Test fun aegisRejectsUnboundedScryptBeforeAllocating() {
        assertThrows(IllegalArgumentException::class.java) {
            takagi.ru.rosettapass.codec.otp.AegisDecryptor().decryptMasterKey("synthetic", "00".repeat(32),
                takagi.ru.rosettapass.codec.otp.AegisDecryptor.KeyParams("00".repeat(12), "00".repeat(16)),
                "00".repeat(32), n = 1 shl 30)
        }
    }

    @Test fun managerAdditionalColumnsArePreservedAndMalformedOtpNumbersAreRejected() {
        val csv = "url,username,password,extra,name,grouping,fav,custom_pin\nhttps://example.invalid,alice,pass,,Site,Work,1, 001 \n"
        val imported = FormatRegistry.importBytes(csv.toByteArray(), "lastpass.csv")
        assertTrue(imported.items.single().customFields.any { it.name == "LastPass:custom_pin" && it.value == " 001 " && it.isHidden })
        assertTrue(imported.warnings.isNotEmpty())
        val twofas = javaClass.getResource("/native/twofas.2fas")!!.readText().replace("\"period\": 60", "\"period\": 4294967296")
        assertThrows(Exception::class.java) { FormatRegistry.importBytes(twofas.toByteArray(), "twofas.2fas") }
    }

    @Test fun bitwardenAuthenticatorJsonUsesNativeSteamAndExcludesUnsupportedHotp() {
        val otp = OtpCredential("JBSWY3DPEHPK3PXP", "Example", "alice", period = 60, digits = 8, algorithm = "SHA256")
        val token = VaultItem(type = ItemType.TOTP, title = "Example", favorite = true, totp = otp)
        val steam = token.copy(totp = otp.copy(otpType = OtpType.STEAM, algorithm = "SHA1", digits = 5, period = 30, accountName = ""))
        val hotp = token.copy(totp = otp.copy(otpType = OtpType.HOTP, counter = 42))
        val target = FormatId.BITWARDEN_AUTH_JSON
        val exported = ConversionAudit.exportVerified(listOf(token, steam, hotp), target, null)
        assertEquals(2, exported.readableCount)
        assertTrue(exported.bytes.decodeToString().contains("steam://JBSWY3DPEHPK3PXP"))
        val restored = FormatRegistry.importBytes(exported.bytes, "native.json", target).items
        assertEquals(otp, restored[0].totp)
        assertEquals(steam.totp, restored[1].totp)
        assertTrue(restored.all { it.favorite })
        assertEquals(1, FormatRegistry.forecastCompatibility(listOf(token, hotp), target, false).skippedCount)
    }
}
