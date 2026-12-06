package takagi.ru.rosettapass.codec.otp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Reused from Monica: Stratum / Authenticator Pro backup decryptor. */
class StratumDecryptor {
    enum class StratumFileType { MODERN_ENCRYPTED, LEGACY_ENCRYPTED, UNENCRYPTED, NOT_STRATUM }

    companion object {
        private val lenientJson = Json { ignoreUnknownKeys = true }
        private val MODERN_HEADER = "AUTHENTICATORPRO".toByteArray(StandardCharsets.UTF_8)
        private val LEGACY_HEADER = "AuthenticatorPro".toByteArray(StandardCharsets.UTF_8)
        private const val KEY_LENGTH_BYTES = 32
    }

    fun detectFileType(data: ByteArray): StratumFileType {
        if (data.size >= MODERN_HEADER.size && data.copyOfRange(0, MODERN_HEADER.size).contentEquals(MODERN_HEADER)) {
            return StratumFileType.MODERN_ENCRYPTED
        }
        if (data.size >= LEGACY_HEADER.size && data.copyOfRange(0, LEGACY_HEADER.size).contentEquals(LEGACY_HEADER)) {
            return StratumFileType.LEGACY_ENCRYPTED
        }
        if (looksLikeUnencryptedStratumJson(data)) return StratumFileType.UNENCRYPTED
        return StratumFileType.NOT_STRATUM
    }

    fun requiresPassword(data: ByteArray): Boolean = detectFileType(data) in setOf(
        StratumFileType.MODERN_ENCRYPTED, StratumFileType.LEGACY_ENCRYPTED
    )

    fun decrypt(data: ByteArray, password: String): String = when (detectFileType(data)) {
        StratumFileType.MODERN_ENCRYPTED -> decryptModern(data, password)
        StratumFileType.LEGACY_ENCRYPTED -> decryptLegacy(data, password)
        StratumFileType.UNENCRYPTED -> data.toString(Charsets.UTF_8)
        StratumFileType.NOT_STRATUM -> throw IllegalArgumentException("Not a valid Stratum backup")
    }

    private fun looksLikeUnencryptedStratumJson(data: ByteArray): Boolean = runCatching {
        val root = lenientJson
            .parseToJsonElement(data.toString(Charsets.UTF_8).removePrefix("\uFEFF")).jsonObject
        root["Authenticators"]?.jsonArray != null
    }.getOrDefault(false)

    private fun decryptModern(data: ByteArray, password: String): String {
        val offsetSalt = MODERN_HEADER.size
        val offsetIv = offsetSalt + 16
        val offsetPayload = offsetIv + 12
        require(data.size > offsetPayload + 16) { "Invalid modern encrypted Stratum file" }
        val salt = data.copyOfRange(offsetSalt, offsetIv)
        val iv = data.copyOfRange(offsetIv, offsetPayload)
        val payload = data.copyOfRange(offsetPayload, data.size)
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withParallelism(4)
            .withIterations(3)
            .withMemoryAsKB(65536)
            .withSalt(salt)
            .build()
        val key = ByteArray(KEY_LENGTH_BYTES).also {
            Argon2BytesGenerator().apply { init(params); generateBytes(password.toByteArray(Charsets.UTF_8), it) }
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return cipher.doFinal(payload).toString(Charsets.UTF_8)
    }

    private fun decryptLegacy(data: ByteArray, password: String): String {
        val offsetSalt = LEGACY_HEADER.size
        val offsetIv = offsetSalt + 20
        val offsetPayload = offsetIv + 16
        require(data.size > offsetPayload) { "Invalid legacy encrypted Stratum file" }
        val salt = data.copyOfRange(offsetSalt, offsetIv)
        val iv = data.copyOfRange(offsetIv, offsetPayload)
        val payload = data.copyOfRange(offsetPayload, data.size)
        val spec = PBEKeySpec(password.toCharArray(), salt, 64000, KEY_LENGTH_BYTES * 8)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(payload).toString(Charsets.UTF_8)
    }
}
