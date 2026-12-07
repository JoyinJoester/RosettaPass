package takagi.ru.rosettapass.codec

import kotlinx.serialization.json.*
import takagi.ru.rosettapass.codec.csv.CsvText
import takagi.ru.rosettapass.codec.csv.ManagerCsvAdapter
import takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec
import takagi.ru.rosettapass.codec.monica.MonicaArchive
import takagi.ru.rosettapass.model.*

/** Native archive readers share the existing bounded, in-memory ZIP reader. */
object NativeBackupAdapter {
    private val dashlaneFiles = setOf("credentials.csv", "securenotes.csv", "payments.csv")
    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    fun detect(bytes: ByteArray): FormatId? {
        if (MonicaArchive.isZip(bytes)) {
            var proton = false
            var dashlane = false
            MonicaArchive.read(bytes) { name, data ->
                if (name.substringAfterLast('/') in dashlaneFiles) dashlane = true
                if (name.substringAfterLast('/') == "data.json" && looksLikeProton(data)) proton = true
            }
            require(!(proton && dashlane)) { "Ambiguous backup archive" }
            return when { proton -> FormatId.PROTON_PASS_JSON; dashlane -> FormatId.DASHLANE_ZIP; else -> null }
        }
        return if (looksLikeProton(bytes)) FormatId.PROTON_PASS_JSON else null
    }

    private fun looksLikeProton(bytes: ByteArray): Boolean = runCatching {
        val root = Json.parseToJsonElement(CsvText.decode(bytes)) as? JsonObject ?: return false
        root["vaults"] is JsonObject || (root["encrypted"] == JsonPrimitive(true) && root["version"] != null)
    }.getOrDefault(false)

    fun importBytes(bytes: ByteArray, format: FormatId, label: String): VaultBundle {
        require(bytes.size <= MonicaArchive.MAX_BYTES) { "Backup exceeds 64 MiB" }
        if (!MonicaArchive.isZip(bytes)) {
            require(format == FormatId.PROTON_PASS_JSON)
            return importProton(bytes, label)
        }
        val items = mutableListOf<VaultItem>()
        val warnings = mutableListOf<String>()
        val accounting = mutableListOf<SourceAccounting>()
        var dataFiles = 0
        var ignored = 0
        MonicaArchive.read(bytes) { name, data ->
            val base = name.substringAfterLast('/')
            val bundle = when {
                format == FormatId.PROTON_PASS_JSON && base == "data.json" -> {
                    require(++dataFiles == 1) { "Multiple Proton data files in one archive" }
                    importProton(data, label)
                }
                format == FormatId.DASHLANE_ZIP && base in dashlaneFiles -> {
                    dataFiles++
                    ManagerCsvAdapter.importCsv(CsvText.decode(data), FormatId.DASHLANE_CSV, label)
                }
                else -> { ignored++; null }
            }
            if (bundle != null) { items += bundle.items; warnings += bundle.warnings; accounting += bundle.accounting }
        }
        require(dataFiles > 0) { "No supported data files in archive" }
        if (ignored > 0) warnings += "Archive: $ignored unsupported file(s), categories or attachments were not converted"
        return VaultBundle(label, format, items, warnings.distinct(), SourceAccounting(
            accounting.sumOf { it.total }, items.size, accounting.sumOf { it.skipped }, accounting.sumOf { it.downgraded },
            accounting.sumOf { it.attachments }, accounting.sumOf { it.history }, ignored == 0 && accounting.all { it.complete }))
    }

    private fun importProton(bytes: ByteArray, label: String): VaultBundle {
        val root = try { Json.parseToJsonElement(CsvText.decode(bytes)).jsonObject }
        catch (_: Exception) { throw IllegalArgumentException("Invalid Proton Pass JSON") }
        require(root["encrypted"] != JsonPrimitive(true)) { "Encrypted Proton Pass backups are not supported; export unencrypted JSON in Proton Pass" }
        require(root.text("version").substringBefore('.') == "1") { "Unsupported Proton Pass backup version" }
        val vaults = root["vaults"] as? JsonObject ?: throw IllegalArgumentException("Missing Proton vaults")
        val items = mutableListOf<VaultItem>()
        val warnings = mutableListOf<String>()
        var row = 0
        var attachments = 0
        var downgraded = 0
        for (vaultValue in vaults.values) {
            val vault = vaultValue as? JsonObject ?: throw IllegalArgumentException("Invalid Proton vault")
            val rows = vault["items"] as? JsonArray ?: throw IllegalArgumentException("Missing Proton items")
            for (value in rows) {
                ConversionWork.checkpoint()
                row++
                try {
                    val source = value.jsonObject
                    attachments += (source["files"] as? JsonArray).orEmpty().size
                    if (source["state"]?.jsonPrimitive?.intOrNull == 2) { warnings += "Proton record $row: trashed item skipped"; continue }
                    require(source["state"]?.jsonPrimitive?.intOrNull in listOf(null, 1))
                    val data = source["data"]!!.jsonObject
                    val kind = when (data.text("type")) {
                        "login" -> ItemType.LOGIN; "note" -> ItemType.NOTE; "creditCard" -> ItemType.CARD
                        "identity" -> ItemType.IDENTITY; "sshKey" -> ItemType.SSH_KEY; "wifi" -> ItemType.WIFI
                        else -> { warnings += "Proton record $row: unsupported item type skipped"; continue }
                    }
                    val meta = data["metadata"]!!.jsonObject
                    val content = (data["content"] as? JsonObject) ?: buildJsonObject { }
                    val warningsBefore = warnings.size
                    val fields = mutableListOf<CustomField>()
                    for (f in (data["extraFields"] as? JsonArray).orEmpty()) {
                        val field = f.jsonObject
                        val fieldData = field["data"]!!.jsonObject
                        val key = when (field.text("type")) {
                            "text", "hidden" -> "content"; "timestamp" -> "timestamp"; "totp" -> "totpUri"
                            else -> { warnings += "Proton record $row: unsupported custom field skipped"; continue }
                        }
                        fields += CustomField(field.text("fieldName"), fieldData.text(key), field.text("type") in setOf("hidden", "totp"))
                        if (key != "content") warnings += "Proton record $row: custom field retained as text"
                    }
                    val structured = linkedMapOf<String, String>()
                    if(kind in setOf(ItemType.IDENTITY, ItemType.SSH_KEY, ItemType.WIFI)) {
                        val aliases = mapOf("phoneNumber" to "phone", "streetAddress" to "address1", "zipOrPostalCode" to "postalCode",
                            "stateOrProvince" to "state", "countryOrRegion" to "country", "socialSecurityNumber" to "ssn", "fingerprint" to "keyFingerprint")
                        content.forEach { (key, value) ->
                            if(value is JsonPrimitive && value !is JsonNull) structured[aliases[key] ?: key] = value.content
                            else if(value !is JsonNull && value.toString() !in setOf("[]", "{}")) {
                                fields += CustomField("Proton:$key", value.toString(), true)
                                warnings += "Proton record $row: nested structured field retained as JSON text"
                            }
                        }
                    }
                    val username = content.text("itemUsername").ifEmpty { content.text("itemEmail") }
                    if (content.text("itemEmail").isNotEmpty() && content.text("itemEmail") != username)
                        fields += CustomField("Proton:email", content.text("itemEmail"))
                    val otpRaw = content.text("totpUri")
                    val otp = if (otpRaw.isEmpty()) null else requireNotNull(KeePassTotpCodec.parseOtpAuthUri(otpRaw, meta.text("name"), username))
                    if ((content["passkeys"] as? JsonArray)?.isNotEmpty() == true) warnings += "Proton record $row: Passkeys not converted"
                    if ((source["files"] as? JsonArray)?.isNotEmpty() == true) warnings += "Proton record $row: attachments not converted"
                    val expiry = content.text("expirationDate")
                    val expiryParts = expiry.split('-')
                    val card = if (kind == ItemType.CARD) {
                        if (content.text("pin").isNotEmpty()) fields += CustomField("PIN", content.text("pin"), true)
                        require(expiry.isEmpty() || (expiryParts.size == 2 && expiryParts[0].length == 4))
                        CardCredential(content.text("cardholderName"), number = content.text("number"), code = content.text("verificationNumber"),
                            expYear = if (expiry.isEmpty()) "" else expiryParts[0], expMonth = if (expiry.isEmpty()) "" else expiryParts[1])
                    } else null
                    fun time(key: String): Long = source[key]?.jsonPrimitive?.longOrNull?.let { Math.multiplyExact(it, 1000) } ?: 0L
                    items += VaultItem(type = kind, title = meta.text("name"), notes = meta.text("note"), folder = vault.text("name"),
                        username = username, password = content.text("password"), urls = (content["urls"] as? JsonArray).orEmpty().map { it.jsonPrimitive.content },
                        favorite = source["pinned"] == JsonPrimitive(true), customFields = fields, totp = otp, card = card, structuredFields = structured,
                        createdAt = time("createTime"), modifiedAt = time("modifyTime"))
                    if (warnings.size > warningsBefore) downgraded++
                } catch (_: Exception) { throw IllegalArgumentException("Invalid Proton Pass record $row") }
            }
        }
        return VaultBundle(label, FormatId.PROTON_PASS_JSON, items, warnings.distinct(),
            SourceAccounting(row, items.size, row - items.size, downgraded = downgraded, attachments = attachments))
    }
}
