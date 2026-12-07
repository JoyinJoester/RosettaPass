package takagi.ru.rosettapass.codec

import takagi.ru.rosettapass.codec.keepass.KeePassFormatAdapter
import takagi.ru.rosettapass.codec.monica.MonicaFormatAdapter
import takagi.ru.rosettapass.model.*
import java.util.concurrent.CancellationException

enum class FieldOutcome { PRESERVED, CHANGED, LOST, MAPPED, REVIEW }
data class FieldAudit(val key: String, val outcome: FieldOutcome)
data class ItemAudit(val id: String, val title: String, val outputCount: Int,
    val fields: List<FieldAudit>, val failed: Boolean = false) {
    val affected get() = failed || outputCount == 0 || fields.any { it.outcome != FieldOutcome.PRESERVED }
}
class VerifiedExport(val bytes: ByteArray, val readableCount: Int, val warnings: List<String>)

/** Reports contain field names/status only. Never retain or log secret values in audit results. */
object ConversionAudit {
    fun inspect(item: VaultItem, target: FormatId): ItemAudit {
        val source = fields(item)
        return try {
            val decoded = preview(item, target)
            val outputs = decoded.map(::fields)
            ItemAudit(item.id, item.title, decoded.size, source.map { (key, value) ->
                val candidates = outputs.mapNotNull { it[key] }
                val status = when {
                    key == "metadata" && decoded.isNotEmpty() && target in setOf(FormatId.MONICA_ZIP, FormatId.MONICA_ZIP_ENCRYPTED) -> FieldOutcome.REVIEW
                    candidates.any { it == value } -> FieldOutcome.PRESERVED
                    key == "structured" && item.structuredFields.all { (name, field) -> decoded.any { row -> row.customFields.any { it.name in setOf(name, "Structured:$name") && it.value == field } } } -> FieldOutcome.MAPPED
                    key in cardFieldNames && decoded.any { row -> row.customFields.any {
                        it.name == cardFieldNames[key] && it.value == value
                    } } -> FieldOutcome.MAPPED
                    key == "urls" && item.urls.all { url -> decoded.any { url in it.urls || it.customFields.any { field -> field.value == url } } } -> FieldOutcome.MAPPED
                    key in setOf("card.month", "card.year") && decoded.any { row -> row.customFields.any {
                        it.name == "Card Expiry" && it.value == "${item.card?.expMonth}/${item.card?.expYear}".trim('/')
                    } } -> FieldOutcome.MAPPED
                    candidates.isEmpty() -> FieldOutcome.LOST
                    else -> FieldOutcome.CHANGED
                }
                FieldAudit(key, status)
            })
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { ItemAudit(item.id, item.title, 0, source.keys.map { FieldAudit(it, FieldOutcome.REVIEW) }, failed = true) }
    }

    private val cardFieldNames = mapOf("card.name" to "Cardholder Name", "card.brand" to "Card Brand",
        "card.number" to "Card Number", "card.code" to "CVV")

    fun exportVerified(items: List<VaultItem>, target: FormatId, password: String?, onVerify: () -> Unit = {}): VerifiedExport {
        ConversionWork.checkpoint()
        val (bytes, warnings) = FormatRegistry.exportBytes(items, target, password)
        try {
            ConversionWork.checkpoint()
            onVerify()
            val decoded = FormatRegistry.importBytes(bytes, "verification.${target.defaultExtension}", target, password)
            ConversionWork.checkpoint()
            require(decoded.items.isNotEmpty()) { "输出文件没有可回读的凭证 / No readable credentials in output" }
            require(decoded.warnings.isEmpty()) { "输出回读发现跳过项，请检查逐项报告 / Output verification skipped records" }
            val expected = items.flatMap { item -> ConversionWork.checkpoint(); preview(item, target) }
            verifyRecords(expected, decoded.items)
            return VerifiedExport(bytes, decoded.items.size, warnings)
        } catch (error: Exception) { bytes.fill(0); throw error }
    }

    /** Compare complete projected records as a multiset, including duplicates and split records.
     * Generated IDs/timestamps and vendor envelope metadata are not credential content.
     * Equality is checked on actual values; neither values nor fingerprints enter diagnostics.
     */
    fun verifyRecords(expected: List<VaultItem>, actual: List<VaultItem>) {
        fun content(item: VaultItem) = fields(item).filterKeys { it !in setOf("created", "modified", "metadata") }
        val remaining = HashMap<Map<String, Any>, Int>()
        expected.forEach { ConversionWork.checkpoint(); val key = content(it); remaining[key] = (remaining[key] ?: 0) + 1 }
        require(expected.size == actual.size) { "导出记录数量不一致 / Output record count mismatch" }
        actual.forEach {
            ConversionWork.checkpoint()
            val key = content(it)
            val count = remaining[key] ?: 0
            require(count > 0) { "导出字段校验失败，未生成可交付文件 / Output field verification failed" }
            if (count == 1) remaining.remove(key) else remaining[key] = count - 1
        }
        require(remaining.isEmpty()) { "导出缺少记录 / Output records missing" }
    }

    private fun preview(item: VaultItem, target: FormatId): List<VaultItem> {
        require(target.canExport)
        if (target == FormatId.KEEPASS_KDBX) return KeePassFormatAdapter.previewItem(item)
        if (target in setOf(FormatId.MONICA_ZIP, FormatId.MONICA_ZIP_ENCRYPTED))
            return MonicaFormatAdapter.previewItem(item, target == FormatId.MONICA_ZIP_ENCRYPTED)
        val plain = when (target) {
            FormatId.TWO_FAS_ENCRYPTED -> FormatId.TWO_FAS_JSON
            FormatId.BITWARDEN_JSON_ENCRYPTED -> FormatId.BITWARDEN_JSON
            FormatId.CXF_SYSTEM -> FormatId.CXF_JSON
            else -> target
        }
        val bytes = FormatRegistry.exportBytes(listOf(item), plain).first
        return try { FormatRegistry.importBytes(bytes, "preview.${plain.defaultExtension}", plain).items }
        finally { bytes.fill(0) }
    }

    private fun fields(item: VaultItem): Map<String, Any> = buildMap {
        fun value(key: String, data: String) { if (data.isNotEmpty()) put(key, data) }
        put("type", item.type)
        if(item.structuredFields.isNotEmpty()) put("structured", item.structuredFields)
        if(item.tags.isNotEmpty()) put("tags", item.tags)
        if(item.attachments.isNotEmpty()) put("attachments", item.attachments)
        if(item.history.isNotEmpty()) put("history", item.history.map { fields(it).filterKeys { key -> key !in setOf("created", "modified", "metadata") } })
        value("title", item.title); value("username", item.username); value("password", item.password)
        value("notes", item.notes); value("folder", item.folder)
        if (item.urls.isNotEmpty()) put("urls", item.urls)
        if (item.favorite) put("favorite", true)
        if (item.androidApps.isNotEmpty()) put("apps", item.androidApps)
        put("created", item.createdAt); put("modified", item.modifiedAt)
        if (item.monicaSource != null) put("metadata", item.monicaSource.record)
        item.customFields.groupBy { it.name }.forEach { (name, entries) -> put("custom:$name", entries) }
        item.totp?.let {
            value("otp.secret", it.secret); value("otp.issuer", it.issuer); value("otp.account", it.accountName)
            put("otp.type", it.otpType); put("otp.algorithm", it.algorithm); put("otp.digits", it.digits)
            put("otp.period", it.period)
            if (it.otpType == OtpType.HOTP) put("otp.counter", it.counter)
            value("otp.pin", it.pin)
        }
        item.passkey?.let {
            value("pk.key", it.privateKeyPkcs8Base64Url); value("pk.id", it.credentialId)
            value("pk.rp", it.rpId); value("pk.rpName", it.rpName)
            value("pk.username", it.username); value("pk.displayName", it.userDisplayName)
            value("pk.userHandle", it.userHandle); put("pk.algorithm", it.algorithm)
            put("pk.counter", it.signCount); it.blobs?.let { blobs -> put("pk.extensions", blobs) }
            it.backupEligible?.let { v -> put("pk.backupEligible", v) }
            it.backupState?.let { v -> put("pk.backupState", v) }
            put("pk.discoverable", it.discoverable)
        }
        item.card?.let {
            value("card.name", it.cardholderName); value("card.brand", it.brand); value("card.number", it.number)
            value("card.month", it.expMonth); value("card.year", it.expYear); value("card.code", it.code)
        }
    }

    fun fieldName(key: String, zh: Boolean): String {
        if (key.startsWith("custom:")) return (if (zh) "自定义字段：" else "Custom field: ") + key.removePrefix("custom:")
        val names = mapOf(
            "structured" to ("结构化字段" to "Structured fields"), "tags" to ("标签" to "Tags"),
            "attachments" to ("附件" to "Attachments"), "history" to ("历史版本" to "History"),
            "type" to ("记录类型" to "Record type"), "title" to ("标题" to "Title"),
            "username" to ("账号" to "Username"), "password" to ("密码" to "Password"),
            "urls" to ("网址列表" to "URLs"), "notes" to ("备注" to "Notes"),
            "folder" to ("文件夹" to "Folder"), "favorite" to ("收藏" to "Favorite"),
            "apps" to ("关联应用" to "Linked apps"), "created" to ("创建时间" to "Created time"),
            "modified" to ("修改时间" to "Modified time"), "metadata" to ("Monica 元数据与关联" to "Monica metadata and links"),
            "custom" to ("自定义字段" to "Custom fields"), "otp" to ("验证码参数" to "OTP parameters"),
            "passkey" to ("通行密钥" to "Passkey"), "card" to ("银行卡" to "Card"),
            "otp.secret" to ("验证码密钥" to "OTP secret"), "otp.issuer" to ("验证码发行方" to "OTP issuer"),
            "otp.account" to ("验证码账号" to "OTP account"), "otp.type" to ("验证码类型" to "OTP type"),
            "otp.algorithm" to ("验证码算法" to "OTP algorithm"), "otp.digits" to ("验证码位数" to "OTP digits"),
            "otp.period" to ("验证码周期" to "OTP period"), "otp.counter" to ("HOTP 计数器" to "HOTP counter"),
            "otp.pin" to ("验证码 PIN" to "OTP PIN"), "pk.key" to ("通行密钥私钥" to "Passkey private key"),
            "pk.id" to ("通行密钥标识" to "Credential ID"), "pk.rp" to ("通行密钥网站" to "Passkey RP ID"),
            "pk.rpName" to ("通行密钥网站名称" to "Passkey RP name"), "pk.username" to ("通行密钥账号" to "Passkey username"),
            "pk.displayName" to ("通行密钥显示名" to "Passkey display name"), "pk.userHandle" to ("用户句柄" to "User handle"),
            "pk.algorithm" to ("通行密钥算法" to "Passkey algorithm"), "pk.counter" to ("签名计数器" to "Signature counter"),
            "pk.extensions" to ("PRF / Blob 扩展" to "PRF / Blob extensions"),
            "pk.backupEligible" to ("通行密钥备份资格" to "Backup eligibility"),
            "pk.backupState" to ("通行密钥备份状态" to "Backup state"),
            "pk.discoverable" to ("通行密钥可发现性" to "Discoverability"),
            "card.name" to ("持卡人" to "Cardholder"), "card.brand" to ("卡组织" to "Card brand"),
            "card.number" to ("卡号" to "Card number"), "card.month" to ("到期月份" to "Expiry month"),
            "card.year" to ("到期年份" to "Expiry year"), "card.code" to ("安全码" to "Security code"))
        val pair = names[key] ?: return key
        return if (zh) pair.first else pair.second
    }
}
