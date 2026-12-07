package takagi.ru.rosettapass.state

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.model.OtpCredential
import takagi.ru.rosettapass.model.OtpType
import takagi.ru.rosettapass.model.VaultItem
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Compact password-protected offline share token (`rp-share-v1:...`)
 * using PBKDF2-HMAC-SHA256 (210,000 iterations) + AES-256-GCM + GZIP.
 * Safe to copy through chat apps or scan via QR, then import into MonicaPass.
 */
object EncryptedShareSnippet {
    private const val PREFIX = "rp-share-v1:"
    private const val ITERATIONS = 210_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private val rng = SecureRandom()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    @Serializable
    private data class ShareEnvelope(val items: List<ShareRecord>)

    @Serializable
    private data class ShareRecord(
        val type: String = "LOGIN",
        val title: String = "",
        val username: String = "",
        val password: String = "",
        val urls: List<String> = emptyList(),
        val notes: String = "",
        val folder: String = "",
        val tags: List<String> = emptyList(),
        val totpSecret: String? = null,
        val totpIssuer: String? = null,
        val totpAccount: String? = null,
        val totpPeriod: Int? = null,
        val totpDigits: Int? = null,
        val totpAlgorithm: String? = null,
        val totpType: String? = null
    )

    fun encrypt(items: List<VaultItem>, passphrase: String): String {
        require(items.isNotEmpty()) { "至少选择 1 条记录 / Select at least 1 record" }
        require(passphrase.length >= 4) { "临时口令至少 4 位 / Passphrase must be at least 4 characters" }

        val envelope = ShareEnvelope(
            items = items.map { item ->
                ShareRecord(
                    type = item.type.name,
                    title = item.title,
                    username = item.username,
                    password = item.password,
                    urls = item.urls,
                    notes = item.notes,
                    folder = item.folder,
                    tags = item.tags,
                    totpSecret = item.totp?.secret,
                    totpIssuer = item.totp?.issuer?.takeIf(String::isNotBlank),
                    totpAccount = item.totp?.accountName?.takeIf(String::isNotBlank),
                    totpPeriod = item.totp?.period?.takeIf { it != 30 },
                    totpDigits = item.totp?.digits?.takeIf { it != 6 },
                    totpAlgorithm = item.totp?.algorithm?.takeIf { it != "SHA1" },
                    totpType = item.totp?.otpType?.name?.takeIf { it != "TOTP" }
                )
            }
        )

        val plainBytes = gzip(json.encodeToString(envelope).toByteArray(Charsets.UTF_8))
        val salt = ByteArray(SALT_BYTES).also(rng::nextBytes)
        val iv = ByteArray(IV_BYTES).also(rng::nextBytes)
        val keyBytes = deriveKey(passphrase, salt)

        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(PREFIX.toByteArray(Charsets.US_ASCII))
            val ciphertext = cipher.doFinal(plainBytes)
            val packed = ByteBuffer.allocate(SALT_BYTES + IV_BYTES + ciphertext.size)
                .put(salt)
                .put(iv)
                .put(ciphertext)
                .array()
            return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(packed)
        } finally {
            plainBytes.fill(0)
            keyBytes.fill(0)
        }
    }

    fun decrypt(token: String, passphrase: String): List<VaultItem> {
        val trimmed = token.trim()
        require(trimmed.startsWith(PREFIX)) { "密文格式无效，应以 rp-share-v1: 开头 / Invalid token format" }
        require(passphrase.isNotEmpty()) { "请输入口令 / Enter passphrase" }

        val packed = runCatching { Base64.getUrlDecoder().decode(trimmed.removePrefix(PREFIX)) }
            .getOrElse { error("密文编码损坏 / Corrupted share token") }
        require(packed.size > SALT_BYTES + IV_BYTES + 16) { "密文长度不完整 / Truncated share token" }

        val salt = packed.copyOfRange(0, SALT_BYTES)
        val iv = packed.copyOfRange(SALT_BYTES, SALT_BYTES + IV_BYTES)
        val ciphertext = packed.copyOfRange(SALT_BYTES + IV_BYTES, packed.size)
        val keyBytes = deriveKey(passphrase, salt)

        var plainBytes: ByteArray? = null
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(PREFIX.toByteArray(Charsets.US_ASCII))
            val compressed = runCatching { cipher.doFinal(ciphertext) }
                .getOrElse { error("解密失败：口令错误或密文已被篡改 / Decryption failed: wrong passphrase or tampered data") }
            plainBytes = gunzip(compressed)
            val envelope = json.decodeFromString<ShareEnvelope>(plainBytes.toString(Charsets.UTF_8))
            return envelope.items.map { rec ->
                val type = runCatching { ItemType.valueOf(rec.type) }.getOrDefault(ItemType.LOGIN)
                val otp = rec.totpSecret?.takeIf(String::isNotBlank)?.let { secret ->
                    OtpCredential(
                        secret = secret,
                        issuer = rec.totpIssuer.orEmpty(),
                        accountName = rec.totpAccount.orEmpty(),
                        period = rec.totpPeriod ?: 30,
                        digits = rec.totpDigits ?: 6,
                        algorithm = rec.totpAlgorithm ?: "SHA1",
                        otpType = rec.totpType?.let { runCatching { OtpType.valueOf(it) }.getOrDefault(OtpType.TOTP) } ?: OtpType.TOTP
                    )
                }
                VaultItem(
                    id = UUID.randomUUID().toString(),
                    type = type,
                    title = rec.title,
                    username = rec.username,
                    password = rec.password,
                    urls = rec.urls,
                    notes = rec.notes,
                    folder = rec.folder,
                    tags = rec.tags,
                    totp = otp
                )
            }
        } finally {
            keyBytes.fill(0)
            plainBytes?.fill(0)
        }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): ByteArray {
        val chars = passphrase.toCharArray()
        val spec = PBEKeySpec(chars, salt, ITERATIONS, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    private fun gzip(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(input) }
        return out.toByteArray()
    }

    private fun gunzip(input: ByteArray): ByteArray {
        return GZIPInputStream(ByteArrayInputStream(input)).use { it.readBytes() }
    }
}
