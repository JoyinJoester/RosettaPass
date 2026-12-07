package takagi.ru.rosettapass.codec.monica

import kotlinx.serialization.json.*
import takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec
import takagi.ru.rosettapass.codec.passkey.PasskeyPrivateKeySupport
import takagi.ru.rosettapass.codec.passkey.CxfPasskeyMaterial
import takagi.ru.rosettapass.model.*
import java.util.Base64

internal object MonicaRecords {
    fun kind(record: JsonObject, fileName: String = ""): String? {
        val directory = fileName.replace('\\', '/').split('/').dropLast(1).lastOrNull().orEmpty()
        return when (directory) {
            "passwords" -> "PASSWORD"
            "notes" -> "NOTE"
            "totp", "authenticators" -> "TOTP"
            "bank_cards" -> "BANK_CARD"
            "passkeys" -> "PASSKEY"
            "documents", "billing_addresses", "payment_accounts" -> "UNSUPPORTED"
            else -> when {
                record["credentialId"] != null && record["rpId"] != null -> "PASSKEY"
                record["itemType"] != null -> record.str("itemType").uppercase()
                record["password"] != null && record["title"] != null &&
                    (record["website"] != null || record["username"] != null) -> "PASSWORD"
                record["itemData"] != null -> {
                    val data = runCatching { payload(record) }.getOrNull()
                    when {
                        data?.containsKey("secret") == true -> "TOTP"
                        data?.containsKey("cardNumber") == true -> "BANK_CARD"
                        data?.containsKey("content") == true || fileName.substringAfterLast('/').startsWith("note_") -> "NOTE"
                        else -> null
                    }
                }
                else -> null
            }
        }
    }

    fun decode(record: JsonObject, kind: String, batch: String, portable: Boolean): VaultItem {
        fun secret(value: String): String {
            if (!portable) {
                val candidate = value.trim()
                val prefix = listOf("MDK|", "V2|", "C2|").firstOrNull(candidate::startsWith)
                if (prefix != null && !runCatching {
                    Base64.getMimeDecoder().decode(candidate.substring(prefix.length)).size < 28
                }.getOrDefault(true)) throw MonicaRecordException("跳过仅原设备可解密的旧版数据，请从 Monica 重新导出便携备份")
            }
            return value
        }
        val title = record.str("title").ifBlank { record.str("rpName").ifBlank { "Untitled" } }
        val created = record.long("createdAt", System.currentTimeMillis())
        val base = VaultItem(
            type = ItemType.LOGIN, title = title,
            folder = record.str("categoryName").ifBlank { record.str("keepassGroupPath") },
            favorite = record.bool("isFavorite"), notes = record.str("notes"),
            createdAt = created, modifiedAt = record.long("updatedAt", created),
            customFields = fields(record["customFields"]),
            monicaSource = MonicaSourceRecord(kind, record, batch)
        )
        return when (kind) {
            "PASSWORD" -> {
                val data = if ("itemData" in record) passwordData(record.str("itemData")) else record
                require(data.containsKey("password") && data.containsKey("username"))
                val auth = secret(record.str("authenticatorKey"))
                val otp = auth.takeIf(String::isNotEmpty)?.let {
                    requireNotNull(KeePassTotpCodec.parse(KeePassTotpCodec.Fields(otp = it, issuer = title, accountName = data.str("username")))) {
                        "Invalid Monica authenticator key"
                    }
                }
                val apps = record.str("appPackageName").takeIf(String::isNotEmpty)?.let {
                    JsonArray(listOf(buildJsonObject { put("packageName", it); put("name", record.str("appName")) }))
                } ?: JsonArray(emptyList())
                base.copy(username = data.str("username"), password = secret(data.str("password")),
                    urls = listOf(data.str("website")).filter(String::isNotEmpty), totp = otp, androidApps = apps,
                    customFields = (base.customFields + listOf("email", "phone", "addressLine", "city", "state", "zipCode", "country",
                        "sshKeyData", "wifiMetadata", "creditCardNumber", "creditCardHolder", "creditCardExpiry", "creditCardCVV")
                        .mapNotNull { key -> (data.str(key).ifEmpty { record.str(key) }).takeIf(String::isNotEmpty)?.let {
                            CustomField(key, secret(it), key in setOf("sshKeyData", "wifiMetadata", "creditCardNumber", "creditCardCVV"))
                        } }).distinct())
            }
            "NOTE" -> {
                require(record.containsKey("itemData"))
                val raw = secret((record["itemData"] as? JsonObject)?.toString() ?: record.str("itemData"))
                val data = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
                val body = data?.str("content") ?: raw
                base.copy(type = ItemType.NOTE,
                    notes = listOf(body, base.notes).filter(String::isNotEmpty).distinct().joinToString("\n\n"),
                    customFields = base.customFields + fields(data?.get("customFields")))
            }
            "TOTP" -> {
                val data = payload(record, ::secret)
                val otp = OtpCredential(
                    secret = secret(data.required("secret")), issuer = data.str("issuer"), accountName = data.str("accountName"),
                    period = data.int("period", 30), digits = data.int("digits", 6), algorithm = data.str("algorithm").ifEmpty { "SHA1" },
                    otpType = OtpType.valueOf(data.str("otpType").ifEmpty { "TOTP" }), counter = data.long("counter"), pin = secret(data.str("pin"))
                )
                require(otp.period > 0 && otp.digits in 1..10 && otp.counter >= 0) { "Invalid Monica OTP parameters" }
                base.copy(type = ItemType.TOTP, totp = otp, username = otp.accountName)
            }
            "BANK_CARD" -> {
                val data = payload(record, ::secret)
                base.copy(type = ItemType.CARD, card = CardCredential(
                    cardholderName = data.str("cardholderName"), brand = data.str("brand").ifBlank { data.str("bankName") },
                    number = secret(data.str("cardNumber")), expMonth = data.str("expiryMonth"), expYear = data.str("expiryYear"), code = secret(data.str("cvv"))
                ), customFields = base.customFields + fields(data["customFields"]))
            }
            "PASSKEY" -> {
                val key = PasskeyPrivateKeySupport.decodeFlexiblePrivateKey(secret(record.str("privateKeyAlias")))
                    ?: throw MonicaRecordException("跳过缺少可迁移私钥的通行密钥，请从 Monica 导出加密备份")
                val algorithm = record.int("publicKeyAlgorithm", key.publicKeyAlgorithm)
                val (encoded, publicKey) = try {
                    val material = requireNotNull(CxfPasskeyMaterial.decode(key.pkcs8Bytes, algorithm))
                    require(algorithm == material.algorithm)
                    if (record.str("publicKey").isNotEmpty()) require(CxfPasskeyMaterial.matchesPublicKey(material,
                        Base64.getDecoder().decode(record.str("publicKey"))))
                    Base64.getUrlEncoder().withoutPadding().encodeToString(key.pkcs8Bytes) to material.cosePublicKey
                } finally { key.pkcs8Bytes.fill(0) }
                base.copy(type = ItemType.PASSKEY, username = record.str("userName"), passkey = PasskeyCredential(
                    credentialId = record.required("credentialId"), rpId = record.required("rpId"), rpName = record.str("rpName"),
                    username = record.str("userName"), userDisplayName = record.str("userDisplayName"), userHandle = record.str("userId"),
                    privateKeyPkcs8Base64Url = encoded, algorithm = algorithm,
                    cosePublicKey = publicKey, signCount = record.long("signCount"), discoverable = record.bool("isDiscoverable", true),
                    backupEligible = (record["backupEligible"] as? JsonPrimitive)?.booleanOrNull,
                    backupState = (record["backupState"] as? JsonPrimitive)?.booleanOrNull
                ))
            }
            else -> throw IllegalArgumentException("Unsupported Monica record type")
        }
    }

    fun encode(item: VaultItem, id: Long): Pair<String, JsonObject> {
        val source = item.monicaSource
        val record = source?.record?.toMutableMap() ?: mutableMapOf()
        // Foreign database IDs and stale bindings cannot identify objects in a new backup.
        listOf("categoryId", "keepassDatabaseId", "bitwardenVaultId", "bitwardenFolderId", "boundPasswordId", "boundNoteId", "ssoRefEntryId", "passkeyBindings").forEach(record::remove)
        if (record["customIconType"] == JsonPrimitive("UPLOADED")) {
            listOf("customIconType", "customIconValue", "customIconUpdatedAt").forEach(record::remove)
        }
        record["id"] = JsonPrimitive(id)
        record["title"] = JsonPrimitive(item.title)
        record["categoryName"] = JsonPrimitive(item.folder)
        record["isFavorite"] = JsonPrimitive(item.favorite)
        record["createdAt"] = JsonPrimitive(item.createdAt)
        record["updatedAt"] = JsonPrimitive(item.modifiedAt)
        record["imagePaths"] = JsonPrimitive("[]")
        record["notes"] = JsonPrimitive(item.notes)
        val kind = when (item.type) {
            ItemType.LOGIN -> "PASSWORD"
            ItemType.NOTE, ItemType.IDENTITY, ItemType.ADDRESS, ItemType.SSH_KEY, ItemType.WIFI, ItemType.LICENSE -> "NOTE"
            ItemType.TOTP -> "TOTP"
            ItemType.CARD -> "BANK_CARD"
            ItemType.PASSKEY -> "PASSKEY"
        }
        record["itemType"] = JsonPrimitive(kind)
        when (item.type) {
            ItemType.LOGIN -> {
                record.remove("itemData")
                record["username"] = JsonPrimitive(item.username)
                record["password"] = JsonPrimitive(item.password)
                record["website"] = JsonPrimitive(item.urls.firstOrNull().orEmpty())
                record["authenticatorKey"] = JsonPrimitive(item.totp?.let { KeePassTotpCodec.buildOtpAuthUri(it, item.title) }.orEmpty())
                record["customFields"] = JsonArray((item.customFields + item.urls.drop(1).mapIndexed { index, url ->
                    CustomField("URL ${index + 2}", url)
                }).map { field -> buildJsonObject {
                    put("title", field.name); put("value", field.value); put("isProtected", field.isHidden)
                } })
                (item.androidApps.firstOrNull() as? JsonObject)?.let { app ->
                    record["appPackageName"] = JsonPrimitive(app.str("packageName")); record["appName"] = JsonPrimitive(app.str("name"))
                }
            }
            ItemType.NOTE, ItemType.IDENTITY, ItemType.ADDRESS, ItemType.SSH_KEY, ItemType.WIFI, ItemType.LICENSE -> {
                if (source?.kind == "NOTE") {
                    // The UI only selects records, so retain native body/tags/custom fields verbatim.
                    record["notes"] = source.record["notes"] ?: JsonPrimitive("")
                } else record["itemData"] = JsonPrimitive(buildJsonObject {
                    put("content", item.notes); put("isMarkdown", false); put("customFields", secureFields(item.customFields))
                }.toString())
            }
            ItemType.TOTP -> {
                val data = source?.record?.let { runCatching { payload(it) }.getOrNull() }?.toMutableMap() ?: mutableMapOf()
                listOf("boundPasswordId", "categoryId", "keepassDatabaseId").forEach(data::remove)
                val otp = requireNotNull(item.totp) { "Missing OTP data" }
                data.putAll(buildJsonObject {
                    put("secret", otp.secret); put("issuer", otp.issuer); put("accountName", otp.accountName)
                    put("period", otp.period); put("digits", otp.digits); put("algorithm", otp.algorithm)
                    put("otpType", otp.otpType.name); put("counter", otp.counter); put("pin", otp.pin)
                })
                record["itemData"] = JsonPrimitive(JsonObject(data).toString())
            }
            ItemType.CARD -> {
                val card = requireNotNull(item.card) { "Missing card data" }
                val data = source?.record?.let { runCatching { payload(it) }.getOrNull() }?.toMutableMap() ?: mutableMapOf()
                data.putAll(buildJsonObject {
                    put("cardNumber", card.number); put("cardholderName", card.cardholderName); put("brand", card.brand)
                    put("expiryMonth", card.expMonth); put("expiryYear", card.expYear); put("cvv", card.code)
                    if (source?.kind != "BANK_CARD") put("customFields", secureFields(item.customFields))
                })
                data.remove("cardFace")
                record["itemData"] = JsonPrimitive(JsonObject(data).toString())
            }
            ItemType.PASSKEY -> {
                val key = requireNotNull(item.passkey) { "Missing Passkey data" }
                val material = requireNotNull(PasskeyPrivateKeySupport.exportPkcs8Base64(key.privateKeyPkcs8Base64Url)) { "Invalid Passkey private key" }
                val keyBytes = Base64.getDecoder().decode(material)
                val publicKey = try {
                    requireNotNull(CxfPasskeyMaterial.decode(keyBytes, key.algorithm)).also {
                        require(it.algorithm == key.algorithm) { "Invalid Passkey algorithm" }
                    }.cosePublicKey
                } finally { keyBytes.fill(0) }
                record.putAll(buildJsonObject {
                    put("credentialId", key.credentialId); put("rpId", key.rpId); put("rpName", key.rpName)
                    put("userName", key.username); put("userDisplayName", key.userDisplayName); put("userId", key.userHandle)
                    put("privateKeyAlias", material); put("publicKeyAlgorithm", key.algorithm); put("publicKey", publicKey)
                    put("signCount", key.signCount); put("isDiscoverable", key.discoverable)
                    put("isUserVerificationRequired", source?.record?.bool("isUserVerificationRequired", true) ?: true)
                    put("transports", source?.record?.str("transports")?.ifEmpty { "internal" } ?: "internal")
                    put("passkeyMode", source?.record?.str("passkeyMode")?.ifEmpty { "LEGACY" } ?: "LEGACY")
                    put("backupEligible", key.backupEligible?.let(::JsonPrimitive) ?: JsonNull)
                    put("backupState", key.backupState?.let(::JsonPrimitive) ?: JsonNull)
                })
            }
        }
        return kind to JsonObject(record)
    }

    fun payload(record: JsonObject, decode: (String) -> String = { it }): JsonObject = when (val value = record["itemData"]) {
        is JsonObject -> value
        is JsonPrimitive -> Json.parseToJsonElement(decode(value.content)).jsonObject
        else -> throw IllegalArgumentException("Missing Monica item data")
    }

    private fun passwordData(raw: String): JsonObject = if (raw.trimStart().startsWith('{')) Json.parseToJsonElement(raw).jsonObject else
        JsonObject(raw.split(';').mapNotNull { pair ->
            val index = pair.indexOf(':')
            if (index < 0) null else pair.substring(0, index).trim() to JsonPrimitive(pair.substring(index + 1))
        }.toMap())

    private fun fields(value: JsonElement?): List<CustomField> = (value as? JsonArray).orEmpty().map { element ->
        val field = element.jsonObject
        CustomField(field.str("title").ifEmpty { field.str("label") }, field.str("value"), field.bool("isProtected") || field.str("type") == "HIDDEN")
    }

    private fun secureFields(fields: List<CustomField>) = JsonArray(fields.map { field -> buildJsonObject {
        put("label", field.name); put("value", field.value); put("type", if (field.isHidden) "HIDDEN" else "TEXT")
    } })
}

internal fun JsonObject.str(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
internal fun JsonObject.required(key: String): String = str(key).also { require(it.isNotEmpty()) { "Missing Monica credential field" } }
internal fun JsonObject.long(key: String, default: Long = 0) = (this[key] as? JsonPrimitive)?.longOrNull ?: default
internal fun JsonObject.int(key: String, default: Int = 0) = (this[key] as? JsonPrimitive)?.intOrNull ?: default
internal fun JsonObject.bool(key: String, default: Boolean = false) = (this[key] as? JsonPrimitive)?.booleanOrNull ?: default
