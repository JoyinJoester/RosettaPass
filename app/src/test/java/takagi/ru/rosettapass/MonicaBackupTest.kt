package takagi.ru.rosettapass

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.codec.csv.CsvRecords
import takagi.ru.rosettapass.codec.monica.*
import takagi.ru.rosettapass.model.*
import java.io.ByteArrayOutputStream
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class MonicaBackupTest {
    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip -> entries.forEach { (name, text) ->
            zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry()
        } }
        return out.toByteArray()
    }

    private fun unzip(bytes: ByteArray): Map<String, JsonObject> {
        val records = linkedMapOf<String, JsonObject>()
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                records[entry.name] = Json.parseToJsonElement(zip.readBytes().toString(Charsets.UTF_8)).jsonObject
            }
        }
        return records
    }

    private val manifest = """{"version":1,"source":"LOCAL","nativeTokenCount":0}"""
    private val login = """{"id":41,"title":"邮箱","username":" alice ","password":" secret \n ","website":"https://example.com","notes":"memo","isFavorite":true,"createdAt":1234,"updatedAt":5678,"categoryName":"Work","email":"mail@example.com","customFields":[{"title":"PIN","value":" 1234 ","isProtected":true}],"sshKeyData":"ssh synthetic"}"""
    private fun secure(id: Int, kind: String, data: JsonObject): String = buildJsonObject {
        put("id", id); put("title", kind); put("itemType", kind); put("itemData", data.toString())
        put("notes", "metadata note"); put("categoryName", "Work"); put("createdAt", 1234); put("updatedAt", 5678)
    }.toString()

    private fun nativeFixture(cloud: Boolean = false): ByteArray {
        val prefix = if (cloud) "folders/work/" else ""
        val key = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val passkey = buildJsonObject {
            put("credentialId", "Y3JlZGVudGlhbA"); put("rpId", "example.com"); put("rpName", "Example")
            put("userName", "alice"); put("userId", "dXNlcg"); put("publicKeyAlgorithm", -7)
            put("privateKeyAlias", Base64.getEncoder().encodeToString(key.private.encoded))
            put("publicKey", Base64.getEncoder().encodeToString(key.public.encoded))
            put("boundPasswordId", 41); put("signCount", 5)
        }
        return zip("database_export.json" to manifest,
            "${prefix}passwords/password_41.json" to login,
            "${prefix}notes/item_42.json" to secure(42, "NOTE", buildJsonObject {
                put("content", "line 1\nline 2"); put("isMarkdown", true); put("tags", JsonArray(listOf(JsonPrimitive("tag"))))
                put("customFields", JsonArray(listOf(buildJsonObject { put("label", "Hidden"); put("value", "v"); put("type", "HIDDEN") })))
            }),
            "${prefix}${if (cloud) "authenticators" else "totp"}/item_43.json" to secure(43, "TOTP", buildJsonObject {
                put("secret", "JBSWY3DPEHPK3PXP"); put("issuer", "Example"); put("accountName", "alice")
                put("otpType", "HOTP"); put("counter", 7); put("digits", 8); put("period", 30)
                put("algorithm", "SHA256"); put("boundPasswordId", 41)
            }),
            "${prefix}bank_cards/item_44.json" to secure(44, "BANK_CARD", buildJsonObject {
                put("cardNumber", "4111111111111111"); put("cardholderName", "Alice")
                put("expiryMonth", "08"); put("expiryYear", "2029"); put("cvv", "123"); put("brand", "Visa")
                put("customFields", JsonArray(listOf(buildJsonObject { put("label", "Enabled"); put("value", "true"); put("type", "BOOLEAN") })))
            }),
            "${prefix}passkeys/passkey_0.json" to passkey.toString(),
            "passwords.csv" to "name,url,username,password,note,email\nDuplicate,url,alice,wrong,note,email",
            "trash/passwords/password_99.json" to login,
            "attachments/picture.png" to "not a real image",
            "documents/item_1.json" to "{}")
    }

    @Test fun upstreamEncryptionVectorsMatchByteForByte() {
        val resource = javaClass.getResourceAsStream("/monica-backup-encryption-vectors.json")!!
        val vectors = resource.bufferedReader().use { Json.parseToJsonElement(it.readText()).jsonObject["vectors"]!!.jsonArray }
        fun String.hex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        for (entry in vectors) {
            val v = entry.jsonObject
            fun text(key: String) = v[key]!!.jsonPrimitive.content
            val bytes = text("plaintextHex").hex()
            val format = if (text("version") == "1") BackupEncryptionFormat.COMPATIBLE_V1 else BackupEncryptionFormat.ENHANCED_V2
            val result = MonicaBackupCrypto.encryptWithParameters(bytes, text("password"), format, text("saltHex").hex(), text("nonceHex").hex())
            assertArrayEquals(text("id"), text("envelopeHex").hex(), result)
            assertArrayEquals(bytes, MonicaBackupCrypto.decrypt(result, text("password")))
        }
    }

    @Test fun encryptionRejectsWrongPasswordTamperingUnknownVersionAndTruncation() {
        val plain = zip("database_export.json" to manifest)
        for (format in BackupEncryptionFormat.entries) {
            val bytes = MonicaBackupCrypto.encrypt(plain, " password ", format)
            assertEquals(FormatId.MONICA_ZIP_ENCRYPTED, FormatRegistry.detectFormat(bytes, "renamed.bin"))
            assertTrue(FormatRegistry.requiresPasswordToImport(bytes, FormatId.MONICA_ZIP))
            assertTrue(FormatRegistry.importBytes(bytes, "renamed.bin", password = " password ").items.isEmpty())
            val wrong = assertThrows(IllegalArgumentException::class.java) { FormatRegistry.importBytes(bytes, "", password = "password") }
            assertTrue(wrong.message!!.contains("密码错误"))
            bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
            assertThrows(IllegalArgumentException::class.java) { FormatRegistry.importBytes(bytes, "", password = " password ") }
            assertThrows(IllegalArgumentException::class.java) { MonicaBackupCrypto.decrypt(bytes.copyOf(20), " password ") }
        }
        val future = "MONICA_ENC_V9".toByteArray() + ByteArray(100)
        assertEquals(FormatId.MONICA_ZIP_ENCRYPTED, FormatRegistry.detectFormat(future))
        assertThrows(IllegalArgumentException::class.java) { FormatRegistry.importBytes(future, "", password = "pw") }
        val v2 = MonicaBackupCrypto.encrypt(plain, "pw", BackupEncryptionFormat.ENHANCED_V2)
        v2[13] = 2
        assertThrows(IllegalArgumentException::class.java) { MonicaBackupCrypto.decrypt(v2, "pw") }
        assertThrows(IllegalArgumentException::class.java) { MonicaBackupCrypto.encrypt(plain, "\uD800", BackupEncryptionFormat.ENHANCED_V2) }
    }

    @Test fun importsNativeAndCloudPathsWithoutCsvDuplicatesOrTrash() {
        for (cloud in listOf(false, true)) {
            val bytes = nativeFixture(cloud)
            assertEquals(FormatId.MONICA_ZIP, FormatRegistry.detectFormat(bytes, "renamed.bin"))
            val imported = FormatRegistry.importBytes(bytes, "backup.zip")
            assertEquals(5, imported.items.size)
            val password = imported.items.single { it.type == ItemType.LOGIN }
            assertEquals(" secret \n ", password.password)
            assertEquals(" alice ", password.username)
            assertEquals("Work", password.folder)
            assertEquals(1234L, password.createdAt)
            assertEquals(5678L, password.modifiedAt)
            assertTrue(password.favorite)
            assertTrue(password.customFields.contains(CustomField("PIN", " 1234 ", true)))
            val otp = imported.items.single { it.type == ItemType.TOTP }.totp!!
            assertEquals(OtpType.HOTP, otp.otpType); assertEquals(7L, otp.counter); assertEquals(8, otp.digits)
            val note = imported.items.single { it.type == ItemType.NOTE }
            assertEquals("line 1\nline 2\n\nmetadata note", note.notes)
            assertTrue(note.customFields.single().isHidden)
            assertEquals("4111111111111111", imported.items.single { it.type == ItemType.CARD }.card!!.number)
            assertEquals(5L, imported.items.single { it.type == ItemType.PASSKEY }.passkey!!.signCount)
            assertTrue(imported.warnings.any { it.contains("：3") })
        }
    }

    @Test fun exportedContractIsMonicaNativeAndRemapsBindings() {
        val imported = FormatRegistry.importBytes(nativeFixture(), "backup.zip")
        val (encrypted, _) = FormatRegistry.exportBytes(imported.items, FormatId.MONICA_ZIP_ENCRYPTED, " key ")
        val plain = MonicaBackupCrypto.decrypt(encrypted, " key ")
        val files = unzip(plain)
        assertEquals(1, files.getValue("database_export.json")["version"]!!.jsonPrimitive.int)
        val password = files.getValue("passwords/password_1.json")
        assertEquals(" secret \n ", password["password"]!!.jsonPrimitive.content)
        assertEquals("ssh synthetic", password["sshKeyData"]!!.jsonPrimitive.content)
        val otp = Json.parseToJsonElement(files.getValue("totp/item_3.json")["itemData"]!!.jsonPrimitive.content).jsonObject
        assertEquals(1L, otp["boundPasswordId"]!!.jsonPrimitive.long)
        assertEquals(1L, files.getValue("passkeys/passkey_5.json")["boundPasswordId"]!!.jsonPrimitive.long)
        val note = Json.parseToJsonElement(files.getValue("notes/item_2.json")["itemData"]!!.jsonPrimitive.content).jsonObject
        assertTrue(note["isMarkdown"]!!.jsonPrimitive.boolean)
        assertEquals("tag", note["tags"]!!.jsonArray.single().jsonPrimitive.content)
        val card = Json.parseToJsonElement(files.getValue("bank_cards/item_4.json")["itemData"]!!.jsonPrimitive.content).jsonObject
        assertEquals("BOOLEAN", card["customFields"]!!.jsonArray.single().jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(5, FormatRegistry.importBytes(encrypted, "output.enc.zip", password = " key ").items.size)
        val subset = imported.items.filter { it.type == ItemType.TOTP || it.type == ItemType.PASSKEY }
        val subsetZip = MonicaBackupCrypto.decrypt(FormatRegistry.exportBytes(subset, FormatId.MONICA_ZIP_ENCRYPTED, "p").first, "p")
        assertNull(unzip(subsetZip).getValue("passkeys/passkey_2.json")["boundPasswordId"])
    }

    @Test fun plainExportOmitsKeysAndForecastAgrees() {
        val items = FormatRegistry.importBytes(nativeFixture(), "backup.zip").items
        val login = items.first().copy(passkey = items.last().passkey)
        val selection = listOf(login, items.last())
        val forecast = FormatRegistry.forecastCompatibility(selection, FormatId.MONICA_ZIP, true)
        assertEquals(1, forecast.exportableCount); assertEquals(1, forecast.skippedCount)
        val (plain, warnings) = FormatRegistry.exportBytes(selection, FormatId.MONICA_ZIP)
        assertTrue(warnings.any { it.contains("2 条通行密钥") })
        assertFalse(unzip(plain).keys.any { it.startsWith("passkeys/") })
        val (enc, _) = FormatRegistry.exportBytes(listOf(login), FormatId.MONICA_ZIP_ENCRYPTED, "pw")
        val files = unzip(MonicaBackupCrypto.decrypt(enc, "pw"))
        assertEquals(1L, files.getValue("passkeys/passkey_2.json")["boundPasswordId"]!!.jsonPrimitive.long)
    }

    @Test fun nativeToKeePassAndBitwardenPreservesCredentialValues() {
        val items = FormatRegistry.importBytes(nativeFixture(), "backup.zip").items
        for (format in listOf(FormatId.KEEPASS_KDBX, FormatId.BITWARDEN_JSON_ENCRYPTED)) {
            val output = FormatRegistry.exportBytes(items, format, "master").first
            val imported = FormatRegistry.importBytes(output, "vault", format, "master")
            assertEquals(" secret \n ", imported.items.single { it.password.isNotEmpty() }.password)
            assertTrue(imported.items.any { it.passkey?.rpId == "example.com" })
            assertTrue(imported.items.any { it.totp?.counter == 7L })
        }
    }

    @Test fun legacyCsvSupportsHeaderlessRowsMultilineAndExactWhitespace() {
        val data = """{"username":" user ","password":" pass ","website":"https://example.com"}"""
        val row = CsvRecords.row("1", "PASSWORD", "Legacy", data, "line 1\nline 2", "true", "[]", "12", "34")
        for (prefix in listOf("", "id,type,title,data,notes,isFavorite,imagePaths,createdAt,updatedAt\n")) {
            val bytes = (prefix + row).toByteArray()
            assertEquals(FormatId.MONICA_CSV, FormatRegistry.detectFormat(bytes, "legacy.csv"))
            val item = FormatRegistry.importBytes(bytes, "legacy.csv").items.single()
            assertEquals(" user ", item.username); assertEquals(" pass ", item.password)
            assertEquals("line 1\nline 2", item.notes); assertEquals(12L, item.createdAt)
        }
        val oldRow = CsvRecords.row("2", "PASSWORD", "Old", "username: a ;password: b ;website:https://example.com", "", "false", "[]", "0", "0")
        assertEquals(" b ", FormatRegistry.importBytes(oldRow.toByteArray(), "old.csv").items.single().password)
        val custom = """[{"title":"Private","value":" p ","isProtected":true}]"""
        val modern = "name,url,username,password,note,email,phone,custom_fields\n" +
            CsvRecords.row("Modern", "url", " user ", " pass ", "a\nb", "mail", "123", custom)
        val item = FormatRegistry.importBytes(modern.toByteArray(), "m.csv").items.single()
        assertEquals(" pass ", item.password)
        assertTrue(item.customFields.contains(CustomField("Private", " p ", true)))
    }

    @Test fun csvFallbackWorksPerTypeAndDeduplicatesLegacyCopies() {
        val row = CsvRecords.row("9", "NOTE", "CSV Note", "body", "", "false", "[]", "1", "2")
        val bytes = zip("passwords/password_41.json" to login, "backup.csv" to row, "secure_items.csv" to row)
        val imported = FormatRegistry.importBytes(bytes, "backup.zip")
        assertEquals(2, imported.items.size)
        assertEquals("body", imported.items.single { it.type == ItemType.NOTE }.notes)
        val basic = zip("passwords.csv" to "name,url,username,password,note\nx,u, user , pass ,n")
        assertEquals(" pass ", FormatRegistry.importBytes(basic, "backup.zip").items.single().password)
    }

    @Test fun invalidRecordsHaveSafeWarningsAndDeviceCiphertextIsNeverExportedAsPassword() {
        val cipher = "MDK|" + Base64.getEncoder().encodeToString(ByteArray(48))
        val record = Json.parseToJsonElement(login).jsonObject.toMutableMap().apply { put("password", JsonPrimitive(cipher)) }
        val bytes = zip("passwords/password_1.json" to JsonObject(record).toString(),
            "notes/item_2.json" to "{\"do-not-leak\"",
            "passkeys/passkey_3.json" to """{"credentialId":"a","rpId":"example.com","privateKeyAlias":"android-keystore-alias"}""")
        val imported = FormatRegistry.importBytes(bytes, "backup.zip")
        assertTrue(imported.items.isEmpty())
        assertTrue(imported.warnings.any { it.contains("原设备") })
        assertTrue(imported.warnings.any { it.contains("私钥") })
        assertFalse(imported.warnings.joinToString().contains("do-not-leak"))
        // Portable exports explicitly allow literal plaintext that happens to resemble an envelope.
        val portable = zip("database_export.json" to manifest, "passwords/password_1.json" to JsonObject(record).toString())
        assertEquals(cipher, FormatRegistry.importBytes(portable, "portable.zip").items.single().password)
    }

    @Test fun archiveRejectsTraversalDuplicatesInflationAndTruncation() {
        assertThrows(IllegalArgumentException::class.java) { FormatRegistry.importBytes(zip("../passwords/password_1.json" to login), "bad.zip") }
        assertThrows(IllegalArgumentException::class.java) { FormatRegistry.importBytes(zip("passwords/password_1.json" to "x".repeat(MonicaArchive.MAX_ENTRY_BYTES + 1)), "large.zip") }
        val good = zip("passwords/password_1.json" to login)
        assertThrows(IllegalArgumentException::class.java) { FormatRegistry.importBytes(good.copyOf(good.size - 2), "truncated.zip") }
        // ZipOutputStream refuses duplicates, so mutate two equal-length path names in a valid ZIP.
        val duplicate = zip("passwords/password_1.json" to login, "passwords/password_2.json" to login)
        val from = "password_2".toByteArray(); val to = "password_1".toByteArray()
        for (i in 0..duplicate.size - from.size) if (from.indices.all { duplicate[i + it] == from[it] }) to.copyInto(duplicate, i)
        assertThrows(IllegalArgumentException::class.java) { FormatRegistry.importBytes(duplicate, "duplicate.zip") }
        assertThrows(IllegalArgumentException::class.java) { FormatRegistry.importBytes(zip("hello.txt" to "hello"), "other.zip") }
    }

    @Test fun jsonAutoDetectionDoesNotStealOtherFormats() {
        assertEquals(FormatId.MONICA_JSON, FormatRegistry.detectFormat(login.toByteArray(), "entry.json"))
        assertEquals(" secret \n ", FormatRegistry.importBytes(login.toByteArray(), "entry.json").items.single().password)
        val oldNote = """{"id":1,"title":"Old note","itemData":"plain note body","notes":""}""".toByteArray()
        assertEquals("plain note body", FormatRegistry.importBytes(oldNote, "note_1.json").items.single().notes)
        val bw = FormatRegistry.exportBytes(listOf(VaultItem(type = ItemType.LOGIN, title = "test", password = "p")), FormatId.BITWARDEN_JSON).first
        assertEquals(FormatId.BITWARDEN_JSON, FormatRegistry.detectFormat(bw))
        assertEquals(FormatId.CHROME_CSV, FormatRegistry.detectFormat("name,url,username,password,note\nx,u,n,p,n".toByteArray()))
        val proton = "type,name,url,email,username,password,note,totp,createTime,modifyTime,vault\nlogin,name,url,email,user,pass,note,,,0,vault"
        assertEquals(FormatId.PROTON_PASS_CSV, FormatRegistry.detectFormat(proton.toByteArray()))
        assertThrows(IllegalArgumentException::class.java) { FormatRegistry.importBytes("{bad-json-with-secret".toByteArray(), "entry.json", FormatId.MONICA_JSON) }
    }
}
