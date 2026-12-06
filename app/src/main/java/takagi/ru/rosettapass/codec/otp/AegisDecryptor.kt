package takagi.ru.rosettapass.codec.otp

import com.lambdaworks.crypto.SCrypt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Reused from Monica: Aegis Scrypt + AES-GCM encrypted backup decryptor. */
class AegisDecryptor {
    companion object {
        private val lenientJson = Json { ignoreUnknownKeys = true }
        private const val SCRYPT_N = 32768
        private const val SCRYPT_R = 8
        private const val SCRYPT_P = 1
        private const val SCRYPT_KEY_LENGTH = 32
        private const val GCM_TAG_LENGTH = 128
    }

    data class KeyParams(val nonce: String, val tag: String)

    fun decryptMasterKey(
        password: String,
        salt: String,
        keyParams: KeyParams,
        encryptedKey: String,
        n: Int = SCRYPT_N,
        r: Int = SCRYPT_R,
        p: Int = SCRYPT_P
    ): ByteArray {
        require(n in 2..262144 && (n and (n - 1)) == 0 && r in 1..32 && p in 1..16 &&
            128L * n * r <= 268435456L && n.toLong() * r * p <= 16777216L) { "Aegis Scrypt exceeds supported resource limits" }
        val saltBytes = hexToBytes(salt)
        val nonce = hexToBytes(keyParams.nonce)
        val tag = hexToBytes(keyParams.tag)
        val encrypted = hexToBytes(encryptedKey)
        require(saltBytes.size in 16..64 && nonce.size == 12 && tag.size == 16 && encrypted.size == 32) { "Invalid Aegis key slot" }
        val passwordBytes = password.toByteArray(Charsets.UTF_8)
        val derivedKey = try { SCrypt.scrypt(passwordBytes, saltBytes, n, r, p, SCRYPT_KEY_LENGTH) }
            finally { passwordBytes.fill(0) }
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(derivedKey, "AES"), GCMParameterSpec(GCM_TAG_LENGTH, nonce))
            cipher.doFinal(encrypted + tag)
        } finally { derivedKey.fill(0) }
    }

    fun decryptWithKeyBase64(key: ByteArray, keyParams: KeyParams, encryptedData: String): ByteArray {
        val cipherTextWithTag = Base64.getDecoder().decode(encryptedData) + hexToBytes(keyParams.tag)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_LENGTH, hexToBytes(keyParams.nonce)))
        return cipher.doFinal(cipherTextWithTag)
    }

    fun isEncryptedAegisFile(jsonContent: String): Boolean = runCatching {
        val root = lenientJson.parseToJsonElement(jsonContent.removePrefix("\uFEFF")).jsonObject
        val header = root["header"]?.jsonObject ?: return false
        val db = root["db"]
        header["slots"] != null && db is JsonPrimitive && db.isString
    }.getOrDefault(false)

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        require(clean.length % 2 == 0 && clean.all { it.digitToIntOrNull(16) != null }) { "Invalid Aegis hexadecimal field" }
        return ByteArray(clean.length / 2) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }
}
