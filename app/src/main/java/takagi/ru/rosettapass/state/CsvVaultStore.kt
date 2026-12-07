package takagi.ru.rosettapass.state

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import takagi.ru.rosettapass.codec.csv.CsvColumn
import takagi.ru.rosettapass.codec.csv.CsvMapping
import takagi.ru.rosettapass.codec.csv.CsvRecords
import takagi.ru.rosettapass.codec.csv.CsvText
import takagi.ru.rosettapass.model.CustomField
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.model.OtpCredential
import takagi.ru.rosettapass.model.OtpType
import takagi.ru.rosettapass.model.VaultItem
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
data class SavedCsvVaultSummary(
    val id: String,
    val name: String,
    val itemCount: Int,
    val totpCount: Int,
    val updatedAt: Long,
    val cxfReady: Boolean = false
)

data class SavedCsvVault(
    val id: String,
    val name: String,
    val items: List<VaultItem>,
    val updatedAt: Long,
    val cxfReady: Boolean = false
)

/**
 * Smart offline CSV detection, auto-mapping, and clean CSV serialization helpers.
 */
object CsvOrganizerEngine {
    fun detectDelimiter(bytes: ByteArray, encoding: String = "AUTO"): Char {
        val text = runCatching {
            if (encoding == "AUTO") CsvText.decode(bytes)
            else String(bytes, Charset.forName(encoding)).trimStart { it.code == 0xFEFF }
        }.getOrDefault("")
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        if (firstLine.isEmpty()) return ','
        val candidates = listOf(',', '\t', ';', '|')
        return candidates.maxByOrNull { delim ->
            runCatching { CsvRecords.fields(firstLine, delim).size }.getOrDefault(1)
        }?.takeIf { delim ->
            runCatching { CsvRecords.fields(firstLine, delim).size }.getOrDefault(1) > 1
        } ?: ','
    }

    fun autoMapColumns(headings: List<String>): Map<Int, CsvColumn> {
        val result = linkedMapOf<Int, CsvColumn>()
        val usedSingle = mutableSetOf<CsvColumn>()

        fun assign(idx: Int, col: CsvColumn) {
            if (col == CsvColumn.URL || col == CsvColumn.CUSTOM) {
                result[idx] = col
            } else if (col !in usedSingle) {
                usedSingle += col
                result[idx] = col
            }
        }

        headings.forEachIndexed { idx, raw ->
            val h = raw.trim().lowercase(Locale.ROOT)
            when {
                h in setOf("name", "title", "site", "service", "account name", "login_name", "标题", "名称", "网站名称", "平台", "应用", "项目") ||
                    h.contains("title") || h.contains("标题") || h.contains("名称") -> assign(idx, CsvColumn.TITLE)

                h in setOf("username", "user", "login", "email", "account", "login_username", "账号", "用户名", "邮箱", "登录名", "手机号") ||
                    h.contains("user") || h.contains("email") || h.contains("账号") || h.contains("用户") -> assign(idx, CsvColumn.USERNAME)

                h in setOf("password", "pass", "pwd", "login_password", "密码", "口令") ||
                    h.contains("pass") || h.contains("密码") -> assign(idx, CsvColumn.PASSWORD)

                h in setOf("url", "uri", "website", "link", "domain", "login_uri", "网址", "链接", "域名", "地址") ||
                    h.contains("url") || h.contains("uri") || h.contains("website") || h.contains("网址") -> assign(idx, CsvColumn.URL)

                h in setOf("totp", "otp", "2fa", "login_totp", "otpauth", "验证码", "二次验证", "动态口令") ||
                    h.contains("totp") || h.contains("otp") || h.contains("2fa") -> assign(idx, CsvColumn.OTP)

                h in setOf("folder", "group", "category", "grouping", "分组", "分类", "文件夹") ||
                    h.contains("folder") || h.contains("group") || h.contains("分组") || h.contains("分类") -> assign(idx, CsvColumn.FOLDER)

                h in setOf("notes", "note", "memo", "extra", "comment", "remark", "备注", "说明") ||
                    h.contains("note") || h.contains("remark") || h.contains("备注") -> assign(idx, CsvColumn.NOTES)
            }
        }
        return result
    }

    fun suggestedMapping(bytes: ByteArray, encoding: String = "AUTO"): CsvMapping {
        val delim = detectDelimiter(bytes, encoding)
        val preview = runCatching {
            takagi.ru.rosettapass.codec.csv.CustomCsv.preview(
                bytes,
                CsvMapping(encoding = encoding, delimiter = delim, header = true)
            )
        }.getOrNull()
        val cols = preview?.headings?.let(::autoMapColumns).orEmpty()
        return CsvMapping(encoding = encoding, delimiter = delim, header = true, columns = cols)
    }

    fun exportStandardCsv(items: List<VaultItem>): ByteArray {
        fun esc(v: String): String {
            val needsQuote = v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
            return if (!needsQuote) v else "\"" + v.replace("\"", "\"\"") + "\""
        }
        val sb = StringBuilder()
        sb.append("name,url,username,password,note,folder,totp\n")
        for (item in items) {
            val totpUri = item.totp?.let {
                takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec.buildOtpAuthUri(it, item.title)
            }.orEmpty()
            val cols = listOf(
                item.title,
                item.urls.firstOrNull().orEmpty(),
                item.username,
                item.password,
                item.notes,
                item.folder,
                totpUri
            )
            sb.append(cols.joinToString(",", transform = ::esc)).append('\n')
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }
}

/**
 * Hardware-backed AndroidKeyStore AES-256-GCM encrypted local store for organized CSV vaults.
 * Allows users to edit, persist, and later deliver organized CSV credentials to MonicaPass via CXF
 * without ever writing plaintext credentials to disk or requesting any storage permission.
 */
class CsvVaultStore(
    private val dir: File,
    private val keyProvider: () -> SecretKey
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val rng = SecureRandom()

    @Serializable
    private data class StoredIndex(val vaults: List<SavedCsvVaultSummary> = emptyList())

    @Serializable
    private data class StoredPayload(val items: List<StoredRecord> = emptyList())

    @Serializable
    private data class StoredCustomField(val name: String, val value: String, val isHidden: Boolean = false)

    @Serializable
    private data class StoredRecord(
        val id: String,
        val type: String = "LOGIN",
        val title: String = "",
        val username: String = "",
        val password: String = "",
        val urls: List<String> = emptyList(),
        val notes: String = "",
        val folder: String = "",
        val tags: List<String> = emptyList(),
        val favorite: Boolean = false,
        val totpSecret: String? = null,
        val totpIssuer: String? = null,
        val totpAccount: String? = null,
        val totpPeriod: Int? = null,
        val totpDigits: Int? = null,
        val totpAlgorithm: String? = null,
        val totpType: String? = null,
        val customFields: List<StoredCustomField> = emptyList()
    )

    @Synchronized
    fun listSummaries(): List<SavedCsvVaultSummary> {
        val indexFile = File(dir, INDEX_FILE)
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val plain = decryptFile(indexFile, INDEX_FILE)
            try {
                json.decodeFromString<StoredIndex>(plain.toString(Charsets.UTF_8))
                    .vaults
                    .sortedByDescending { it.updatedAt }
            } finally {
                plain.fill(0)
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun saveVault(
        name: String,
        items: List<VaultItem>,
        existingId: String? = null,
        markCxfReady: Boolean = false
    ): SavedCsvVaultSummary {
        dir.mkdirs()
        val id = existingId?.takeIf { ID_REGEX.matches(it) } ?: UUID.randomUUID().toString()
        val cleanName = name.trim().ifBlank { "CSV Vault" }
        val now = System.currentTimeMillis()

        val payload = StoredPayload(
            items = items.map { item ->
                StoredRecord(
                    id = item.id,
                    type = item.type.name,
                    title = item.title,
                    username = item.username,
                    password = item.password,
                    urls = item.urls,
                    notes = item.notes,
                    folder = item.folder,
                    tags = item.tags,
                    favorite = item.favorite,
                    totpSecret = item.totp?.secret,
                    totpIssuer = item.totp?.issuer?.takeIf(String::isNotBlank),
                    totpAccount = item.totp?.accountName?.takeIf(String::isNotBlank),
                    totpPeriod = item.totp?.period?.takeIf { it != 30 },
                    totpDigits = item.totp?.digits?.takeIf { it != 6 },
                    totpAlgorithm = item.totp?.algorithm?.takeIf { it != "SHA1" },
                    totpType = item.totp?.otpType?.name?.takeIf { it != "TOTP" },
                    customFields = item.customFields.map { StoredCustomField(it.name, it.value, it.isHidden) }
                )
            }
        )

        val payloadName = "$id.rpcsv"
        val raw = gzip(json.encodeToString(payload).toByteArray(Charsets.UTF_8))
        try {
            encryptToFile(File(dir, payloadName), payloadName, raw)
        } finally {
            raw.fill(0)
        }

        val summary = SavedCsvVaultSummary(
            id = id,
            name = cleanName,
            itemCount = items.size,
            totpCount = items.count { it.totp != null },
            updatedAt = now,
            cxfReady = markCxfReady
        )
        val current = listSummaries().filterNot { it.id == id }.map {
            if (markCxfReady) it.copy(cxfReady = false) else it
        }
        writeIndex(listOf(summary) + current)
        return summary
    }

    @Synchronized
    fun markCxfReady(id: String) {
        val updated = listSummaries().map { it.copy(cxfReady = it.id == id) }
        writeIndex(updated)
    }

    @Synchronized
    fun loadVault(id: String): SavedCsvVault? {
        if (!ID_REGEX.matches(id)) return null
        val summary = listSummaries().firstOrNull { it.id == id } ?: return null
        val payloadName = "$id.rpcsv"
        val file = File(dir, payloadName)
        if (!file.exists()) return null
        val compressed = decryptFile(file, payloadName)
        val plain = try { gunzip(compressed) } finally { compressed.fill(0) }
        return try {
            val payload = json.decodeFromString<StoredPayload>(plain.toString(Charsets.UTF_8))
            val items = payload.items.map { rec ->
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
                    id = rec.id.ifBlank { UUID.randomUUID().toString() },
                    type = type,
                    title = rec.title,
                    username = rec.username,
                    password = rec.password,
                    urls = rec.urls,
                    notes = rec.notes,
                    folder = rec.folder,
                    tags = rec.tags,
                    favorite = rec.favorite,
                    totp = otp,
                    customFields = rec.customFields.map { CustomField(it.name, it.value, it.isHidden) }
                )
            }
            SavedCsvVault(summary.id, summary.name, items, summary.updatedAt, summary.cxfReady)
        } finally {
            plain.fill(0)
        }
    }

    @Synchronized
    fun loadCxfReadyVault(): SavedCsvVault? {
        val ready = listSummaries().firstOrNull { it.cxfReady } ?: return null
        return runCatching { loadVault(ready.id) }.getOrNull()
    }

    @Synchronized
    fun deleteVault(id: String) {
        if (!ID_REGEX.matches(id)) return
        File(dir, "$id.rpcsv").delete()
        val remaining = listSummaries().filterNot { it.id == id }
        if (remaining.isEmpty()) {
            File(dir, INDEX_FILE).delete()
        } else {
            writeIndex(remaining)
        }
    }

    @Synchronized
    fun deleteAll() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun writeIndex(summaries: List<SavedCsvVaultSummary>) {
        dir.mkdirs()
        val raw = json.encodeToString(StoredIndex(summaries)).toByteArray(Charsets.UTF_8)
        try {
            encryptToFile(File(dir, INDEX_FILE), INDEX_FILE, raw)
        } finally {
            raw.fill(0)
        }
    }

    private fun encryptToFile(file: File, aadTag: String, plaintext: ByteArray) {
        val key = keyProvider()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // Let AndroidKeyStore generate its own random IV when randomized encryption is enforced
        val isAndroidKeyStoreKey = key.javaClass.name.contains("AndroidKeyStore", ignoreCase = true)
        if (isAndroidKeyStoreKey) {
            cipher.init(Cipher.ENCRYPT_MODE, key)
        } else {
            val iv = ByteArray(IV_BYTES).also(rng::nextBytes)
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        }
        val iv = cipher.iv
        require(iv.size == IV_BYTES) { "Unexpected GCM IV length: ${iv.size}" }
        cipher.updateAAD("$AAD_PREFIX$aadTag".toByteArray(Charsets.US_ASCII))
        val ciphertext = cipher.doFinal(plaintext)
        val out = ByteBuffer.allocate(1 + IV_BYTES + ciphertext.size)
            .put(FORMAT_VERSION)
            .put(iv)
            .put(ciphertext)
            .array()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeBytes(out)
        if (!tmp.renameTo(file)) {
            file.writeBytes(out)
            tmp.delete()
        }
    }

    private fun decryptFile(file: File, aadTag: String): ByteArray {
        val data = file.readBytes()
        require(data.size > 1 + IV_BYTES + 16 && data[0] == FORMAT_VERSION) { "Corrupted stored CSV vault" }
        val iv = data.copyOfRange(1, 1 + IV_BYTES)
        val ciphertext = data.copyOfRange(1 + IV_BYTES, data.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD("$AAD_PREFIX$aadTag".toByteArray(Charsets.US_ASCII))
        return cipher.doFinal(ciphertext)
    }

    private fun gzip(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(input) }
        return out.toByteArray()
    }

    private fun gunzip(input: ByteArray): ByteArray =
        GZIPInputStream(ByteArrayInputStream(input)).use { it.readBytes() }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "rosettapass_csv_vault_v1"
        private const val INDEX_FILE = "index.rpcsv"
        private const val FORMAT_VERSION: Byte = 1
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
        private const val AAD_PREFIX = "rosettapass-csv-vault-v1:"
        private val ID_REGEX = Regex("^[A-Za-z0-9_-]{4,64}$")

        fun forContext(context: Context): CsvVaultStore {
            val dir = File(context.applicationContext.filesDir, "csv_vaults")
            return CsvVaultStore(dir, ::getOrCreateAndroidKey)
        }

        @Synchronized
        private fun getOrCreateAndroidKey(): SecretKey {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .apply {
                    if (Build.VERSION.SDK_INT >= 28) setUnlockedDeviceRequired(false)
                }
                .build()
            gen.init(spec)
            return gen.generateKey()
        }
    }
}
