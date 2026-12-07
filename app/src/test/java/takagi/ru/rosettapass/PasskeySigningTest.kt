package takagi.ru.rosettapass

import org.junit.Assert.*
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import takagi.ru.rosettapass.codec.*
import takagi.ru.rosettapass.codec.passkey.*
import takagi.ru.rosettapass.model.*

/** Verifies exported private keys against the public key retained by a simulated relying party.
 * This is a cryptographic test, not a browser/provider registration or sign-in acceptance test. */
class PasskeySigningTest {
    @Test fun migratedKeysStillSignForOriginalPublicKey() {
        for((keyType, alg, signatureName) in listOf(Triple("EC", -7, "SHA256withECDSA"), Triple("RSA", -257, "SHA256withRSA"), Triple("Ed25519", -8, "Ed25519"))) {
            val generator = KeyPairGenerator.getInstance(keyType)
            if(keyType == "EC") generator.initialize(ECGenParameterSpec("secp256r1"))
            if(keyType == "RSA") generator.initialize(2048)
            val pair = generator.generateKeyPair()
            val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(pair.private.encoded)
            val passkey = PasskeyCredential("AQIDBA", "example.invalid", username = "synthetic", userHandle = "dXNlcg",
                privateKeyPkcs8Base64Url = secret, algorithm = alg)
            val item = VaultItem(type = ItemType.PASSKEY, title = "Synthetic", passkey = passkey)
            val formats = listOf(FormatId.CXF_JSON, FormatId.KEEPASS_KDBX, FormatId.MONICA_ZIP_ENCRYPTED) + if(alg == -7) listOf(FormatId.BITWARDEN_JSON) else emptyList()
            for(format in formats) {
                val output = ConversionAudit.exportVerified(listOf(item), format, "test-only-master")
                val migrated = FormatRegistry.importBytes(output.bytes, "fixture.${format.defaultExtension}", format, "test-only-master").items.single().passkey!!
                assertEquals(passkey.credentialId, migrated.credentialId)
                assertEquals(passkey.rpId, migrated.rpId)
                val decoded = requireNotNull(PasskeyPrivateKeySupport.decodeFlexiblePrivateKey(migrated.privateKeyPkcs8Base64Url))
                try {
                    val challenge = ByteArray(32).also(java.security.SecureRandom()::nextBytes)
                    val signer = Signature.getInstance(signatureName).apply { initSign(decoded.privateKey); update(challenge) }
                    val signature = signer.sign()
                    assertTrue("Migrated key must match original public key: $format/$keyType",
                        Signature.getInstance(signatureName).apply { initVerify(pair.public); update(challenge) }.verify(signature))
                    challenge[0] = (challenge[0].toInt() xor 1).toByte()
                    assertFalse(Signature.getInstance(signatureName).apply { initVerify(pair.public); update(challenge) }.verify(signature))
                } finally { decoded.pkcs8Bytes.fill(0); output.bytes.fill(0) }
            }
        }
    }
}
