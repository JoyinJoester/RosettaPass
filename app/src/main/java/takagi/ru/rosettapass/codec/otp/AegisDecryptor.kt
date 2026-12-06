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
        val derivedKey = SCrypt.scrypt(
            password.toByteArray(Charsets.UTF_8),
            hexToBytes(salt),
            n, r, p, SCRYPT_KEY_LENGTH
        )
        val cipherTextWithTag = hexToBytes(encryptedKey) + hexToBytes(keyParams.tag)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(derivedKey, "AES"), GCMParameterSpec(GCM_TAG_LENGTH, hexToBytes(keyParams.nonce)))
        return cipher.doFinal(cipherTextWithTag)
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
        return ByteArray(clean.length / 2) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }
}
