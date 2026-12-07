package takagi.ru.rosettapass.codec.monica

import kotlinx.serialization.json.*
import takagi.ru.rosettapass.codec.csv.CsvRecords
import takagi.ru.rosettapass.model.*
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException

/** Monica portable backups, processed entirely in memory. No database engine is required. */
object MonicaFormatAdapter {
    private val kinds = setOf("PASSWORD", "NOTE", "TOTP", "BANK_CARD", "PASSKEY")
    private val paths = mapOf("passwords" to "PASSWORD", "notes" to "NOTE", "totp" to "TOTP",
        "authenticators" to "TOTP", "bank_cards" to "BANK_CARD", "passkeys" to "PASSKEY")
    private val excluded = setOf("trash", "history", "attachments", "images", "documents",
        "billing_addresses", "payment_accounts", "configs", "steam_mafiles")

    fun isEncrypted(bytes: ByteArray): Boolean = bytes.size >= MonicaBackupCrypto.FAMILY_PREFIX.length &&
        bytes.copyOfRange(0, MonicaBackupCrypto.FAMILY_PREFIX.length).toString(Charsets.US_ASCII) == MonicaBackupCrypto.FAMILY_PREFIX

    fun detectFormat(bytes: ByteArray, fileName: String = ""): FormatId? {
        if (isEncrypted(bytes)) return FormatId.MONICA_ZIP_ENCRYPTED
        if (MonicaArchive.isZip(bytes)) {
            var native = false
            MonicaArchive.read(bytes) { name, _ ->
                if (name == "database_export.json" || recordKind(name) != null || isBackupCsv(name)) native = true
            }
            return if (native) FormatId.MONICA_ZIP else null
        }
        // Keep auto-detection narrow so other applications' JSON/CSV remain distinguishable.
        if (bytes.size > MonicaArchive.MAX_BYTES) return null
        val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        if (text.trimStart().startsWith('{')) {
            val record = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            if (record != null && MonicaRecords.kind(record, fileName) != null &&
                (record["id"] != null || record["credentialId"] != null)) return FormatId.MONICA_JSON
        }
        // "passwords.csv" is also the native filename of several browsers. Standalone
        // detection requires Monica-specific columns; basic CSV remains valid inside its ZIP.
        if (runCatching { csvLayout(text, allowBasicPassword = false) }.getOrNull() != null) return FormatId.MONICA_CSV
        return null
    }

    fun importBytes(bytes: ByteArray, format: FormatId, password: String?, label: String): VaultBundle {
        require(bytes.size <= MonicaArchive.MAX_BYTES) { "Monica 备份不能超过 64 MiB" }
        val encrypted = isEncrypted(bytes)
        if (encrypted || format == FormatId.MONICA_ZIP_ENCRYPTED) {
            require(encrypted) { "文件不是 Monica 加密备份" }
            require(password != null) { "请输入 Monica 备份密码" }
            val plain = try {
                MonicaBackupCrypto.decrypt(bytes, password)
            } catch (_: AEADBadTagException) {
                throw IllegalArgumentException("Monica 备份密码错误，或文件已损坏")
            }
            try { return importZip(plain, label).copy(sourceFormat = FormatId.MONICA_ZIP_ENCRYPTED) }
            finally { plain.fill(0) }
        }
        return when (format) {
            FormatId.MONICA_ZIP -> importZip(bytes, label)
            FormatId.MONICA_JSON -> {
                val record = try { Json.parseToJsonElement(bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")).jsonObject }
                catch (_: Exception) { throw IllegalArgumentException("无效的 Monica 备份 JSON") }
                val kind = MonicaRecords.kind(record, label) ?: throw IllegalArgumentException("无法识别 Monica 记录类型")
                val collector = Collector()
                collector.add(record, kind, portable = false)
                collector.bundle(label, format)
            }
            FormatId.MONICA_CSV -> {
                val collector = Collector()
                readCsv(bytes.toString(Charsets.UTF_8)) { record, kind -> collector.add(record, kind, portable = false) }
                collector.bundle(label, format)
            }
            else -> error("Unsupported Monica format")
        }
    }

    private fun importZip(bytes: ByteArray, label: String): VaultBundle {
        val collector = Collector()
        val records = mutableListOf<Pair<String, JsonObject>>()
        val csv = mutableListOf<Pair<String, String>>()
        val jsonKinds = mutableSetOf<String>()
        var recognized = false
        var portable = false
        MonicaArchive.read(bytes) { name, data ->
            when {
                name == "database_export.json" -> {
                    val manifest = parseObject(data)
                    require(manifest?.int("version") == 1 && manifest.str("source").isNotEmpty()) { "不支持的 Monica 备份版本" }
                    recognized = true
                    portable = true
                }
                recordKind(name) != null -> {
                    val kind = requireNotNull(recordKind(name))
                    recognized = true
                    jsonKinds += kind
                    val record = parseObject(data)
                    if (record == null) collector.invalidRecord()
                    else records += kind to record
                }
                isBackupCsv(name) -> {
                    recognized = true
                    csv += name to data.toString(Charsets.UTF_8)
                }
                else -> collector.ignoredFile(name)
            }
        }
        require(recognized) { "ZIP 中没有可识别的 Monica 备份结构" }
        records.forEach { (kind, record) -> collector.add(record, kind, portable) }
        // Native JSON is authoritative for each type. CSVs in the same backup are legacy duplicates.
        val csvIds = mutableSetOf<Pair<String, Long>>()
        val csvRecords = mutableSetOf<Pair<String, JsonObject>>()
        csv.sortedBy { it.first }.forEach { (_, text) ->
            try {
                readCsv(text) { record, kind ->
                    if (kind in jsonKinds) return@readCsv
                    val id = record.long("id")
                    if (id > 0 && !csvIds.add(kind to id)) return@readCsv
                    if (!csvRecords.add(kind to record)) return@readCsv
                    collector.add(record, kind, portable)
                }
            } catch (_: IllegalArgumentException) { collector.complete = false; collector.warn("跳过无法解析的 Monica CSV 文件") }
        }
        return collector.bundle(label, FormatId.MONICA_ZIP)
    }

    private class Collector {
        val items = mutableListOf<VaultItem>()
        private val counts = linkedMapOf<String, Int>()
        private val batch = UUID.randomUUID().toString()
        private var total = 0
        private var attachments = 0
        private var history = 0
        var complete = true
        fun warn(reason: String) { counts[reason] = (counts[reason] ?: 0) + 1 }
        fun invalidRecord() { total++; warn("跳过无法解析的 Monica JSON 记录") }
        fun ignoredFile(name: String) {
            val segments = name.lowercase().split('/')
            when {
                segments.any { it in setOf("attachments", "images", "documents") } -> attachments++
                "history" in segments -> history++
                else -> complete = false // Unknown files can contain categories outside our model.
            }
            warn("未转换的附件、设置、历史、回收站或其他非凭证文件")
        }
        fun add(record: JsonObject, kind: String, portable: Boolean) {
            total++
            if (kind !in kinds) { warn("跳过不支持的 Monica 记录类型"); return }
            if (record.bool("isDeleted")) { warn("跳过回收站记录"); return }
            try {
                items += MonicaRecords.decode(record, kind, batch, portable)
                if (record.str("imagePaths").let { it.isNotEmpty() && it != "[]" } || record.str("customIconType") == "UPLOADED")
                    warn("记录的图片或上传图标未转换")
            } catch (error: MonicaRecordException) { warn(error.message!!) }
            catch (_: Exception) { warn("跳过字段无效或无法解析的 Monica 记录") }
        }
        fun bundle(label: String, format: FormatId) = VaultBundle(label, format, items,
            counts.map { (reason, count) -> "$reason：$count" },
            SourceAccounting(total, items.size, total - items.size, attachments = attachments, history = history, complete = complete))
    }

    private fun recordKind(name: String): String? {
        val segments = name.split('/')
        if (segments.any { it.lowercase() in excluded } || !name.endsWith(".json", true)) return null
        val parent = segments.dropLast(1).lastOrNull() ?: return null
        return paths[parent]
    }

    private fun isBackupCsv(name: String): Boolean {
        if ('/' in name) return false
        val lower = name.lowercase()
        return lower in setOf("passwords.csv", "secure_items.csv", "backup.csv") ||
            (lower.startsWith("monica_") && listOf("_password.csv", "_other.csv", "_totp.csv", "_cards_docs.csv", "_notes.csv").any(lower::endsWith))
    }

    private fun parseObject(bytes: ByteArray): JsonObject? = runCatching {
        Json.parseToJsonElement(bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")) as? JsonObject
    }.getOrNull()

    private data class CsvLayout(val header: List<String>, val typed: Boolean, val hasHeader: Boolean)
    private fun csvLayout(text: String, allowBasicPassword: Boolean = false): CsvLayout? = text.removePrefix("\uFEFF").reader().buffered().use { reader ->
        val first = CsvRecords.read(reader) ?: return null
        val fields = CsvRecords.fields(first)
        val header = fields.map { it.trim().lowercase() }
        when {
            header.containsAll(listOf("type", "title", "data")) -> CsvLayout(header, true, true)
            fields.size >= 9 && fields[0].trim().toLongOrNull() != null -> CsvLayout(
                listOf("id", "type", "title", "data", "notes", "isfavorite", "imagepaths", "createdat", "updatedat",
                    "categoryid", "keepassdatabaseid", "keepassgrouppath", "bitwardenvaultid", "bitwardenfolderid"), true, false)
            header.containsAll(listOf("name", "url", "username", "password")) &&
                header.none { it in setOf("type", "totp", "vault", "folder", "otpauth") } &&
                (allowBasicPassword || header.any { it in setOf("email", "phone", "custom_fields") }) -> CsvLayout(header, false, true)
            else -> null
        }
    }

    private fun readCsv(text: String, consume: (JsonObject, String) -> Unit) {
        val layout = csvLayout(text, allowBasicPassword = true) ?: throw IllegalArgumentException("无法识别 Monica CSV 表头")
        text.removePrefix("\uFEFF").reader().buffered().use { reader ->
            if (layout.hasHeader) CsvRecords.read(reader)
            var count = 0
            while (true) {
                val line = CsvRecords.read(reader) ?: break
                if (line.isBlank()) continue
                require(++count <= MonicaArchive.MAX_ENTRIES) { "Monica CSV 记录过多" }
                val cells = CsvRecords.fields(line)
                fun value(key: String) = cells.getOrNull(layout.header.indexOf(key)).orEmpty()
                val kind = if (layout.typed) value("type").trim().uppercase() else "PASSWORD"
                val record = buildJsonObject {
                    if (layout.typed) {
                        put("id", value("id").toLongOrNull() ?: 0)
                        put("title", value("title")); put("itemType", kind); put("itemData", value("data"))
                        put("notes", value("notes")); put("imagePaths", value("imagepaths"))
                        put("isFavorite", value("isfavorite").trim().equals("true", true))
                        put("createdAt", value("createdat").toLongOrNull() ?: 0)
                        put("updatedAt", value("updatedat").toLongOrNull() ?: 0)
                        put("keepassGroupPath", value("keepassgrouppath"))
                    } else {
                        put("title", value("name")); put("username", value("username")); put("password", value("password"))
                        put("website", value("url")); put("notes", value("note"))
                        put("email", value("email")); put("phone", value("phone"))
                        val custom = value("custom_fields")
                        if (custom.isNotEmpty()) put("customFields", try { Json.parseToJsonElement(custom) }
                            catch (_: Exception) { throw IllegalArgumentException("无效的 Monica CSV 自定义字段") })
                    }
                }
                consume(record, kind)
            }
        }
    }

    fun exportWarnings(items: List<VaultItem>, encrypted: Boolean): List<String> = buildList {
        val keys = items.count { it.passkey != null }
        if (!encrypted && keys > 0) add("明文 ZIP 将省略 $keys 条通行密钥；保留私钥请选择 Monica 加密备份")
        val extensions = items.count { it.passkey?.blobs != null }
        if (encrypted && extensions > 0) add("$extensions 条通行密钥的 FIDO2 PRF/Blob 扩展无法写入 Monica 备份")
        val multipleUrls = items.count { it.urls.size > 1 }
        if (multipleUrls > 0) add("$multipleUrls 条记录仅保留第一个网址，其他网址写入自定义字段")
        if (items.any { it.monicaSource != null }) add("仅转换凭证；附件、设置、历史及未选中记录的关联不包含在导出中")
    }

    fun exportBytes(items: List<VaultItem>, encrypted: Boolean, password: String?): Pair<ByteArray, List<String>> {
        if (encrypted) require(!password.isNullOrEmpty()) { "请输入 Monica 备份密码" }
        require(items.size < MonicaArchive.MAX_ENTRIES / 2) { "Monica 导出记录过多" }
        val selected = items.filter { encrypted || it.type != ItemType.PASSKEY }
        val warnings = exportWarnings(items, encrypted)
        val passwordIds = mutableMapOf<Pair<String, Long>, Long>()
        val noteIds = mutableMapOf<Pair<String, Long>, Long>()
        selected.forEachIndexed { index, item ->
            item.monicaSource?.let { source ->
                val key = source.batchId to source.record.long("id")
                if (key.second > 0) when (item.type) {
                    ItemType.LOGIN -> passwordIds[key] = index + 1L
                    ItemType.NOTE -> noteIds[key] = index + 1L
                    else -> Unit
                }
            }
        }
        val output = ByteArrayOutputStream()
        var inflated = 0L
        ZipOutputStream(output).use { zip ->
            fun write(path: String, value: JsonObject) {
                val data = value.toString().toByteArray(Charsets.UTF_8)
                try {
                    inflated += data.size
                    require(data.size <= MonicaArchive.MAX_ENTRY_BYTES && inflated <= MonicaArchive.MAX_BYTES) { "Monica 导出超过大小限制" }
                    zip.putNextEntry(ZipEntry(path)); zip.write(data); zip.closeEntry()
                } finally { data.fill(0) }
            }
            write("database_export.json", buildJsonObject { put("version", 1); put("source", "LOCAL"); put("nativeTokenCount", 0) })
            var nextId = selected.size + 1L
            selected.forEachIndexed { index, item ->
                val id = index + 1L
                val (kind, encoded) = MonicaRecords.encode(item, id)
                val record = encoded.toMutableMap()
                val source = item.monicaSource
                fun remap(field: String, ids: Map<Pair<String, Long>, Long>) {
                    source?.let { ids[it.batchId to it.record.long(field)] }?.let { record[field] = JsonPrimitive(it) }
                }
                remap("boundPasswordId", passwordIds)
                remap("ssoRefEntryId", passwordIds)
                remap("boundNoteId", noteIds)
                if (kind == "TOTP" && source != null) {
                    val old = runCatching { MonicaRecords.payload(source.record).long("boundPasswordId") }.getOrDefault(0)
                    passwordIds[source.batchId to old]?.let { bound ->
                        val data = MonicaRecords.payload(encoded).toMutableMap()
                        data["boundPasswordId"] = JsonPrimitive(bound)
                        record["itemData"] = JsonPrimitive(JsonObject(data).toString())
                    }
                }
                val directory = paths.entries.first { it.value == kind }.key
                write("$directory/${if (kind == "PASSWORD") "password" else if (kind == "PASSKEY") "passkey" else "item"}_$id.json", JsonObject(record))
                if (encrypted && item.type != ItemType.PASSKEY && item.passkey != null) {
                    val keyId = nextId++
                    val (_, key) = MonicaRecords.encode(item.copy(type = ItemType.PASSKEY, monicaSource = null), keyId)
                    write("passkeys/passkey_$keyId.json", JsonObject(key.toMutableMap().apply {
                        if (item.type == ItemType.LOGIN) put("boundPasswordId", JsonPrimitive(id))
                    }))
                }
            }
        }
        val plain = output.toByteArray()
        require(plain.size <= MonicaArchive.MAX_BYTES) { "Monica 导出超过大小限制" }
        return if (encrypted) {
            try { MonicaBackupCrypto.encrypt(plain, requireNotNull(password)) to warnings }
            finally { plain.fill(0) }
        } else plain to warnings
    }

    /** Preview record mapping without encrypting a temporary archive per entry. Links need batch review. */
    internal fun previewItem(item: VaultItem, encrypted: Boolean): List<VaultItem> {
        if (!encrypted && item.type == ItemType.PASSKEY) return emptyList()
        fun roundTrip(value: VaultItem): VaultItem {
            val (kind, record) = MonicaRecords.encode(value, 1)
            return MonicaRecords.decode(record, kind, "preview", portable = true)
        }
        return buildList {
            add(roundTrip(item))
            if (encrypted && item.type != ItemType.PASSKEY && item.passkey != null)
                add(roundTrip(item.copy(type = ItemType.PASSKEY, monicaSource = null)))
        }
    }
}

internal class MonicaRecordException(message: String) : IllegalArgumentException(message)
