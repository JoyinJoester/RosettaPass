package takagi.ru.rosettapass.codec.bitwarden

import kotlinx.serialization.json.*
import takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec
import takagi.ru.rosettapass.codec.passkey.CxfPasskeyMaterial
import takagi.ru.rosettapass.codec.passkey.PasskeyCredentialIdCodec
import takagi.ru.rosettapass.codec.passkey.PasskeyPrivateKeySupport
import takagi.ru.rosettapass.model.*
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.UUID

object BitwardenFormatAdapter {
    private const val MAX_PLAINTEXT_BYTES = 16 * 1024 * 1024
    private const val MAX_FILE_BYTES = 24 * 1024 * 1024
    private val uuidRegex = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    private val prettyJson = Json { prettyPrint = true }

    data class Kdf(
        val type: Int = 0,
        val iterations: Int = 600_000,
        val memory: Int? = null,
        val parallelism: Int? = null
    ) {
        fun validate() {
            require(
                when (type) {
                    0 -> iterations in 1..2_000_000 && memory == null && parallelism == null
                    1 -> iterations in 1..10 && memory in 8..128 && parallelism in 1..8 &&
                        memory!!.toLong() * iterations <= 512 && memory * 1024 >= parallelism!! * 8
                    else -> false
                }
            ) { "Unsupported Bitwarden KDF parameters" }
        }
    }

    fun looksLikeBitwardenJson(bytes: ByteArray): Boolean = runCatching {
        val text = decodeUtf8(bytes).removePrefix("\uFEFF").trimStart()
        if (!text.startsWith("{")) return false
        val root = Json.parseToJsonElement(text) as? JsonObject ?: return false
        val hasEncryptedFlag = root["encrypted"] is JsonPrimitive
        val isPasswordProtected = root["encrypted"] == JsonPrimitive(true) &&
            root["passwordProtected"] == JsonPrimitive(true) && root["data"] != null
        val isPlaintext = hasEncryptedFlag && root["items"] is JsonArray
        isPasswordProtected || isPlaintext
    }.getOrDefault(false)

    fun requiresPassword(bytes: ByteArray): Boolean = runCatching {
        val root = readRoot(bytes, MAX_FILE_BYTES)
        root["encrypted"] == JsonPrimitive(true)
    }.getOrDefault(false)

    fun importJson(bytes: ByteArray, password: String?, sourceLabel: String): VaultBundle {
        var root = readRoot(bytes, MAX_FILE_BYTES)
        val isEncrypted = root["encrypted"] == JsonPrimitive(true)
        if (isEncrypted) {
            require(root["passwordProtected"] == JsonPrimitive(true)) {
                "Account-bound encrypted Bitwarden JSON is not supported; please export password-protected JSON."
            }
            require(!password.isNullOrEmpty()) { "Password required to decrypt Bitwarden JSON" }
            val salt = requireNotNull(root.str("salt")) { "Missing salt in Bitwarden JSON" }
            val kdf = Kdf(
                type = requireNotNull(root.intVal("kdfType")),
                iterations = requireNotNull(root.intVal("kdfIterations")),
                memory = root.optInt("kdfMemory"),
                parallelism = root.optInt("kdfParallelism")
            )
            val key = derive(password, salt, kdf)
            try {
                val validation = decryptEnvelope(requireNotNull(root.str("encKeyValidation_DO_NOT_EDIT")), key, 128)
                try {
                    require(uuidRegex.matches(decodeUtf8(validation))) { "Incorrect Bitwarden export password" }
                } finally {
                    validation.fill(0)
                }
                val plain = decryptEnvelope(requireNotNull(root.str("data")), key, MAX_PLAINTEXT_BYTES)
                try {
                    root = readRoot(plain, MAX_PLAINTEXT_BYTES)
                } finally {
                    plain.fill(0)
                }
            } finally {
                key.clear()
            }
        }

        val folderNames = mutableMapOf<String, String>()
        (root["folders"] as? JsonArray).orEmpty().forEach { el ->
            val f = el as? JsonObject ?: return@forEach
            val fid = f.str("id")
            val fname = f.str("name")
            if (!fid.isNullOrBlank() && !fname.isNullOrBlank()) folderNames[fid] = fname
        }

        val items = mutableListOf<VaultItem>()
        val warnings = mutableListOf<String>()
        val rawItems = (root["items"] as? JsonArray).orEmpty()

        for (el in rawItems) {
            val obj = el as? JsonObject ?: continue
            val name = obj.str("name").orEmpty().ifBlank { "Untitled" }
            val folder = obj.str("folderId")?.let { folderNames[it] }.orEmpty()
            val favorite = (obj["favorite"] as? JsonPrimitive)?.booleanOrNull == true
            val notes = obj.str("notes").orEmpty()
            val createdAt = obj.str("creationDate")?.let { parseIsoMillis(it) } ?: System.currentTimeMillis()
            val modifiedAt = obj.str("revisionDate")?.let { parseIsoMillis(it) } ?: createdAt
            val customFields = (obj["fields"] as? JsonArray).orEmpty().mapNotNull { fel ->
                val fobj = fel as? JsonObject ?: return@mapNotNull null
                val fname = fobj.str("name").orEmpty()
                val fval = fobj.str("value").orEmpty()
                if (fname.isBlank() && fval.isBlank()) null
                else CustomField(fname, fval, isHidden = fobj.intVal("type") == 1)
            }

            when (obj.intVal("type")) {
                1 -> { // Login
                    val login = obj["login"] as? JsonObject
                    val username = login?.str("username").orEmpty()
                    val passwordVal = login?.str("password").orEmpty()
                    val urls = (login?.get("uris") as? JsonArray).orEmpty().mapNotNull { u ->
                        (u as? JsonObject)?.str("uri")?.takeIf { it.isNotBlank() }
                    }
                    val totpRaw = login?.str("totp").orEmpty()
                    val totp = if (totpRaw.isNotBlank()) {
                        KeePassTotpCodec.parse(
                            KeePassTotpCodec.Fields(
                                otp = totpRaw,
                                issuer = name,
                                accountName = username
                            )
                        )
                    } else null

                    val passkeys = (login?.get("fido2Credentials") as? JsonArray).orEmpty().mapNotNull { pel ->
                        parseBitwardenPasskey(pel as? JsonObject, name)
                    }

                    val hasLoginCreds = username.isNotEmpty() || passwordVal.isNotEmpty() || urls.isNotEmpty()
                    if (hasLoginCreds || (passkeys.isEmpty() && totp == null)) {
                        items += VaultItem(
                            type = ItemType.LOGIN,
                            title = name,
                            folder = folder,
                            favorite = favorite,
                            urls = urls,
                            username = username,
                            password = passwordVal,
                            totp = totp,
                            passkey = passkeys.singleOrNull(),
                            notes = notes,
                            customFields = customFields,
                            createdAt = createdAt,
                            modifiedAt = modifiedAt
                        )
                        if (passkeys.size > 1) {
                            passkeys.forEach { pk ->
                                items += VaultItem(
                                    type = ItemType.PASSKEY,
                                    title = name,
                                    folder = folder,
                                    favorite = favorite,
                                    urls = urls,
                                    username = pk.username,
                                    passkey = pk,
                                    notes = notes,
                                    createdAt = createdAt,
                                    modifiedAt = modifiedAt
                                )
                            }
                        }
                    } else if (passkeys.isNotEmpty()) {
                        passkeys.forEachIndexed { idx, pk ->
                            items += VaultItem(
                                type = ItemType.PASSKEY,
                                title = name,
                                folder = folder,
                                favorite = favorite,
                                urls = urls,
                                username = pk.username,
                                totp = if (idx == 0) totp else null,
                                passkey = pk,
                                notes = notes,
                                customFields = customFields,
                                createdAt = createdAt,
                                modifiedAt = modifiedAt
                            )
                        }
                    } else if (totp != null) {
                        items += VaultItem(
                            type = ItemType.TOTP,
                            title = name,
                            folder = folder,
                            favorite = favorite,
                            username = username,
                            totp = totp,
                            notes = notes,
                            customFields = customFields,
                            createdAt = createdAt,
                            modifiedAt = modifiedAt
                        )
                    }
                }

                2 -> { // Secure Note
                    items += VaultItem(
                        type = ItemType.NOTE,
                        title = name,
                        folder = folder,
                        favorite = favorite,
                        notes = notes,
                        customFields = customFields,
                        createdAt = createdAt,
                        modifiedAt = modifiedAt
                    )
                }

                3 -> { // Card
                    val cardObj = obj["card"] as? JsonObject
                    items += VaultItem(
                        type = ItemType.CARD,
                        title = name,
                        folder = folder,
                        favorite = favorite,
                        card = CardCredential(
                            cardholderName = cardObj?.str("cardholderName").orEmpty(),
                            brand = cardObj?.str("brand").orEmpty(),
                            number = cardObj?.str("number").orEmpty(),
                            expMonth = cardObj?.str("expMonth").orEmpty(),
                            expYear = cardObj?.str("expYear").orEmpty(),
                            code = cardObj?.str("code").orEmpty()
                        ),
                        notes = notes,
                        customFields = customFields,
                        createdAt = createdAt,
                        modifiedAt = modifiedAt
                    )
                }

                4, 5 -> {
                    // Identity / SSH Key -> preserve as note with custom fields so nothing is lost
                    val sectionKey = if (obj.intVal("type") == 4) "identity" else "sshKey"
                    val extraFields = (obj[sectionKey] as? JsonObject)?.entries?.mapNotNull { (k, v) ->
                        val text = (v as? JsonPrimitive)?.takeIf { it.isString }?.content
                        if (text.isNullOrBlank()) null else CustomField(k, text, isHidden = k == "privateKey")
                    }.orEmpty()
                    items += VaultItem(
                        type = ItemType.NOTE,
                        title = name,
                        folder = folder,
                        favorite = favorite,
                        notes = notes,
                        customFields = extraFields + customFields,
                        createdAt = createdAt,
                        modifiedAt = modifiedAt
                    )
                }

                else -> warnings += "Skipped unsupported Bitwarden item type for '$name'"
            }
        }

        return VaultBundle(
            sourceLabel = sourceLabel,
            sourceFormat = if (isEncrypted) FormatId.BITWARDEN_JSON_ENCRYPTED else FormatId.BITWARDEN_JSON,
            items = items,
            warnings = warnings
        )
    }

    fun exportJson(items: List<VaultItem>, password: String? = null, kdf: Kdf = Kdf()): Pair<ByteArray, List<String>> {
        val warnings = mutableListOf<String>()
        val folderNameToId = linkedMapOf<String, String>()
        items.map { it.folder.trim() }.filter { it.isNotEmpty() }.distinct().forEach { name ->
            folderNameToId[name] = UUID.randomUUID().toString()
        }

        val foldersJson = buildJsonArray {
            folderNameToId.forEach { (name, id) ->
                addJsonObject {
                    put("id", id)
                    put("name", name)
                }
            }
        }

        var skippedNonEs256Passkeys = 0
        var skippedExtensionPasskeys = 0

        val itemsJson = buildJsonArray {
            for (item in items) {
                val folderId = item.folder.trim().takeIf { it.isNotEmpty() }?.let { folderNameToId[it] }
                val bwType = when (item.type) {
                    ItemType.LOGIN, ItemType.PASSKEY, ItemType.TOTP -> 1
                    ItemType.NOTE -> 2
                    ItemType.CARD -> 3
                }
                val fidoArray = item.passkey?.let { pk ->
                    if (pk.algorithm != PasskeyPrivateKeySupport.ALGORITHM_ES256) {
                        skippedNonEs256Passkeys++
                        null
                    } else if (pk.blobs != null) {
                        skippedExtensionPasskeys++
                        null
                    } else {
                        buildBitwardenPasskeyJson(pk, item.createdAt)
                    }
                }
                // Skip standalone passkey item if its passkey couldn't be exported and it has no login/totp
                if (item.type == ItemType.PASSKEY && fidoArray == null && item.username.isBlank() && item.password.isBlank() && item.totp == null) {
                    continue
                }

                addJsonObject {
                    put("id", UUID.randomUUID().toString())
                    put("organizationId", JsonNull)
                    put("folderId", folderId?.let(::JsonPrimitive) ?: JsonNull)
                    put("type", bwType)
                    put("reprompt", 0)
                    put("name", item.title.ifBlank { "Untitled" })
                    put("notes", item.notes.ifBlank { null }?.let(::JsonPrimitive) ?: JsonNull)
                    put("favorite", item.favorite)
                    put("creationDate", Instant.ofEpochMilli(item.createdAt.coerceAtLeast(0)).toString())
                    put("revisionDate", Instant.ofEpochMilli(item.modifiedAt.coerceAtLeast(0)).toString())

                    if (item.customFields.isNotEmpty()) {
                        putJsonArray("fields") {
                            item.customFields.forEach { cf ->
                                addJsonObject {
                                    put("name", cf.name)
                                    put("value", cf.value)
                                    put("type", if (cf.isHidden) 1 else 0)
                                    put("linkedId", JsonNull)
                                }
                            }
                        }
                    }

                    when (bwType) {
                        1 -> {
                            putJsonObject("login") {
                                put("username", item.username.ifBlank { null }?.let(::JsonPrimitive) ?: JsonNull)
                                put("password", item.password.ifBlank { null }?.let(::JsonPrimitive) ?: JsonNull)
                                val totpUri = item.totp?.let { KeePassTotpCodec.buildOtpAuthUri(it, item.title) }
                                put("totp", totpUri?.let(::JsonPrimitive) ?: JsonNull)
                                putJsonArray("uris") {
                                    item.urls.filter { it.isNotBlank() }.forEach { url ->
                                        addJsonObject {
                                            put("match", JsonNull)
                                            put("uri", url)
                                        }
                                    }
                                }
                                if (fidoArray != null) {
                                    putJsonArray("fido2Credentials") { add(fidoArray) }
                                }
                            }
                        }

                        2 -> {
                            putJsonObject("secureNote") { put("type", 0) }
                        }

                        3 -> {
                            val c = item.card ?: CardCredential()
                            putJsonObject("card") {
                                put("cardholderName", c.cardholderName.ifBlank { null }?.let(::JsonPrimitive) ?: JsonNull)
                                put("brand", c.brand.ifBlank { null }?.let(::JsonPrimitive) ?: JsonNull)
                                put("number", c.number.ifBlank { null }?.let(::JsonPrimitive) ?: JsonNull)
                                put("expMonth", c.expMonth.ifBlank { null }?.let(::JsonPrimitive) ?: JsonNull)
                                put("expYear", c.expYear.ifBlank { null }?.let(::JsonPrimitive) ?: JsonNull)
                                put("code", c.code.ifBlank { null }?.let(::JsonPrimitive) ?: JsonNull)
                            }
                        }
                    }
                }
            }
        }

        if (skippedNonEs256Passkeys > 0) {
            warnings += "Bitwarden JSON only supports ES256 (P-256) Passkeys; skipped $skippedNonEs256Passkeys non-ES256 passkey(s)."
        }
        if (skippedExtensionPasskeys > 0) {
            warnings += "Bitwarden JSON does not support FIDO2 PRF/blob extensions; skipped $skippedExtensionPasskeys passkey(s) to prevent data loss."
        }

        val rootObj = buildJsonObject {
            put("encrypted", false)
            put("folders", foldersJson)
            put("items", itemsJson)
        }
        val plainBytes = prettyJson.encodeToString(JsonObject.serializer(), rootObj).toByteArray(Charsets.UTF_8)
        if (password.isNullOrEmpty()) return plainBytes to warnings

        val saltBytes = ByteArray(16).also(SecureRandom()::nextBytes)
        val salt = Base64.getEncoder().encodeToString(saltBytes)
        saltBytes.fill(0)
        val key = derive(password, salt, kdf)
        val encryptedBytes = try {
            val envelope = buildJsonObject {
                put("encrypted", true)
                put("passwordProtected", true)
                put("salt", salt)
                put("kdfType", kdf.type)
                put("kdfIterations", kdf.iterations)
                put("kdfMemory", kdf.memory?.let(::JsonPrimitive) ?: JsonNull)
                put("kdfParallelism", kdf.parallelism?.let(::JsonPrimitive) ?: JsonNull)
                put("encKeyValidation_DO_NOT_EDIT", BitwardenCrypto.encryptString(UUID.randomUUID().toString(), key))
                put("data", BitwardenCrypto.encrypt(plainBytes, key))
            }
            prettyJson.encodeToString(JsonObject.serializer(), envelope).toByteArray(Charsets.UTF_8)
        } finally {
            plainBytes.fill(0)
            key.clear()
        }
        return encryptedBytes to warnings
    }

    private fun parseBitwardenPasskey(fido: JsonObject?, fallbackTitle: String): PasskeyCredential? {
        if (fido == null) return null
        val credId = fido.str("credentialId")?.takeIf { it.isNotBlank() } ?: return null
        val rpId = fido.str("rpId")?.takeIf { it.isNotBlank() } ?: return null
        val keyValue = fido.str("keyValue")?.takeIf { it.isNotBlank() } ?: return null
        val pkcs8B64Url = PasskeyPrivateKeySupport.exportPkcs8Base64Url(keyValue) ?: return null
        val keyBytes = Base64.getUrlDecoder().decode(pkcs8B64Url)
        val material = try { CxfPasskeyMaterial.decode(keyBytes) } finally { keyBytes.fill(0) } ?: return null
        val userName = fido.str("userName").orEmpty()
        return PasskeyCredential(
            credentialId = PasskeyCredentialIdCodec.toWebAuthnId(credId) ?: credId,
            rpId = rpId,
            rpName = fido.str("rpName").orEmpty().ifBlank { fallbackTitle.ifBlank { rpId } },
            username = userName,
            userDisplayName = fido.str("userDisplayName").orEmpty().ifBlank { userName },
            userHandle = fido.str("userHandle").orEmpty(),
            privateKeyPkcs8Base64Url = pkcs8B64Url,
            algorithm = material.algorithm,
            cosePublicKey = material.cosePublicKey,
            signCount = fido.str("counter")?.toLongOrNull() ?: 0L,
            discoverable = fido.str("discoverable") != "false"
        )
    }

    private fun buildBitwardenPasskeyJson(pk: PasskeyCredential, createdAt: Long): JsonObject? {
        val bwCredId = PasskeyCredentialIdCodec.toBitwardenCredentialId(pk.credentialId) ?: return null
        val pkcs8Standard = PasskeyPrivateKeySupport.exportPkcs8Base64(pk.privateKeyPkcs8Base64Url) ?: return null
        val userHandleBase64 = runCatching {
            val bytes = if (pk.userHandle.contains('+') || pk.userHandle.contains('/')) {
                Base64.getDecoder().decode(pk.userHandle)
            } else {
                Base64.getUrlDecoder().decode(pk.userHandle)
            }
            Base64.getEncoder().encodeToString(bytes)
        }.getOrDefault(pk.userHandle)

        return buildJsonObject {
            put("credentialId", bwCredId)
            put("keyType", "public-key")
            put("keyAlgorithm", "ECDSA")
            put("keyCurve", "P-256")
            put("keyValue", pkcs8Standard)
            put("rpId", pk.rpId)
            put("userHandle", userHandleBase64)
            put("userName", pk.username)
            put("counter", pk.signCount.coerceAtLeast(0L).toString())
            put("rpName", pk.rpName.ifBlank { pk.rpId })
            put("userDisplayName", pk.userDisplayName.ifBlank { pk.username })
            put("discoverable", pk.discoverable.toString())
            put("creationDate", Instant.ofEpochMilli(createdAt.coerceAtLeast(0)).toString())
        }
    }

    private fun derive(password: String, saltText: String, kdf: Kdf): BitwardenCrypto.SymmetricCryptoKey {
        kdf.validate()
        val master = if (kdf.type == 0) {
            BitwardenCrypto.deriveMasterKeyPbkdf2(password, saltText, kdf.iterations)
        } else {
            BitwardenCrypto.deriveMasterKeyArgon2(password, saltText, kdf.iterations, kdf.memory!!, kdf.parallelism!!)
        }
        return try { BitwardenCrypto.stretchMasterKey(master) } finally { master.fill(0) }
    }

    private fun decryptEnvelope(value: String, key: BitwardenCrypto.SymmetricCryptoKey, maxBytes: Int): ByteArray {
        require(value.startsWith("2.")) { "Bitwarden encrypted export must use authenticated cipher type 2" }
        val parts = value.substring(2).split('|')
        require(parts.size == 3) { "Invalid encrypted Bitwarden envelope" }
        val dec = Base64.getDecoder()
        val iv = dec.decode(parts[0])
        val data = dec.decode(parts[1])
        val mac = dec.decode(parts[2])
        return try {
            BitwardenCrypto.decrypt(BitwardenCrypto.ParsedCipherString(2, iv, data, mac), key).also {
                require(it.size <= maxBytes) { "Decrypted Bitwarden export exceeds limit" }
            }
        } finally {
            iv.fill(0); data.fill(0); mac.fill(0)
        }
    }

    private fun readRoot(bytes: ByteArray, limit: Int): JsonObject {
        require(bytes.size <= limit) { "Bitwarden JSON exceeds size limit" }
        return BitwardenWireJson.parseObject(decodeUtf8(bytes).removePrefix("\uFEFF"), limit)
    }

    private fun decodeUtf8(bytes: ByteArray): String = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
        .toString()

    private fun parseIsoMillis(iso: String): Long? = runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.intVal(key: String): Int? = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
    private fun JsonObject.optInt(key: String): Int? = if (this[key] == null || this[key] == JsonNull) null else intVal(key)
}
