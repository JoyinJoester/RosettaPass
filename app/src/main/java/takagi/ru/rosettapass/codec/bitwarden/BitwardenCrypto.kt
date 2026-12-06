package takagi.ru.rosettapass.codec.bitwarden

import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import com.lambdapioneer.argon2kt.Argon2Version
import kotlinx.coroutines.CancellationException
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.generators.PKCS5S2ParametersGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.params.KeyParameter
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Bitwarden encryption core reused from Monica (pure JVM + Argon2Kt fallback, no Rust JNI needed).
 */
object BitwardenCrypto {
    const val CIPHER_TYPE_AES_CBC = 0
    const val CIPHER_TYPE_AES_CBC_HMAC = 2
    private const val AES_KEY_SIZE = 32
    private const val MAC_KEY_SIZE = 32
    private const val IV_SIZE = 16
    private val nativeArgon2 by lazy { runCatching { Argon2Kt() }.getOrNull() }

    data class SymmetricCryptoKey(
        val encKey: ByteArray,
        val macKey: ByteArray
    ) {
        init {
            require(encKey.size == AES_KEY_SIZE) { "encKey must be 32 bytes" }
            require(macKey.size == MAC_KEY_SIZE) { "macKey must be 32 bytes" }
        }

        fun clear() {
            encKey.fill(0)
            macKey.fill(0)
        }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is SymmetricCryptoKey) return false
            return encKey.contentEquals(other.encKey) && macKey.contentEquals(other.macKey)
        }

        override fun hashCode(): Int = 31 * encKey.contentHashCode() + macKey.contentHashCode()
    }

    data class ParsedCipherString(
        val type: Int,
        val iv: ByteArray,
        val data: ByteArray,
        val mac: ByteArray?
    )

    fun deriveMasterKeyPbkdf2(password: String, salt: String, iterations: Int = 600_000): ByteArray {
        val passwordBytes = password.toByteArray(StandardCharsets.UTF_8)
        val saltBytes = salt.toByteArray(StandardCharsets.UTF_8)
        return try {
            val generator = PKCS5S2ParametersGenerator(SHA256Digest())
            generator.init(passwordBytes, saltBytes, iterations)
            (generator.generateDerivedMacParameters(AES_KEY_SIZE * 8) as KeyParameter).key
        } finally {
            passwordBytes.fill(0)
            saltBytes.fill(0)
        }
    }

    fun deriveMasterKeyArgon2(
        password: String,
        salt: String,
        iterations: Int = 3,
        memory: Int = 64,
        parallelism: Int = 4
    ): ByteArray {
        val passwordBytes = password.toByteArray(StandardCharsets.UTF_8)
        val saltBytes = salt.toByteArray(StandardCharsets.UTF_8)
        val saltHash = MessageDigest.getInstance("SHA-256").digest(saltBytes)
        val memoryKiB = Math.multiplyExact(memory, 1024)
        return try {
            try {
                val argon2 = nativeArgon2 ?: throw UnsatisfiedLinkError("Argon2Kt unavailable")
                val passwordBuffer = ByteBuffer.allocateDirect(passwordBytes.size).apply {
                    put(passwordBytes); flip()
                }
                val saltBuffer = ByteBuffer.allocateDirect(saltHash.size).apply {
                    put(saltHash); flip()
                }
                try {
                    val result = argon2.hash(
                        mode = Argon2Mode.ARGON2_ID,
                        password = passwordBuffer,
                        salt = saltBuffer,
                        tCostInIterations = iterations,
                        mCostInKibibyte = memoryKiB,
                        parallelism = parallelism,
                        hashLengthInBytes = AES_KEY_SIZE,
                        version = Argon2Version.V13
                    )
                    result.rawHashAsByteArray()
                } finally {
                    wipeBuffer(passwordBuffer)
                    wipeBuffer(saltBuffer)
                }
            } catch (error: Throwable) {
                if (error is CancellationException || error is ThreadDeath) throw error
                val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                    .withSalt(saltHash)
                    .withIterations(iterations)
                    .withMemoryAsKB(memoryKiB)
                    .withParallelism(parallelism)
                    .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                    .build()
                val gen = Argon2BytesGenerator()
                gen.init(params)
                ByteArray(AES_KEY_SIZE).also { gen.generateBytes(passwordBytes, it) }
            }
        } finally {
            passwordBytes.fill(0)
            saltBytes.fill(0)
            saltHash.fill(0)
        }
    }

    private fun wipeBuffer(buffer: ByteBuffer) {
        if (buffer.isReadOnly) return
        val dup = buffer.duplicate()
        dup.clear()
        while (dup.hasRemaining()) dup.put(0.toByte())
    }

    fun stretchMasterKey(masterKey: ByteArray): SymmetricCryptoKey {
        val encKey = hkdfExpand(masterKey, "enc".toByteArray(StandardCharsets.UTF_8), AES_KEY_SIZE)
        val macKey = hkdfExpand(masterKey, "mac".toByteArray(StandardCharsets.UTF_8), MAC_KEY_SIZE)
        return SymmetricCryptoKey(encKey, macKey)
    }

    private fun hkdfExpand(prk: ByteArray, info: ByteArray, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        val hashLen = 32
        val n = (length + hashLen - 1) / hashLen
        val output = ByteArray(length)
        var t = ByteArray(0)
        var pos = 0
        for (i in 1..n) {
            val prev = t
            mac.reset()
            mac.update(prev)
            mac.update(info)
            mac.update(i.toByte())
            t = mac.doFinal()
            if (prev.isNotEmpty()) prev.fill(0)
            val copyLen = minOf(hashLen, length - pos)
            System.arraycopy(t, 0, output, pos, copyLen)
            pos += copyLen
        }
        t.fill(0)
        return output
    }

    fun decrypt(parsed: ParsedCipherString, key: SymmetricCryptoKey): ByteArray {
        if (parsed.mac != null) {
            val computed = computeMac(parsed.iv, parsed.data, key.macKey)
            try {
                if (!MessageDigest.isEqual(computed, parsed.mac)) {
                    throw SecurityException("Wrong password or corrupted Bitwarden JSON (MAC mismatch)")
                }
            } finally {
                computed.fill(0)
            }
        }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key.encKey, "AES"), IvParameterSpec(parsed.iv))
        return cipher.doFinal(parsed.data)
    }

    fun encrypt(plaintext: ByteArray, key: SymmetricCryptoKey): String {
        val iv = ByteArray(IV_SIZE).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.encKey, "AES"), IvParameterSpec(iv))
        val encrypted = cipher.doFinal(plaintext)
        val mac = computeMac(iv, encrypted, key.macKey)
        return try {
            val enc = Base64.getEncoder()
            "$CIPHER_TYPE_AES_CBC_HMAC.${enc.encodeToString(iv)}|${enc.encodeToString(encrypted)}|${enc.encodeToString(mac)}"
        } finally {
            iv.fill(0); encrypted.fill(0); mac.fill(0)
        }
    }

    fun encryptString(plaintext: String, key: SymmetricCryptoKey): String {
        val bytes = plaintext.toByteArray(StandardCharsets.UTF_8)
        return try { encrypt(bytes, key) } finally { bytes.fill(0) }
    }

    private fun computeMac(iv: ByteArray, data: ByteArray, macKey: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(macKey, "HmacSHA256"))
        mac.update(iv)
        mac.update(data)
        return mac.doFinal()
    }
}
