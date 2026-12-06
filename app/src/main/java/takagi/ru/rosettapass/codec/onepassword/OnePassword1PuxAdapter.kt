package takagi.ru.rosettapass.codec.onepassword

import kotlinx.serialization.json.*
import takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec
import takagi.ru.rosettapass.model.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Full 1Password Unencrypted Export (.1pux, version 3) bidirectional codec.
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
        val exportDataText = extractExportData(bytes)
            ?: throw IllegalArgumentException("Invalid .1pux archive: missing export.data")
        val root = json.parseToJsonElement(exportDataText.removePrefix("\uFEFF")).jsonObject
        val accounts = (root["accounts"] as? JsonArray).orEmpty()

        val items = mutableListOf<VaultItem>()
        val warnings = mutableListOf<String>()
        var archivedSkipped = 0

        for (accountEl in accounts) {
            val account = accountEl as? JsonObject ?: continue
            val vaults = (account["vaults"] as? JsonArray).orEmpty()
            for (vaultEl in vaults) {
                val vault = vaultEl as? JsonObject ?: continue
                val vaultName = (vault["attrs"] as? JsonObject)?.str("name").orEmpty()
                val vaultItems = (vault["items"] as? JsonArray).orEmpty()
                for (itemEl in vaultItems) {
                    val obj = itemEl as? JsonObject ?: continue
                    val state = obj.str("state").orEmpty()
                    if (state.equals("archived", ignoreCase = true) || state.equals("deleted", ignoreCase = true)) {
                        archivedSkipped++
                        continue
                    }
                    parseItem(obj, vaultName)?.let(items::add)
                }
            }
        }

        if (archivedSkipped > 0) {
            warnings += "Skipped $archivedSkipped archived/deleted 1Password item(s)."
        }

        return VaultBundle(
            sourceLabel = sourceLabel,
            sourceFormat = FormatId.ONEPASSWORD_1PUX,
            items = items,
            warnings = warnings
        )
    }

    fun export1Pux(items: List<VaultItem>): Pair<ByteArray, List<String>> {
        val warnings = mutableListOf<String>()
        val passkeyCount = items.count { it.passkey != null }
        if (passkeyCount > 0) {
            warnings += "1Password .1pux does not support exporting Passkey private keys ($passkeyCount passkey(s) omitted)."
        }

        val nowSec = System.currentTimeMillis() / 1000L
        val groupedByVault = linkedMapOf<String, MutableList<VaultItem>>()
        for (item in items) {
            if (item.type == ItemType.PASSKEY && item.username.isBlank() && item.password.isBlank() && item.totp == null && item.notes.isBlank()) {
                continue
            }
            val vaultName = item.folder.trim().ifBlank { "Personal" }
            groupedByVault.getOrPut(vaultName) { mutableListOf() }.add(item)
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
                                    vaultItems.forEach { item ->
                                        add(encodeItem(item, nowSec))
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
            zos.write(json.encodeToString(JsonObject.serializer(), exportData).toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return baos.toByteArray() to warnings
    }

    private fun parseItem(obj: JsonObject, vaultName: String): VaultItem? {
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
                if (textVal.isNotBlank()) {
                    customFields += CustomField(fieldTitle, textVal, isHidden = isHidden)
                }
            }
        }

        return when (category) {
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
    }

    private fun encodeItem(item: VaultItem, fallbackNowSec: Long): JsonObject {
        val categoryUuid = when (item.type) {
            ItemType.LOGIN, ItemType.TOTP, ItemType.PASSKEY -> "001"
            ItemType.CARD -> "002"
            ItemType.NOTE -> "003"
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

                putJsonArray("sections") {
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

                    if (item.totp != null || item.customFields.isNotEmpty()) {
                        addJsonObject {
                            put("title", "Details")
                            put("name", "Section_${compactUuid().take(8)}")
                            putJsonArray("fields") {
                                item.totp?.let { otp ->
                                    val uri = KeePassTotpCodec.buildOtpAuthUri(otp, item.title)
                                    addSectionField("TOTP_${compactUuid().take(8)}", "one-time password", "totp", uri)
                                }
                                item.customFields.forEachIndexed { idx, cf ->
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
        return "" to false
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
