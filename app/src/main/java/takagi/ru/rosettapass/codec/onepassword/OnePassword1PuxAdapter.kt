package takagi.ru.rosettapass.codec.onepassword

import kotlinx.serialization.json.*
import okio.ByteString
import okio.ByteString.Companion.toByteString
import takagi.ru.rosettapass.codec.monica.MonicaArchive
import takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.codec.ConversionWork
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 1Password Unencrypted Export (.1pux, version 3) codec.
 * Specification: ZIP archive containing `export.attributes` and `export.data`.
 */
object OnePassword1PuxAdapter {
    private const val MAX_EXPORT_DATA_BYTES = 32 * 1024 * 1024
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun looksLike1Pux(bytes: ByteArray, fileName: String = ""): Boolean {
        if (bytes.size < 4 || bytes[0] != 0x50.toByte() || bytes[1] != 0x4B.toByte() ||
            bytes[2] != 0x03.toByte() || bytes[3] != 0x04.toByte()
        ) {
            return false
        }
        if (fileName.lowercase().endsWith(".1pux")) return true
        return runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (entry.name == "export.data") return@use true
                    entry = zis.nextEntry
                }
                false
            }
        }.getOrDefault(false)
    }

    fun import1Pux(bytes: ByteArray, sourceLabel: String): VaultBundle {
        var exportDataText: String? = null
        val files = linkedMapOf<String, Pair<String, ByteString>>()
        var fileBytes = 0L
        MonicaArchive.read(bytes, retain = { it == "export.data" || it.startsWith("files/") }, maxEntryBytes = 32 * 1024 * 1024) { name, data ->
            when {
                name == "export.data" -> { require(exportDataText == null); exportDataText = data.toString(Charsets.UTF_8) }
                name.startsWith("files/") -> {
                    require(data.size <= 16 * 1024 * 1024) { "Attachment exceeds 16 MiB" }
                    fileBytes += data.size; require(fileBytes <= 32 * 1024 * 1024) { "Attachments exceed 32 MiB" }
                    val base = name.removePrefix("files/")
                    val id = base.substringBefore("___")
                    require(id !in files) { "Duplicate 1PUX file identifier" }
                    files[id] = base.substringAfter("___", base) to data.toByteString()
                }
            }
        }
        val dataText = exportDataText ?: throw IllegalArgumentException("Missing export.data")
        val root = json.parseToJsonElement(dataText.removePrefix("\uFEFF")).jsonObject
        val accounts = (root["accounts"] as? JsonArray).orEmpty()
        val documents = buildMap<String, JsonObject> {
            for (account in accounts) for (vault in ((account as? JsonObject)?.get("vaults") as? JsonArray).orEmpty()) {
                for (row in ((vault as? JsonObject)?.get("items") as? JsonArray).orEmpty()) {
                    val record = row as? JsonObject ?: continue
                    if (record.str("state") in setOf("archived", "deleted")) continue
                    val attributes = (record["details"] as? JsonObject)?.get("documentAttributes") as? JsonObject ?: continue
                    val uuid = record.str("uuid") ?: continue
                    require(!containsKey(uuid)) { "Duplicate 1PUX document identifier" }
                    require(attributes.str("documentId") != null) { "Missing 1PUX document identifier" }
                    put(uuid, JsonObject(attributes.filterKeys { it in setOf("documentId", "fileName", "decryptedSize") }))
                }
            }
        }

        val items = mutableListOf<VaultItem>()
        val warnings = mutableListOf<String>()
        var archivedSkipped = 0
        var total = 0
        var downgraded = 0
        val attachments = files.size
        val usedFiles = mutableSetOf<String>()
        var historyCount = 0

        for (accountEl in accounts) {
            val account = accountEl as? JsonObject ?: continue
            val vaults = (account["vaults"] as? JsonArray).orEmpty()
            for (vaultEl in vaults) {
                val vault = vaultEl as? JsonObject ?: continue
                val vaultName = (vault["attrs"] as? JsonObject)?.str("name").orEmpty()
                val vaultItems = (vault["items"] as? JsonArray).orEmpty()
                for (itemEl in vaultItems) {
                    total++
                    val obj = itemEl as? JsonObject ?: continue
                    val state = obj.str("state").orEmpty()
                    if (state.equals("archived", ignoreCase = true) || state.equals("deleted", ignoreCase = true)) {
                        archivedSkipped++
                        continue
                    }
                    if(obj.str("categoryUuid") !in setOf("001", "002", "003", "005", "006", "004", "100", "109", "114")) downgraded++
                    parseItem(obj, vaultName, documents.keys)?.let { parsed ->
                        val attached = mutableListOf<VaultAttachment>()
                        val attachedIds = mutableSetOf<String>()
                        fun references(element: JsonElement) {
                            if(element is JsonObject) {
                                element.str("reference")?.let { documents[it] }?.let { references(it) }
                                val id = element.str("documentId")
                                if(id != null) {
                                    val file = files[id] ?: error("Missing referenced 1PUX attachment")
                                    element.longVal("decryptedSize")?.let { require(it == file.second.size.toLong()) { "1PUX attachment size mismatch" } }
                                    if(attachedIds.add(id))
                                        attached += VaultAttachment(element.str("fileName") ?: file.first, file.second)
                                    usedFiles += id
                                } else element.values.forEach(::references)
                            } else if(element is JsonArray) element.forEach(::references)
                        }
                        val details = obj["details"] as? JsonObject
                        details?.let(::references)
                        val history = (details?.get("passwordHistory") as? JsonArray).orEmpty().map { value ->
                            val h = value.jsonObject
                            parsed.copy(password = h.str("value").orEmpty(), modifiedAt = (h.longVal("time") ?: 0) * 1000,
                                history = emptyList(), attachments = emptyList())
                        }
                        historyCount += history.size
                        val tags = ((obj["overview"] as? JsonObject)?.get("tags") as? JsonArray).orEmpty().map { it.jsonPrimitive.content }
                        items += parsed.copy(attachments = attached, history = history, tags = tags)
                    }
                }
            }
        }

        if (archivedSkipped > 0) {
            warnings += "Skipped $archivedSkipped archived/deleted 1Password item(s)."
        }
        if(files.size > usedFiles.size) warnings += "1Password: ${files.size - usedFiles.size} unreferenced files/icons not attached to active records."
        if(downgraded > 0) warnings += "1Password mapped $downgraded unsupported categories to notes; review their fields."

        return VaultBundle(
            sourceLabel = sourceLabel,
            sourceFormat = FormatId.ONEPASSWORD_1PUX,
            items = items,
            warnings = warnings,
            accounting = SourceAccounting(total, items.size, total - items.size, downgraded, attachments, historyCount)
        )
    }

    fun export1Pux(items: List<VaultItem>): Pair<ByteArray, List<String>> {
        val warnings = mutableListOf<String>()
        var attachmentBytes = 0L
        val attachments = items.map { item -> item.attachments.map { attachment ->
            ConversionWork.checkpoint()
            require(attachment.content.size <= 16 * 1024 * 1024) { "Attachment exceeds 16 MiB" }
            attachmentBytes += attachment.content.size
            require(attachmentBytes <= 32 * 1024 * 1024) { "Attachments exceed 32 MiB" }
            ExportDocument(compactUuid(), attachment)
        } }
        val attachmentCount = attachments.sumOf { it.size }
        if (attachmentCount > 0) warnings += "1PUX: $attachmentCount attachment(s) exported as linked Document records; destination attachment restore requires verification."
        val passkeyCount = items.count { it.passkey != null }
        if (passkeyCount > 0) {
            warnings += "1Password .1pux does not support exporting Passkey private keys ($passkeyCount passkey(s) omitted)."
        }

        val nowSec = System.currentTimeMillis() / 1000L
        val groupedByVault = linkedMapOf<String, MutableList<Pair<VaultItem, List<ExportDocument>>>>()
        for ((index, item) in items.withIndex()) {
            if (item.type == ItemType.PASSKEY && item.username.isBlank() && item.password.isBlank() && item.totp == null && item.notes.isBlank() && item.attachments.isEmpty()) {
                continue
            }
            val vaultName = item.folder.trim().ifBlank { "Personal" }
            groupedByVault.getOrPut(vaultName) { mutableListOf() }.add(item to attachments[index])
        }

        val exportData = buildJsonObject {
            putJsonArray("accounts") {
                addJsonObject {
                    putJsonObject("attrs") {
                        put("accountName", "RosettaPass")
                        put("name", "RosettaPass")
                        put("avatar", "")
                        put("email", "")
                        put("uuid", compactUuid())
                        put("domain", "")
                    }
                    putJsonArray("vaults") {
                        groupedByVault.forEach { (vaultName, vaultItems) ->
                            addJsonObject {
                                putJsonObject("attrs") {
                                    put("uuid", compactUuid())
                                    put("desc", "")
                                    put("avatar", "")
                                    put("name", vaultName)
                                    put("type", "P")
                                }
                                putJsonArray("items") {
                                    vaultItems.forEach { (item, documents) ->
                                        add(encodeItem(item, nowSec, documents))
                                        documents.forEach { doc -> add(encodeDocument(item, doc, nowSec)) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val exportAttributes = buildJsonObject {
            put("version", 3)
            put("description", "Exported from RosettaPass")
            put("createdAt", nowSec)
        }

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("export.attributes"))
            zos.write(json.encodeToString(JsonObject.serializer(), exportAttributes).toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("export.data"))
            val data = json.encodeToString(JsonObject.serializer(), exportData).toByteArray(Charsets.UTF_8)
            try {
                require(data.size <= MAX_EXPORT_DATA_BYTES) { "1PUX export.data exceeds 32 MiB" }
                zos.write(data)
            } finally { data.fill(0) }
            zos.closeEntry()
            attachments.flatten().forEach { doc ->
                ConversionWork.checkpoint()
                // Keep the original filename only in metadata. Archive paths never use user input.
                zos.putNextEntry(ZipEntry("files/${doc.id}___attachment.bin"))
                doc.attachment.content.write(zos)
                zos.closeEntry()
            }
        }
        return baos.toByteArray() to warnings
    }

    private fun parseItem(obj: JsonObject, vaultName: String, documentIds: Set<String>): VaultItem? {
        val category = obj.str("categoryUuid").orEmpty()
        val favorite = (obj.longVal("favIndex") ?: 0L) > 0L
        val createdAt = (obj.longVal("createdAt") ?: (System.currentTimeMillis() / 1000L)) * 1000L
        val modifiedAt = (obj.longVal("updatedAt") ?: (createdAt / 1000L)) * 1000L

        val overview = obj["overview"] as? JsonObject
        val title = overview?.str("title").orEmpty().ifBlank { "Untitled" }
        val primaryUrl = overview?.str("url").orEmpty()
        val extraUrls = (overview?.get("urls") as? JsonArray).orEmpty().mapNotNull { u ->
            (u as? JsonObject)?.str("url")?.takeIf { it.isNotBlank() }
        }
        val urls = buildList {
            if (primaryUrl.isNotBlank()) add(primaryUrl)
            addAll(extraUrls)
        }.distinct()

        val details = obj["details"] as? JsonObject
        val notes = details?.str("notesPlain").orEmpty()

        var username = ""
        var password = ""
        (details?.get("loginFields") as? JsonArray).orEmpty().forEach { el ->
            val f = el as? JsonObject ?: return@forEach
            val value = f.str("value").orEmpty()
            val designation = f.str("designation").orEmpty().lowercase()
            val fieldType = f.str("fieldType").orEmpty().uppercase()
            when {
                designation == "username" -> if (username.isEmpty()) username = value
                designation == "password" -> if (password.isEmpty()) password = value
                fieldType == "P" -> if (password.isEmpty()) password = value
                fieldType in setOf("T", "E") -> if (username.isEmpty() && value.isNotEmpty()) username = value
            }
        }
        // Category 005 (Password) stores the secret in details.password
        if (password.isEmpty()) {
            password = details?.str("password").orEmpty()
        }

        var totp: OtpCredential? = null
        val customFields = mutableListOf<CustomField>()
        var cardholder = ""
        var cardBrand = ""
        var cardNumber = ""
        var cardExpMonth = ""
        var cardExpYear = ""
        var cardCvv = ""

        (details?.get("sections") as? JsonArray).orEmpty().forEach { secEl ->
            val sec = secEl as? JsonObject ?: return@forEach
            val fields = (sec["fields"] as? JsonArray).orEmpty()
            for (fieldEl in fields) {
                val f = fieldEl as? JsonObject ?: continue
                val fieldId = f.str("id").orEmpty().lowercase()
                val fieldTitle = f.str("title").orEmpty().ifBlank { fieldId }
                val valueObj = f["value"] as? JsonObject ?: continue
                if (valueObj.str("reference") in documentIds) continue // Retained as a linked attachment.

                // TOTP
                val totpRaw = valueObj.str("totp")
                if (!totpRaw.isNullOrBlank()) {
                    val parsed = KeePassTotpCodec.parse(
                        KeePassTotpCodec.Fields(otp = totpRaw, issuer = title, accountName = username)
                    )
                    if (parsed != null && totp == null) {
                        totp = parsed
                        continue
                    }
                }

                // Credit card fields
                if (category == "002") {
                    when {
                        fieldId == "cardholder" || fieldTitle.equals("cardholder", true) -> {
                            cardholder = extractTypedValue(valueObj).first
                            continue
                        }
                        fieldId == "ccnum" || valueObj["creditCardNumber"] != null -> {
                            cardNumber = valueObj.str("creditCardNumber") ?: extractTypedValue(valueObj).first
                            continue
                        }
                        fieldId == "cvv" || fieldId == "cvc" -> {
                            cardCvv = extractTypedValue(valueObj).first
                            continue
                        }
                        fieldId == "type" || valueObj["creditCardType"] != null -> {
                            cardBrand = valueObj.str("creditCardType") ?: extractTypedValue(valueObj).first
                            continue
                        }
                        fieldId == "expiry" || valueObj["monthYear"] != null -> {
                            val ym = valueObj.longVal("monthYear")?.toString().orEmpty()
                            if (ym.length == 6) {
                                cardExpYear = ym.substring(0, 4)
                                cardExpMonth = ym.substring(4, 6)
                            }
                            continue
                        }
                    }
                }

                val (textVal, isHidden) = extractTypedValue(valueObj)
                if (textVal.isNotEmpty()) {
                    customFields += CustomField(fieldTitle, textVal, isHidden = isHidden)
                }
            }
        }

        val parsed = when (category) {
            "002" -> VaultItem(
                type = ItemType.CARD,
                title = title,
                folder = vaultName,
                favorite = favorite,
                card = CardCredential(
                    cardholderName = cardholder,
                    brand = cardBrand,
                    number = cardNumber,
                    expMonth = cardExpMonth,
                    expYear = cardExpYear,
                    code = cardCvv
                ),
                notes = notes,
                customFields = customFields,
                createdAt = createdAt,
                modifiedAt = modifiedAt
            )

            "003" -> VaultItem(
                type = ItemType.NOTE,
                title = title,
                folder = vaultName,
                favorite = favorite,
                urls = urls,
                notes = notes,
                customFields = customFields,
                createdAt = createdAt,
                modifiedAt = modifiedAt
            )

            "001", "005" -> {
                val itemType = if (username.isEmpty() && password.isEmpty() && urls.isEmpty() && totp != null) {
                    ItemType.TOTP
                } else {
                    ItemType.LOGIN
                }
                VaultItem(
                    type = itemType,
                    title = title,
                    folder = vaultName,
                    favorite = favorite,
                    urls = urls,
                    username = username,
                    password = password,
                    totp = totp,
                    notes = notes,
                    customFields = customFields,
                    createdAt = createdAt,
                    modifiedAt = modifiedAt
                )
            }

            else -> VaultItem(
                type = ItemType.NOTE,
                title = title,
                folder = vaultName,
                favorite = favorite,
                urls = urls,
                username = username,
                password = password,
                totp = totp,
                notes = notes,
                customFields = customFields,
                createdAt = createdAt,
                modifiedAt = modifiedAt
            )
        }
        val structuredType = when(category) { "004" -> ItemType.IDENTITY; "100" -> ItemType.LICENSE; "109" -> ItemType.WIFI; "114" -> ItemType.SSH_KEY; else -> null }
        return if(structuredType == null) parsed else parsed.copy(type = structuredType,
            structuredFields = customFields.mapIndexed { index, field -> "${index + 1}:${field.name}" to field.value }.toMap(), customFields = emptyList())
    }


    private data class ExportDocument(val id: String, val attachment: VaultAttachment)

    private fun encodeDocument(parent: VaultItem, doc: ExportDocument, now: Long): JsonObject = buildJsonObject {
        put("uuid", doc.id); put("categoryUuid", "006"); put("state", "active"); put("favIndex", 0)
        put("createdAt", (parent.createdAt / 1000).takeIf { it > 0 } ?: now)
        put("updatedAt", (parent.modifiedAt / 1000).takeIf { it > 0 } ?: now)
        putJsonObject("overview") { put("title", doc.attachment.name); put("subtitle", ""); put("url", "") }
        putJsonObject("details") {
            put("notesPlain", "")
            putJsonObject("documentAttributes") {
                put("documentId", doc.id); put("fileName", doc.attachment.name); put("decryptedSize", doc.attachment.content.size)
            }
        }
    }

    private fun encodeItem(item: VaultItem, fallbackNowSec: Long, documents: List<ExportDocument>): JsonObject {
        val exportFields = item.customFields + item.structuredFields.map { (key, value) -> CustomField(key, value, true) }
        val categoryUuid = when (item.type) {
            ItemType.LOGIN, ItemType.TOTP, ItemType.PASSKEY -> "001"
            ItemType.CARD -> "002"
            else -> "003"
        }
        val createdSec = (item.createdAt / 1000L).takeIf { it > 0 } ?: fallbackNowSec
        val updatedSec = (item.modifiedAt / 1000L).takeIf { it > 0 } ?: createdSec

        return buildJsonObject {
            put("uuid", compactUuid())
            put("favIndex", if (item.favorite) 1 else 0)
            put("createdAt", createdSec)
            put("updatedAt", updatedSec)
            put("state", "active")
            put("categoryUuid", categoryUuid)

            putJsonObject("overview") {
                put("title", item.title.ifBlank { "Untitled" })
                put("subtitle", item.username)
                put("tags", JsonArray(item.tags.map(::JsonPrimitive)))
                put("url", item.urls.firstOrNull().orEmpty())
                if (item.urls.isNotEmpty()) {
                    putJsonArray("urls") {
                        item.urls.forEachIndexed { idx, u ->
                            addJsonObject {
                                put("label", if (idx == 0) "website" else "website_${idx + 1}")
                                put("url", u)
                            }
                        }
                    }
                }
            }

            putJsonObject("details") {
                if (categoryUuid == "001") {
                    putJsonArray("loginFields") {
                        addJsonObject {
                            put("value", item.username)
                            put("id", "username")
                            put("name", "username")
                            put("fieldType", "T")
                            put("designation", "username")
                        }
                        addJsonObject {
                            put("value", item.password)
                            put("id", "password")
                            put("name", "password")
                            put("fieldType", "P")
                            put("designation", "password")
                        }
                    }
                }
                put("notesPlain", item.notes)
                if(item.history.isNotEmpty()) putJsonArray("passwordHistory") {
                    item.history.forEach { addJsonObject { put("value", it.password); put("time", it.modifiedAt / 1000) } }
                }

                putJsonArray("sections") {
                    if (documents.isNotEmpty()) addJsonObject {
                        put("title", "Attachments"); put("name", "attachments")
                        putJsonArray("fields") {
                            documents.forEachIndexed { index, doc ->
                                addSectionField("attachment_$index", doc.attachment.name, "reference", doc.id)
                            }
                        }
                    }
                    if (categoryUuid == "002" && item.card != null) {
                        val c = item.card
                        addJsonObject {
                            put("title", "")
                            put("name", "card")
                            putJsonArray("fields") {
                                if (c.cardholderName.isNotBlank()) addSectionField("cardholder", "cardholder", "string", c.cardholderName)
                                if (c.brand.isNotBlank()) addSectionField("type", "type", "creditCardType", c.brand)
                                if (c.number.isNotBlank()) addSectionField("ccnum", "number", "creditCardNumber", c.number)
                                if (c.code.isNotBlank()) addSectionField("cvv", "verification number", "concealed", c.code)
                                val y = c.expYear.filter(Char::isDigit).let { if (it.length == 2) "20$it" else it }
                                val m = c.expMonth.filter(Char::isDigit).padStart(2, '0')
                                val ymInt = (y + m).toIntOrNull()
                                if (ymInt != null && y.length == 4 && m.length == 2) {
                                    addJsonObject {
                                        put("title", "expiry date")
                                        put("id", "expiry")
                                        putJsonObject("value") { put("monthYear", ymInt) }
                                    }
                                }
                            }
                        }
                    }

                    if (item.totp != null || exportFields.isNotEmpty()) {
                        addJsonObject {
                            put("title", "Details")
                            put("name", "Section_${compactUuid().take(8)}")
                            putJsonArray("fields") {
                                item.totp?.let { otp ->
                                    val uri = KeePassTotpCodec.buildOtpAuthUri(otp, item.title)
                                    addSectionField("TOTP_${compactUuid().take(8)}", "one-time password", "totp", uri)
                                }
                                exportFields.forEachIndexed { idx, cf ->
                                    addSectionField(
                                        id = "field_$idx",
                                        title = cf.name.ifBlank { "Field ${idx + 1}" },
                                        valueKey = if (cf.isHidden) "concealed" else "string",
                                        value = cf.value
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun JsonArrayBuilder.addSectionField(id: String, title: String, valueKey: String, value: String) {
        addJsonObject {
            put("title", title)
            put("id", id)
            putJsonObject("value") { put(valueKey, value) }
        }
    }

    private fun extractTypedValue(valueObj: JsonObject): Pair<String, Boolean> {
        valueObj.str("concealed")?.let { return it to true }
        valueObj.str("string")?.let { return it to false }
        valueObj.str("url")?.let { return it to false }
        valueObj.str("email")?.let { return it to false }
        valueObj.str("phone")?.let { return it to false }
        valueObj.str("creditCardNumber")?.let { return it to true }
        valueObj.str("creditCardType")?.let { return it to false }
        valueObj.longVal("date")?.let { return it.toString() to false }
        valueObj.longVal("monthYear")?.let { return it.toString() to false }
        return if(valueObj.isEmpty()) "" to false else valueObj.toString() to true
    }

    private fun extractExportData(bytes: ByteArray): String? {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "export.data") {
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = zis.read(buf)
                        if (n <= 0) break
                        total += n
                        require(total <= MAX_EXPORT_DATA_BYTES) { "1PUX export.data exceeds 32 MiB limit" }
                        out.write(buf, 0, n)
                    }
                    return out.toByteArray().toString(Charsets.UTF_8)
                }
                entry = zis.nextEntry
            }
        }
        return null
    }

    private fun compactUuid(): String = UUID.randomUUID().toString().replace("-", "").lowercase()
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.longVal(key: String): Long? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
}
