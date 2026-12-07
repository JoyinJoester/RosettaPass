package takagi.ru.rosettapass.codec.csv

import kotlinx.serialization.json.*
import takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec
import takagi.ru.rosettapass.model.*
import java.io.StringReader
import java.util.Locale

/** Native CSV dialects, with strict row boundaries and no trimming of credential values. */
object ManagerCsvAdapter {
    private val identityColumns = linkedMapOf("full_name" to "firstName", "phone_number" to "phone", "email" to "email", "address1" to "address1", "address2" to "address2", "city" to "city", "country" to "country", "state" to "state", "zipcode" to "postalCode")
    val formats = setOf(FormatId.LASTPASS_CSV, FormatId.NORDPASS_CSV, FormatId.DASHLANE_CSV)
    fun detect(headers: Set<String>): FormatId? = when {
        "grouping" in headers && "extra" in headers && "password" in headers -> FormatId.LASTPASS_CSV
        "type" in headers && ("cardholdername" in headers || "additional_urls" in headers) -> FormatId.NORDPASS_CSV
        "username2" in headers && "title" in headers -> FormatId.DASHLANE_CSV
        "cc_number" in headers && "account_name" in headers -> FormatId.DASHLANE_CSV
        headers == setOf("title", "note") -> FormatId.DASHLANE_CSV
        else -> null
    }

    fun importCsv(text: String, format: FormatId, label: String): VaultBundle {
        val reader = StringReader(text.removePrefix("\uFEFF")).buffered()
        val first = CsvRecords.read(reader) ?: return VaultBundle(label, format, emptyList())
        val delimiter = CsvRecords.delimiter(first)
        val headers = CsvRecords.fields(first, delimiter).map { it.trim().lowercase(Locale.ROOT) }
        require(headers.distinct().size == headers.size) { "CSV contains duplicate columns" }
        require(when (format) {
            FormatId.LASTPASS_CSV -> headers.containsAll(listOf("url", "username", "password", "extra", "name", "grouping", "fav"))
            FormatId.NORDPASS_CSV -> headers.containsAll(listOf("name", "type", "note"))
            FormatId.DASHLANE_CSV -> detect(headers.toSet()) == format
            else -> false
        }) { "CSV headers do not match the selected password manager" }
        val items = mutableListOf<VaultItem>()
        val warnings = mutableListOf<String>()
        var row = 1
        var records = 0
        while (true) {
            val record = CsvRecords.read(reader) ?: break
            row++
            if (record.isBlank()) continue
            records++
            val values = CsvRecords.fields(record, delimiter)
            require(values.size == headers.size) { "CSV row $row has a different column count" }
            if (values.all(String::isEmpty)) continue
            val data = headers.zip(values).toMap()
            fun v(name: String) = data[name].orEmpty()
            try {
                var type = ItemType.LOGIN
                val fields = mutableListOf<CustomField>()
                var urls = listOfNotNull(v("url").takeIf(String::isNotEmpty))
                var card: CardCredential? = null
                var title = v(if (format == FormatId.DASHLANE_CSV) "title" else "name")
                var notes = v(if (format == FormatId.LASTPASS_CSV) "extra" else "note")
                val folder = v(when (format) { FormatId.LASTPASS_CSV -> "grouping"; FormatId.DASHLANE_CSV -> "category"; else -> "folder" })
                when (format) {
                    FormatId.LASTPASS_CSV -> if (v("url") == "http://sn") { type = ItemType.NOTE; urls = emptyList() }
                    FormatId.NORDPASS_CSV -> {
                        type = when (v("type")) {
                            "password" -> ItemType.LOGIN; "note" -> ItemType.NOTE; "credit_card" -> ItemType.CARD; "identity" -> ItemType.IDENTITY
                            else -> { warnings += "CSV row $row: unsupported NordPass record type"; continue }
                        }
                        if (v("additional_urls").isNotEmpty()) urls = urls + Json.parseToJsonElement(v("additional_urls")).jsonArray.map { it.jsonPrimitive.content }
                        if (v("custom_fields").isNotEmpty()) Json.parseToJsonElement(v("custom_fields")).jsonArray.forEach {
                            val f = it.jsonObject
                            val kind = f["type"]?.jsonPrimitive?.content.orEmpty()
                            if (kind !in setOf("text", "hidden")) warnings += "CSV row $row: custom field type mapped to text"
                            fields += CustomField(f["label"]!!.jsonPrimitive.content, f["value"]!!.jsonPrimitive.content, kind == "hidden")
                        }
                        if (type == ItemType.CARD) {
                            val expiry = v("expirydate").split('/').map(String::trim)
                            require(v("expirydate").isEmpty() || expiry.size == 2) { "Invalid expiry" }
                            card = CardCredential(v("cardholdername"), number = v("cardnumber"), code = v("cvc"),
                                expMonth = expiry.getOrElse(0) { "" }, expYear = expiry.getOrElse(1) { "" })
                            if (v("zipcode").isNotEmpty()) fields += CustomField("NordPass:zipcode", v("zipcode"))
                        }
                    }
                    FormatId.DASHLANE_CSV -> when {
                        "cc_number" in headers -> {
                            if (v("type") !in setOf("credit_card", "payment_card")) { warnings += "CSV row $row: unsupported Dashlane payment type"; continue }
                            type = ItemType.CARD
                            title = v("name").ifEmpty { v("account_name") }
                            card = CardCredential(v("account_name"), number = v("cc_number"), code = v("code"),
                                expMonth = v("expiration_month"), expYear = v("expiration_year"))
                        }
                        headers.toSet() == setOf("title", "note") -> type = ItemType.NOTE
                        else -> listOf("username2", "username3").forEach { key -> if (v(key).isNotEmpty()) fields += CustomField("Dashlane:$key", v(key)) }
                    }
                    else -> Unit
                }
                val otpRaw = if (format == FormatId.DASHLANE_CSV) v("otpurl").ifEmpty { v("otpsecret") } else v("totp")
                val otp = if (otpRaw.isEmpty()) null else requireNotNull(KeePassTotpCodec.parse(KeePassTotpCodec.Fields(
                    otp = otpRaw, issuer = title, accountName = v("username")))) { "Invalid OTP" }
                val mapped = when (format) {
                    FormatId.LASTPASS_CSV -> setOf("url", "username", "password", "extra", "name", "grouping", "fav", "totp")
                    FormatId.NORDPASS_CSV -> setOf("name", "url", "additional_urls", "username", "password", "note", "cardholdername", "cardnumber",
                        "cvc", "expirydate", "zipcode", "folder", "type", "custom_fields")
                    else -> setOf("username", "username2", "username3", "title", "password", "note", "url", "category", "otpurl", "otpsecret",
                        "type", "account_name", "name", "cc_number", "code", "expiration_month", "expiration_year")
                }
                data.filter { (key, value) -> key !in mapped && !(type == ItemType.IDENTITY && key in identityColumns) && value.isNotEmpty() }.forEach { (key, value) ->
                    fields += CustomField("${format.shortBadge}:$key", value, isHidden = true)
                    warnings += "CSV row $row: additional columns preserved as hidden text fields"
                }
                items += VaultItem(type = type, title = title, username = if (type == ItemType.LOGIN) v("username") else "",
                    password = if (type == ItemType.LOGIN) v("password") else "", urls = urls, notes = notes, folder = folder,
                    favorite = v("fav") == "1", card = card, customFields = fields, totp = otp,
                    structuredFields = if(type == ItemType.IDENTITY) identityColumns.entries.filter { v(it.key).isNotEmpty() }.associate { it.value to v(it.key) } else emptyMap())
            } catch (_: Exception) { throw IllegalArgumentException("Invalid $format record at CSV row $row") }
        }
        return VaultBundle(label, format, items, warnings.distinct(), SourceAccounting(records, items.size, records - items.size))
    }

    fun exportCsv(items: List<VaultItem>, format: FormatId): Pair<ByteArray, List<String>> {
        val headers = when (format) {
            FormatId.LASTPASS_CSV -> listOf("url", "username", "password", "extra", "name", "grouping", "fav", "totp")
            FormatId.NORDPASS_CSV -> listOf("name", "url", "additional_urls", "username", "password", "note", "cardholdername", "cardnumber", "cvc", "expirydate", "zipcode", "folder", "full_name", "phone_number", "email", "address1", "address2", "city", "country", "state", "type", "custom_fields")
            FormatId.DASHLANE_CSV -> listOf("username", "username2", "username3", "title", "password", "note", "url", "category", "otpUrl")
            else -> error("Unsupported manager CSV")
        }
        val eligible = items.filter { canExport(it, format) }
        val out = StringBuilder(CsvRecords.row(*headers.toTypedArray())).append("\r\n")
        for (item in eligible) {
            val otp = item.totp?.let { KeePassTotpCodec.buildOtpAuthUri(it, item.title) }.orEmpty()
            val values = when (format) {
                FormatId.LASTPASS_CSV -> listOf(if (item.type == ItemType.NOTE) "http://sn" else item.urls.firstOrNull().orEmpty(), item.username, item.password,
                    item.notes, item.title, item.folder, if (item.favorite) "1" else "0", otp)
                FormatId.DASHLANE_CSV -> listOf(item.username, item.customFields.firstOrNull { it.name == "Dashlane:username2" }?.value.orEmpty(),
                    item.customFields.firstOrNull { it.name == "Dashlane:username3" }?.value.orEmpty(), item.title, item.password, item.notes,
                    item.urls.firstOrNull().orEmpty(), item.folder, otp)
                else -> listOf(item.title, item.urls.firstOrNull().orEmpty(), JsonArray(item.urls.drop(1).map(::JsonPrimitive)).toString(), item.username, item.password, item.notes,
                    item.card?.cardholderName.orEmpty(), item.card?.number.orEmpty(), item.card?.code.orEmpty(),
                    item.card?.let { "${it.expMonth}/${it.expYear}" }.orEmpty(), item.structuredFields["postalCode"].orEmpty(), item.folder, item.structuredFields["firstName"].orEmpty(), item.structuredFields["phone"].orEmpty(), item.structuredFields["email"].orEmpty(),
                    item.structuredFields["address1"].orEmpty(), item.structuredFields["address2"].orEmpty(), item.structuredFields["city"].orEmpty(), item.structuredFields["country"].orEmpty(), item.structuredFields["state"].orEmpty(),
                    when (item.type) { ItemType.CARD -> "credit_card"; ItemType.NOTE -> "note"; ItemType.IDENTITY -> "identity"; else -> "password" },
                    JsonArray(item.customFields.map { field -> buildJsonObject {
                        put("label", field.name); put("value", field.value); put("type", if (field.isHidden) "hidden" else "text")
                    } }).toString())
            }
            out.append(CsvRecords.row(*values.toTypedArray())).append("\r\n")
        }
        return out.toString().toByteArray() to warnings(items, format, false)
    }

    fun canExport(item: VaultItem, format: FormatId) = when (format) {
        FormatId.DASHLANE_CSV -> item.type == ItemType.LOGIN
        FormatId.LASTPASS_CSV -> item.type in setOf(ItemType.LOGIN, ItemType.NOTE)
        FormatId.NORDPASS_CSV -> item.type in setOf(ItemType.LOGIN, ItemType.NOTE, ItemType.CARD, ItemType.IDENTITY)
        else -> false
    }

    fun warnings(items: List<VaultItem>, format: FormatId, zh: Boolean) = buildList {
        if (items.any { !canExport(it, format) }) add(if (zh) "目标 CSV 不支持部分记录类型，无法写出的条目会跳过" else "Unsupported record types are omitted from this CSV")
        if (format != FormatId.NORDPASS_CSV && items.any { it.urls.size > 1 }) add(if (zh) "目标 CSV 仅保存首个网址" else "This CSV stores only the first URL")
        if (format != FormatId.NORDPASS_CSV && items.any { it.customFields.isNotEmpty() }) add(if (zh) "目标 CSV 不能保留全部自定义字段，请查看逐项检查" else "Not all custom fields fit this CSV; review each field")
    }
}
