package takagi.ru.rosettapass

import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.codec.cxf.CxfCredentialCodec
import takagi.ru.rosettapass.codec.passkey.CxfPasskeyMaterial
import takagi.ru.rosettapass.model.*
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class FormatRoundTripTest {

    private fun generateSampleEs256Passkey(): PasskeyCredential {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val pair = kpg.generateKeyPair()
        val pkcs8 = pair.private.encoded
        val material = requireNotNull(CxfPasskeyMaterial.decode(pkcs8))
        val credId = CxfCredentialCodec.base64Url(ByteArray(16) { (it + 1).toByte() })
        val userHandle = CxfCredentialCodec.base64Url("user-handle-42".toByteArray())
        return PasskeyCredential(
            credentialId = credId,
            rpId = "example.com",
            rpName = "Example",
            username = "alice@example.com",
            userDisplayName = "Alice",
            userHandle = userHandle,
            privateKeyPkcs8Base64Url = CxfCredentialCodec.base64Url(pkcs8),
            algorithm = material.algorithm,
            cosePublicKey = material.cosePublicKey,
            signCount = 0L
        )
    }

    private fun sampleItems(): List<VaultItem> = listOf(
        VaultItem(
            type = ItemType.LOGIN,
            title = "GitHub",
            folder = "Work/Dev",
            favorite = true,
            urls = listOf("https://github.com/login"),
            username = "alice",
            password = " s3cr3t P@ss! ",
            totp = OtpCredential(secret = "JBSWY3DPEHPK3PXP", issuer = "GitHub", accountName = "alice"),
            passkey = generateSampleEs256Passkey(),
            notes = "Primary dev account\nLine 2"
        ),
        VaultItem(
            type = ItemType.NOTE,
            title = "Recovery Codes",
            folder = "Security",
            notes = "code-1111\ncode-2222"
        )
    )

    @Test
    fun cxfToKdbxToBitwardenEncryptedToCxfRoundTrip() {
        val original = sampleItems()

        // 1. Export as CXF 1.0 JSON
        val (cxfBytes, _) = FormatRegistry.exportBytes(original, FormatId.CXF_JSON)
        assertEquals(FormatId.CXF_JSON, FormatRegistry.detectFormat(cxfBytes, "export.cxf.json"))

        // 2. Import from CXF 1.0 JSON
        val fromCxf = FormatRegistry.importBytes(cxfBytes, "export.cxf.json")
        assertEquals(2, fromCxf.items.size)
        val cxfLogin = fromCxf.items.first { it.type == ItemType.LOGIN }
        assertEquals("GitHub", cxfLogin.title)
        assertEquals(" s3cr3t P@ss! ", cxfLogin.password)
        assertNotNull(cxfLogin.totp)
        assertEquals("JBSWY3DPEHPK3PXP", cxfLogin.totp?.secret)
        assertNotNull(cxfLogin.passkey)
        assertEquals("example.com", cxfLogin.passkey?.rpId)

        // 3. Convert CXF -> KeePass KDBX4 (preserving whitespace password, TOTP & Passkey!)
        val (kdbxBytes, _) = FormatRegistry.exportBytes(fromCxf.items, FormatId.KEEPASS_KDBX, password = "master-kdbx-password")
        assertEquals(FormatId.KEEPASS_KDBX, FormatRegistry.detectFormat(kdbxBytes, "vault.kdbx"))
        assertTrue(FormatRegistry.requiresPasswordToImport(kdbxBytes, FormatId.KEEPASS_KDBX))

        val fromKdbx = FormatRegistry.importBytes(kdbxBytes, "vault.kdbx", password = "master-kdbx-password")
        assertEquals(2, fromKdbx.items.size)
        val kdbxLogin = fromKdbx.items.first { it.type == ItemType.LOGIN }
        assertEquals(" s3cr3t P@ss! ", kdbxLogin.password)
        assertEquals("JBSWY3DPEHPK3PXP", kdbxLogin.totp?.secret)
        assertEquals("example.com", kdbxLogin.passkey?.rpId)

        // 4. Convert KDBX4 -> Bitwarden Encrypted JSON -> Import back
        val (bwEncBytes, _) = FormatRegistry.exportBytes(fromKdbx.items, FormatId.BITWARDEN_JSON_ENCRYPTED, password = "bw-export-password")
        assertEquals(FormatId.BITWARDEN_JSON_ENCRYPTED, FormatRegistry.detectFormat(bwEncBytes, "bw.json"))
        assertTrue(FormatRegistry.requiresPasswordToImport(bwEncBytes, FormatId.BITWARDEN_JSON_ENCRYPTED))

        val fromBw = FormatRegistry.importBytes(bwEncBytes, "bw.json", password = "bw-export-password")
        assertEquals(2, fromBw.items.size)
        val bwLogin = fromBw.items.first { it.type == ItemType.LOGIN }
        assertEquals("GitHub", bwLogin.title)
        assertEquals(" s3cr3t P@ss! ", bwLogin.password)
        assertEquals("JBSWY3DPEHPK3PXP", bwLogin.totp?.secret)
        assertEquals("example.com", bwLogin.passkey?.rpId)
    }

    @Test
    fun csvDialectsCrossConversion() {
        val chromeCsv = """
            name,url,username,password,note
            Example,https://example.com,bob,"p,a""ss",hello
        """.trimIndent().toByteArray(Charsets.UTF_8)

        assertEquals(FormatId.CHROME_CSV, FormatRegistry.detectFormat(chromeCsv, "chrome.csv"))
        val bundle = FormatRegistry.importBytes(chromeCsv, "chrome.csv")
        assertEquals(1, bundle.items.size)
        assertEquals("p,a\"ss", bundle.items[0].password)

        // Export to 1Password CSV -> import -> Export to Bitwarden CSV -> import
        val (opBytes, _) = FormatRegistry.exportBytes(bundle.items, FormatId.ONEPASSWORD_CSV)
        assertEquals(FormatId.ONEPASSWORD_CSV, FormatRegistry.detectFormat(opBytes, "1p.csv"))
        val fromOp = FormatRegistry.importBytes(opBytes, "1p.csv")
        assertEquals("p,a\"ss", fromOp.items[0].password)

        val (bwCsvBytes, _) = FormatRegistry.exportBytes(fromOp.items, FormatId.BITWARDEN_CSV)
        assertEquals(FormatId.BITWARDEN_CSV, FormatRegistry.detectFormat(bwCsvBytes, "bw.csv"))
        val fromBwCsv = FormatRegistry.importBytes(bwCsvBytes, "bw.csv")
        assertEquals("bob", fromBwCsv.items[0].username)
        assertEquals("p,a\"ss", fromBwCsv.items[0].password)
    }

    @Test
    fun otpFormatsAndSteamMaFile() {
        val secretB64 = Base64.getEncoder().encodeToString("12345678901234567890".toByteArray())
        val maFile = """{"shared_secret":"$secretB64","account_name":"gaben"}""".toByteArray(Charsets.UTF_8)
        assertEquals(FormatId.STEAM_MAFILE, FormatRegistry.detectFormat(maFile, "steam.maFile"))
        val fromSteam = FormatRegistry.importBytes(maFile, "steam.maFile")
        assertEquals(1, fromSteam.items.size)
        assertEquals(OtpType.STEAM, fromSteam.items[0].totp?.otpType)

        // Steam -> Aegis JSON -> OTP URI TXT
        val (aegisBytes, _) = FormatRegistry.exportBytes(fromSteam.items, FormatId.AEGIS_JSON)
        assertEquals(FormatId.AEGIS_JSON, FormatRegistry.detectFormat(aegisBytes, "aegis.json"))
        val fromAegis = FormatRegistry.importBytes(aegisBytes, "aegis.json")
        assertEquals(OtpType.STEAM, fromAegis.items[0].totp?.otpType)

        val (txtBytes, _) = FormatRegistry.exportBytes(fromAegis.items, FormatId.OTP_URI_TXT)
        assertEquals(FormatId.OTP_URI_TXT, FormatRegistry.detectFormat(txtBytes, "otp.txt"))
        val fromTxt = FormatRegistry.importBytes(txtBytes, "otp.txt")
        assertEquals(1, fromTxt.items.size)
        assertEquals(OtpType.STEAM, fromTxt.items[0].totp?.otpType)
    }

    @Test
    fun compatibilityForecastReportsDowngrades() {
        val items = sampleItems()
        val chromeForecast = FormatRegistry.forecastCompatibility(items, FormatId.CHROME_CSV, isZh = false)
        assertEquals(1, chromeForecast.exportableCount)
        assertEquals(1, chromeForecast.skippedCount)
        assertTrue(chromeForecast.warnings.any { it.contains("Passkey", ignoreCase = true) })
        assertTrue(chromeForecast.warnings.any { it.contains("TOTP", ignoreCase = true) })
    }

    @Test
    fun onePassword1PuxFullRoundTrip() {
        val items = listOf(
            VaultItem(
                type = ItemType.LOGIN,
                title = "Fastmail",
                folder = "Work",
                favorite = true,
                urls = listOf("https://www.fastmail.com", "https://app.fastmail.com"),
                username = "alice@fastmail.com",
                password = "my-1pux-password!",
                totp = OtpCredential(secret = "JBSWY3DPEHPK3PXP", issuer = "Fastmail", accountName = "alice"),
                notes = "Main email account",
                customFields = listOf(
                    CustomField("PIN", "8492", isHidden = true),
                    CustomField("Support ID", "FM-9921", isHidden = false)
                )
            ),
            VaultItem(
                type = ItemType.CARD,
                title = "Visa Sapphire",
                folder = "Finance",
                card = CardCredential(
                    cardholderName = "Alice Doe",
                    brand = "Visa",
                    number = "4111111111111111",
                    expMonth = "08",
                    expYear = "2029",
                    code = "321"
                ),
                notes = "Travel card"
            ),
            VaultItem(
                type = ItemType.NOTE,
                title = "SSH Backup",
                folder = "Work",
                notes = "Backup passphrase stored safely"
            )
        )

        // Export -> .1pux ZIP
        val (puxBytes, warnings) = FormatRegistry.exportBytes(items, FormatId.ONEPASSWORD_1PUX)
        assertTrue(warnings.isEmpty())
        assertEquals(FormatId.ONEPASSWORD_1PUX, FormatRegistry.detectFormat(puxBytes, "export.1pux"))
        assertFalse(FormatRegistry.requiresPasswordToImport(puxBytes, FormatId.ONEPASSWORD_1PUX))

        // Import back from .1pux ZIP
        val decoded = FormatRegistry.importBytes(puxBytes, "export.1pux")
        assertEquals(3, decoded.items.size)

        val login = decoded.items.first { it.type == ItemType.LOGIN }
        assertEquals("Fastmail", login.title)
        assertEquals("Work", login.folder)
        assertTrue(login.favorite)
        assertEquals("alice@fastmail.com", login.username)
        assertEquals("my-1pux-password!", login.password)
        assertEquals("JBSWY3DPEHPK3PXP", login.totp?.secret)
        assertEquals(2, login.urls.size)
        assertEquals(2, login.customFields.size)
        assertTrue(login.customFields.any { it.name == "PIN" && it.value == "8492" && it.isHidden })

        val card = decoded.items.first { it.type == ItemType.CARD }
        assertEquals("Finance", card.folder)
        assertEquals("4111111111111111", card.card?.number)
        assertEquals("08", card.card?.expMonth)
        assertEquals("2029", card.card?.expYear)
        assertEquals("321", card.card?.code)

        val note = decoded.items.first { it.type == ItemType.NOTE }
        assertEquals("SSH Backup", note.title)
        assertEquals("Backup passphrase stored safely", note.notes)

        // Chain: .1pux -> Bitwarden JSON -> back
        val (bwBytes, _) = FormatRegistry.exportBytes(decoded.items, FormatId.BITWARDEN_JSON)
        val fromBw = FormatRegistry.importBytes(bwBytes, "bw.json")
        assertEquals(3, fromBw.items.size)
    }
}
