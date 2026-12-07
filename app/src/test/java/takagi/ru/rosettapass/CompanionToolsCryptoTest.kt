package takagi.ru.rosettapass

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.model.OtpCredential
import takagi.ru.rosettapass.model.OtpType
import takagi.ru.rosettapass.model.VaultItem
import takagi.ru.rosettapass.state.EncryptedShareSnippet
import takagi.ru.rosettapass.state.ShamirSecretSharing

class CompanionToolsCryptoTest {

    @Test
    fun shamirSplitAndCombineAllSubsets() {
        val secret = "MonicaPass主密码-CorrectHorseBatteryStaple-2026!".toByteArray(Charsets.UTF_8)
        val shares = ShamirSecretSharing.split(secret, totalShares = 5, threshold = 3)
        assertEquals(5, shares.size)
        shares.forEachIndexed { idx, share ->
            assertEquals(idx + 1, share.index)
            assertEquals(3, share.threshold)
            assertEquals(5, share.total)
            assertTrue(share.token.startsWith("rp-sss-v1:${idx + 1}:3:5:"))
        }

        // Any 3-share subset must reconstruct exact bytes
        val subsets = listOf(
            listOf(shares[0], shares[1], shares[2]),
            listOf(shares[0], shares[2], shares[4]),
            listOf(shares[1], shares[3], shares[4]),
            listOf(shares[4], shares[0], shares[3])
        )
        subsets.forEach { subset ->
            val recovered = ShamirSecretSharing.combine(subset.map { it.token })
            assertArrayEquals(secret, recovered)
        }
    }

    @Test
    fun shamirRejectsInsufficientOrTamperedShares() {
        val secret = "recovery-key-999".toByteArray(Charsets.UTF_8)
        val shares = ShamirSecretSharing.split(secret, totalShares = 3, threshold = 2)

        // Insufficient (duplicate share counts as 1)
        try {
            ShamirSecretSharing.combine(listOf(shares[0].token, shares[0].token))
            fail("Expected failure for duplicate shares")
        } catch (_: IllegalArgumentException) {
        }

        // Tampered payload fails CRC32
        val parts = shares[1].token.split(':')
        val flippedChar = if (parts[4].last() == 'A') 'B' else 'A'
        val tampered = parts.take(4).joinToString(":") + ":" + parts[4].dropLast(1) + flippedChar
        try {
            ShamirSecretSharing.combine(listOf(shares[0].token, tampered))
            fail("Expected CRC32 failure for tampered share")
        } catch (_: Exception) {
        }
    }

    @Test
    fun encryptedShareSnippetRoundTripAndTamperRejection() {
        val item = VaultItem(
            id = "orig-1",
            type = ItemType.LOGIN,
            title = "Home Wi-Fi & NAS",
            username = "admin",
            password = "S3cur3#Passphrase!",
            urls = listOf("https://nas.local"),
            notes = "备用账号",
            folder = "Family",
            tags = listOf("home", "shared"),
            totp = OtpCredential(
                secret = "JBSWY3DPEHPK3PXP",
                issuer = "Synology",
                accountName = "admin",
                period = 30,
                digits = 6,
                algorithm = "SHA1",
                otpType = OtpType.TOTP
            )
        )

        val token = EncryptedShareSnippet.encrypt(listOf(item), "temp-2026")
        assertTrue(token.startsWith("rp-share-v1:"))

        val decrypted = EncryptedShareSnippet.decrypt(token, "temp-2026")
        assertEquals(1, decrypted.size)
        val out = decrypted.single()
        assertEquals(item.title, out.title)
        assertEquals(item.username, out.username)
        assertEquals(item.password, out.password)
        assertEquals(item.urls, out.urls)
        assertEquals(item.notes, out.notes)
        assertEquals(item.folder, out.folder)
        assertEquals(item.tags, out.tags)
        assertEquals(item.totp?.secret, out.totp?.secret)
        assertEquals(item.totp?.issuer, out.totp?.issuer)

        // Wrong passphrase must fail
        try {
            EncryptedShareSnippet.decrypt(token, "wrong-pass")
            fail("Expected failure with wrong passphrase")
        } catch (_: IllegalStateException) {
        }
    }
}
