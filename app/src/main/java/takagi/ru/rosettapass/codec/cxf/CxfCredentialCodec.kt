package takagi.ru.rosettapass.codec.cxf

import kotlinx.serialization.json.*
import takagi.ru.rosettapass.codec.passkey.CxfPasskeyMaterial
import takagi.ru.rosettapass.codec.passkey.InvalidPasskeyField
import takagi.ru.rosettapass.codec.passkey.PasskeyBlobs
import takagi.ru.rosettapass.codec.passkey.PasskeyCredentialIdCodec
import takagi.ru.rosettapass.codec.passkey.decodeTransferBytes
import takagi.ru.rosettapass.model.*
import java.util.Base64
import java.util.Locale
import java.util.UUID

/**
 * CXF 1.0 (Credential Exchange Format, FIDO Alliance) full codec.
 * Supports basic-auth, passkey (with FIDO2 extensions), totp, and note credentials.
 */
object CxfCredentialCodec {
    fun hasExportableCredential(item: VaultItem): Boolean =
        json.parseToJsonElement(encode(listOf(item))).jsonObject["accounts"]!!.jsonArray
            .any { it.jsonObject["items"]!!.jsonArray.isNotEmpty() }

    const val MAX_DOCUMENT_CHARS = 32 * 1024 * 1024
    private const val MAX_ITEMS = 50_000
    private val json = Json { ignoreUnknownKeys = true }

    enum class FieldProblem {
        OBJECT, UNKNOWN_FIELD, BOOLEAN, STRING, BASE64, LIMIT, MISSING, UINT, DEFLATE,
        TRUNCATED, TRAILING, SIZE_MISMATCH, DICTIONARY, BATCH_LIMIT, ALGORITHM, SEED_SIZE, INVALID, EMPTY, TARGET_UNSUPPORTED
    }

    enum class SkipReason(val field: String = "", val problem: FieldProblem? = null, val limit: Int = 0) {
        UNSUPPORTED_CREDENTIAL, UNSUPPORTED_TOTP, INVALID_CREDENTIAL,
        PASSKEY_PAYMENT, PRIVATE_KEY, NONZERO_COUNTER,
        LEGACY_HMAC_SECRET("hmacSecret", FieldProblem.UNKNOWN_FIELD),
        RP_INVALID("rpId", FieldProblem.INVALID),
        ID_EMPTY("credentialId", FieldProblem.EMPTY),
        HANDLE_EMPTY("userHandle", FieldProblem.EMPTY),
        KEY_EMPTY("key", FieldProblem.EMPTY),
        ID_MISSING("credentialId", FieldProblem.MISSING),
        ID_TYPE("credentialId", FieldProblem.STRING),
        ID_ENCODING("credentialId", FieldProblem.BASE64),
        ID_LIMIT("credentialId", FieldProblem.LIMIT, 1023),
        HANDLE_MISSING("userHandle", FieldProblem.MISSING),
        HANDLE_TYPE("userHandle", FieldProblem.STRING),
        HANDLE_ENCODING("userHandle", FieldProblem.BASE64),
        HANDLE_LIMIT("userHandle", FieldProblem.LIMIT, 64),
        KEY_MISSING("key", FieldProblem.MISSING),
        KEY_TYPE("key", FieldProblem.STRING),
        KEY_ENCODING("key", FieldProblem.BASE64),
        KEY_LIMIT("key", FieldProblem.LIMIT, 16384),
        RP_MISSING("rpId", FieldProblem.MISSING),
        RP_TYPE("rpId", FieldProblem.STRING),
        USERNAME_MISSING("username", FieldProblem.MISSING),
        USERNAME_TYPE("username", FieldProblem.STRING),
        DISPLAY_MISSING("userDisplayName", FieldProblem.MISSING),
        DISPLAY_TYPE("userDisplayName", FieldProblem.STRING),
        EXT_OBJECT("fido2Extensions", FieldProblem.OBJECT),
        EXT_UNKNOWN_FIELD("fido2Extensions", FieldProblem.UNKNOWN_FIELD),
        PAYMENT_BOOLEAN("payments", FieldProblem.BOOLEAN),
        CRED_TYPE("credBlob", FieldProblem.STRING),
        CRED_ENCODING("credBlob", FieldProblem.BASE64),
        CRED_LIMIT("credBlob", FieldProblem.LIMIT, 255),
        LARGE_OBJECT("largeBlob", FieldProblem.OBJECT),
        LARGE_UNKNOWN_FIELD("largeBlob", FieldProblem.UNKNOWN_FIELD),
        LARGE_SIZE_MISSING("largeBlob.uncompressedSize", FieldProblem.MISSING),
        LARGE_SIZE_INVALID("largeBlob.uncompressedSize", FieldProblem.UINT),
        LARGE_SIZE_LIMIT("largeBlob.uncompressedSize", FieldProblem.LIMIT, 65536),
        LARGE_DATA_MISSING("largeBlob.data", FieldProblem.MISSING),
        LARGE_DATA_TYPE("largeBlob.data", FieldProblem.STRING),
        LARGE_DATA_ENCODING("largeBlob.data", FieldProblem.BASE64),
        LARGE_DATA_LIMIT("largeBlob.data", FieldProblem.LIMIT, 65664),
        LARGE_CORRUPT("largeBlob.data", FieldProblem.DEFLATE),
        LARGE_TRUNCATED("largeBlob.data", FieldProblem.TRUNCATED),
        LARGE_TRAILING("largeBlob.data", FieldProblem.TRAILING),
        LARGE_SIZE_MISMATCH("largeBlob", FieldProblem.SIZE_MISMATCH),
        LARGE_DICTIONARY("largeBlob.data", FieldProblem.DICTIONARY),
        LARGE_BATCH_LIMIT("largeBlob", FieldProblem.BATCH_LIMIT),
        PRF_OBJECT("hmacCredentials", FieldProblem.OBJECT),
        PRF_UNKNOWN_FIELD("hmacCredentials", FieldProblem.UNKNOWN_FIELD),
        PRF_ALGORITHM_MISSING("hmacCredentials.algorithm", FieldProblem.MISSING),
        PRF_ALGORITHM("hmacCredentials.algorithm", FieldProblem.ALGORITHM),
        PRF_UV_MISSING("credWithUV", FieldProblem.MISSING),
        PRF_UV_TYPE("credWithUV", FieldProblem.STRING),
        PRF_UV_ENCODING("credWithUV", FieldProblem.BASE64),
        PRF_UV_SIZE("credWithUV", FieldProblem.SEED_SIZE),
        PRF_NO_UV_MISSING("credWithoutUV", FieldProblem.MISSING),
        PRF_NO_UV_TYPE("credWithoutUV", FieldProblem.STRING),
        PRF_NO_UV_ENCODING("credWithoutUV", FieldProblem.BASE64),
        PRF_NO_UV_SIZE("credWithoutUV", FieldProblem.SEED_SIZE),
    }

    data class DecodedResult(
        val exporterName: String,
        val items: List<VaultItem>,
        val skipped: Map<SkipReason, Int>,
        val accounting: SourceAccounting
    )

    class InvalidDocument : IllegalArgumentException("Invalid or unsupported CXF document")

    fun looksLikeCxf(text: String): Boolean = runCatching {
        val trimmed = text.removePrefix("\uFEFF").trimStart()
        if (!trimmed.startsWith("{")) return false
        val root = json.parseToJsonElement(trimmed) as? JsonObject ?: return false
        val version = root["version"] as? JsonObject ?: return false
        version.unsignedNumber("major") == 1L && root["accounts"] is JsonArray && root["exporterRpId"] != null
    }.getOrDefault(false)

    fun decode(document: String, nowMillis: Long = System.currentTimeMillis()): DecodedResult {
        if (document.length > MAX_DOCUMENT_CHARS) throw InvalidDocument()
        val root = try {
            json.parseToJsonElement(document.removePrefix("\uFEFF")) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: throw InvalidDocument()

        val version = root["version"] as? JsonObject ?: throw InvalidDocument()
        if (version.unsignedNumber("major") != 1L ||
            version.unsignedNumber("minor")?.let { it in 0..255 } != true
        ) throw InvalidDocument()
        val exporterName = root.textOrNull("exporterDisplayName") ?: throw InvalidDocument()
        if (root.textOrNull("exporterRpId") == null || root.unsignedNumber("timestamp") == null) {
            throw InvalidDocument()
        }
        val accounts = root["accounts"] as? JsonArray ?: throw InvalidDocument()
        val vaultItems = mutableListOf<VaultItem>()
        val skipped = mutableMapOf<SkipReason, Int>()
        fun skip(reason: SkipReason) {
            skipped[reason] = (skipped[reason] ?: 0) + 1
        }

        var visited = 0
        var skippedRecords = 0
        var partialRecords = 0
        var remainingBlobBytes = MAX_DOCUMENT_CHARS.toLong()

        for (accountElement in accounts) {
            val account = accountElement as? JsonObject ?: throw InvalidDocument()
            if (!account.hasEntityId() || account.textOrNull("username") == null ||
                account.textOrNull("email") == null || account["collections"] !is JsonArray
            ) throw InvalidDocument()

            val accountItems = account["items"] as? JsonArray ?: throw InvalidDocument()
            for (element in accountItems) {
                if (++visited > MAX_ITEMS) throw InvalidDocument()
                val beforeCount = vaultItems.size
                val beforeSkipped = skipped.values.sum()
                val source = element as? JsonObject
                val credentials = source?.get("credentials") as? JsonArray
                if (source == null || credentials == null || !source.hasEntityId() || source.textOrNull("title") == null) {
                    skip(SkipReason.INVALID_CREDENTIAL)
                    skippedRecords++
                    continue
                }

                val logins = mutableListOf<Pair<String, String>>()
                val passkeys = mutableListOf<PasskeyCredential>()
                val totps = mutableListOf<OtpCredential>()
                val notes = mutableListOf<String>()

                for (credentialElement in credentials) {
                    val credential = credentialElement as? JsonObject
                    if (credential == null) {
                        skip(SkipReason.INVALID_CREDENTIAL)
                        continue
                    }
                    when (credential.textOrNull("type")) {
                        "basic-auth" -> {
                            val username = credential.editableValue("username", "string")
                            val password = credential.editableValue("password", "concealed-string")
                            if (("username" in credential && username == null) ||
                                ("password" in credential && password == null) ||
                                (username == null && password == null)
                            ) {
                                skip(SkipReason.INVALID_CREDENTIAL)
                            } else {
                                logins += username.orEmpty() to password.orEmpty()
                            }
                        }

                        "note" -> credential.editableValue("content", "string")?.let(notes::add)

                        "totp" -> {
                            val secret = credential.textOrNull("secret")
                                ?.replace(Regex("[\\s\\-]"), "")
                                ?.uppercase(Locale.ROOT)
                                ?.trimEnd('=')
                            if (secret.isNullOrBlank() || !takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec.isValidSecret(secret)) {
                                skip(SkipReason.UNSUPPORTED_TOTP)
                            } else {
                                val algo = credential.textOrNull("algorithm")?.uppercase(Locale.ROOT)?.replace("-", "") ?: "SHA1"
                                val period = if ("period" in credential) credential.unsignedNumber("period") else 30L
                                val digits = if ("digits" in credential) credential.unsignedNumber("digits") else 6L
                                if (algo !in setOf("SHA1", "SHA256", "SHA512") || period == null || period !in 1..Int.MAX_VALUE.toLong() || digits == null || digits !in 4..10) {
                                    skip(SkipReason.UNSUPPORTED_TOTP)
                                    continue
                                }
                                totps += OtpCredential(
                                    secret = secret,
                                    issuer = credential.textOrNull("issuer").orEmpty(),
                                    accountName = credential.textOrNull("username").orEmpty(),
                                    period = period.toInt(),
                                    digits = digits.toInt(),
                                    algorithm = algo,
                                    otpType = OtpType.TOTP
                                )
                            }
                        }

                        "passkey" -> {
                            val extensionSkip = passkeyExtensionSkipReason(credential["fido2Extensions"])
                            if (extensionSkip != null) {
                                skip(extensionSkip)
                                continue
                            }
                            val blobFields = (credential["fido2Extensions"] as? JsonObject)?.filter {
                                it.key in setOf("credBlob", "largeBlob", "hmacCredentials") && it.value != JsonNull
                            }.orEmpty()
                            val blobs = if (blobFields.isEmpty()) null else try {
                                PasskeyBlobs.parse(JsonObject(blobFields), remainingBlobBytes).also {
                                    remainingBlobBytes -= it.uncompressedSize
                                }
                            } catch (error: InvalidPasskeyField) {
                                skip(error.reason)
                                continue
                            }
                            try {
                                val id = credential.binary(
                                    SkipReason.ID_MISSING, SkipReason.ID_TYPE,
                                    SkipReason.ID_ENCODING, SkipReason.ID_LIMIT, SkipReason.ID_EMPTY
                                )
                                val handle = credential.binary(
                                    SkipReason.HANDLE_MISSING, SkipReason.HANDLE_TYPE,
                                    SkipReason.HANDLE_ENCODING, SkipReason.HANDLE_LIMIT, SkipReason.HANDLE_EMPTY
                                )
                                val rpId = credential.text(SkipReason.RP_MISSING, SkipReason.RP_TYPE)
                                if (rpId.isBlank() || rpId.length > 253 ||
                                    rpId.any { it.isWhitespace() || it == '/' || it == ':' || it == '\\' }
                                ) throw InvalidPasskeyField(SkipReason.RP_INVALID)
                                val key = credential.binary(
                                    SkipReason.KEY_MISSING, SkipReason.KEY_TYPE,
                                    SkipReason.KEY_ENCODING, SkipReason.KEY_LIMIT, SkipReason.KEY_EMPTY
                                )
                                val keyBytes = Base64.getUrlDecoder().decode(key)
                                val material = try {
                                    CxfPasskeyMaterial.decode(keyBytes)
                                } finally {
                                    keyBytes.fill(0)
                                }
                                if (material == null) {
                                    skip(SkipReason.PRIVATE_KEY)
                                    continue
                                }
                                passkeys += PasskeyCredential(
                                    credentialId = id,
                                    rpId = rpId,
                                    rpName = source.textOrNull("title").orEmpty().ifBlank { rpId },
                                    username = credential.text(SkipReason.USERNAME_MISSING, SkipReason.USERNAME_TYPE),
                                    userDisplayName = credential.text(SkipReason.DISPLAY_MISSING, SkipReason.DISPLAY_TYPE),
                                    userHandle = handle,
                                    privateKeyPkcs8Base64Url = key,
                                    algorithm = material.algorithm,
                                    cosePublicKey = material.cosePublicKey,
                                    signCount = 0L,
                                    blobs = blobs
                                )
                            } catch (error: InvalidPasskeyField) {
                                skip(error.reason)
                            }
                        }

                        else -> skip(SkipReason.UNSUPPORTED_CREDENTIAL)
                    }
                }

                val title = source.textOrNull("title").orEmpty()
                val scope = source["scope"] as? JsonObject
                val urls = (scope?.get("urls") as? JsonArray).orEmpty().mapNotNull {
                    (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.content
                }
                val androidApps = (scope?.get("androidApps") as? JsonArray) ?: JsonArray(emptyList())
                val createdAt = source.timeMillis("creationAt", nowMillis)
                val modifiedAt = source.timeMillis("modifiedAt", nowMillis)
                val favorite = (source["favorite"] as? JsonPrimitive)?.booleanOrNull == true
                val combinedNotes = notes.joinToString("\n\n")

                if (logins.isNotEmpty()) {
                    logins.forEachIndexed { idx, (user, pass) ->
                        val attachedTotp = if (idx == 0) totps.firstOrNull() else null
                        val attachedPasskey = if (idx == 0 && passkeys.size == 1) passkeys.first() else null
                        vaultItems += VaultItem(
                            type = ItemType.LOGIN,
                            title = title.ifBlank { urls.firstOrNull() ?: user.ifBlank { "Login" } },
                            favorite = favorite,
                            urls = urls,
                            username = user,
                            password = pass,
                            totp = attachedTotp,
                            passkey = attachedPasskey,
                            notes = combinedNotes,
                            androidApps = androidApps,
                            createdAt = createdAt,
                            modifiedAt = modifiedAt
                        )
                    }
                    if (passkeys.size > 1) {
                        passkeys.forEach { pk ->
                            vaultItems += VaultItem(
                                type = ItemType.PASSKEY,
                                title = title.ifBlank { pk.rpId },
                                favorite = favorite,
                                urls = urls,
                                username = pk.username,
                                passkey = pk,
                                notes = combinedNotes,
                                androidApps = androidApps,
                                createdAt = createdAt,
                                modifiedAt = modifiedAt
                            )
                        }
                    }
                    if (totps.size > 1) {
                        totps.drop(1).forEach { otp ->
                            vaultItems += VaultItem(
                                type = ItemType.TOTP,
                                title = title.ifBlank { otp.issuer.ifBlank { otp.accountName } },
                                favorite = favorite,
                                urls = urls,
                                username = otp.accountName,
                                totp = otp,
                                notes = combinedNotes,
                                createdAt = createdAt,
                                modifiedAt = modifiedAt
                            )
                        }
                    }
                } else if (passkeys.isNotEmpty()) {
                    passkeys.forEachIndexed { idx, pk ->
                        vaultItems += VaultItem(
                            type = ItemType.PASSKEY,
                            title = title.ifBlank { pk.rpId },
                            favorite = favorite,
                            urls = urls,
                            username = pk.username,
                            totp = if (idx == 0) totps.firstOrNull() else null,
                            passkey = pk,
                            notes = combinedNotes,
                            androidApps = androidApps,
                            createdAt = createdAt,
                            modifiedAt = modifiedAt
                        )
                    }
                } else if (totps.isNotEmpty()) {
                    totps.forEach { otp ->
                        vaultItems += VaultItem(
                            type = ItemType.TOTP,
                            title = title.ifBlank { otp.issuer.ifBlank { otp.accountName.ifBlank { "TOTP" } } },
                            favorite = favorite,
                            urls = urls,
                            username = otp.accountName,
                            totp = otp,
                            notes = combinedNotes,
                            createdAt = createdAt,
                            modifiedAt = modifiedAt
                        )
                    }
                } else if (combinedNotes.isNotBlank()) {
                    vaultItems += VaultItem(
                        type = ItemType.NOTE,
                        title = title.ifBlank { "Note" },
                        favorite = favorite,
                        urls = urls,
                        notes = combinedNotes,
                        createdAt = createdAt,
                        modifiedAt = modifiedAt
                    )
                }
                if (vaultItems.size == beforeCount) skippedRecords++
                else if (skipped.values.sum() != beforeSkipped) partialRecords++
            }
        }
        return DecodedResult(exporterName, vaultItems, skipped, SourceAccounting(visited, vaultItems.size, skippedRecords, partialRecords))
    }

    fun encode(
        items: List<VaultItem>,
        accountName: String = "RosettaPass",
        requestedTypes: Set<String> = setOf("basic-auth", "passkey", "totp", "note"),
        nowMillis: Long = System.currentTimeMillis()
    ): String = buildJsonObject {
        putJsonObject("version") { put("major", 1); put("minor", 0) }
        put("exporterRpId", "rosettapass.local")
        put("exporterDisplayName", "RosettaPass")
        put("timestamp", nowMillis / 1000)
        putJsonArray("accounts") {
            addJsonObject {
                put("id", opaqueId("rosettapass"))
                put("username", accountName)
                put("email", "")
                putJsonArray("collections") {}
                putJsonArray("items") {
                    for (item in items) {
                        val credentials = buildJsonArray {
                            if ("basic-auth" in requestedTypes && item.type == ItemType.LOGIN &&
                                (item.username.isNotEmpty() || item.password.isNotEmpty())
                            ) {
                                addJsonObject {
                                    put("type", "basic-auth")
                                    put("username", editableField("string", item.username))
                                    put("password", editableField("concealed-string", item.password))
                                }
                            }
                            if ("passkey" in requestedTypes) {
                                item.passkey?.takeIf { it.signCount == 0L }?.let { pk ->
                                    val webAuthnId = PasskeyCredentialIdCodec.toWebAuthnId(pk.credentialId) ?: pk.credentialId
                                    val encodedHandle = encodeBase64UrlFlexible(pk.userHandle, 1, 64)
                                    val encodedKey = encodeBase64UrlFlexible(pk.privateKeyPkcs8Base64Url, 16, 16_384)
                                    val encodedId = encodeBase64UrlFlexible(webAuthnId, 1, 1023)
                                    if (encodedId != null && encodedHandle != null && encodedKey != null && pk.rpId.isNotBlank()) {
                                        addJsonObject {
                                            put("type", "passkey")
                                            put("credentialId", encodedId)
                                            put("rpId", pk.rpId)
                                            put("username", pk.username)
                                            put("userDisplayName", pk.userDisplayName.ifBlank { pk.username })
                                            put("userHandle", encodedHandle)
                                            put("key", encodedKey)
                                            pk.blobs?.let { put("fido2Extensions", it.exchangeFields()) }
                                        }
                                    }
                                }
                            }
                            if ("totp" in requestedTypes) {
                                item.totp?.takeIf { it.otpType == OtpType.TOTP && it.secret.isNotBlank() }?.let { otp ->
                                    val cxfAlgo = when (otp.algorithm.uppercase(Locale.ROOT)) {
                                        "SHA256", "SHA-256" -> "sha256"
                                        "SHA512", "SHA-512" -> "sha512"
                                        else -> "sha1"
                                    }
                                    addJsonObject {
                                        put("type", "totp")
                                        put("secret", otp.secret)
                                        put("period", otp.period.coerceAtLeast(1))
                                        put("digits", otp.digits.coerceIn(4, 10))
                                        put("algorithm", cxfAlgo)
                                        put("username", otp.accountName.ifBlank { item.username })
                                        put("issuer", otp.issuer.ifBlank { item.title })
                                    }
                                }
                            }
                            if ("note" in requestedTypes && item.notes.isNotBlank()) {
                                addJsonObject {
                                    put("type", "note")
                                    put("content", editableField("string", item.notes))
                                }
                            }
                        }
                        if (credentials.isEmpty()) continue
                        addJsonObject {
                            put("id", opaqueId(UUID.randomUUID().toString()))
                            put("title", item.title)
                            put("creationAt", item.createdAt.coerceAtLeast(0) / 1000)
                            put("modifiedAt", item.modifiedAt.coerceAtLeast(0) / 1000)
                            put("favorite", item.favorite)
                            putJsonObject("scope") {
                                putJsonArray("urls") { item.urls.filter { it.isNotBlank() }.forEach { add(it) } }
                                put("androidApps", item.androidApps)
                            }
                            put("credentials", credentials)
                        }
                    }
                }
            }
        }
    }.toString()

    private fun passkeyExtensionSkipReason(value: JsonElement?): SkipReason? {
        if (value == null || value == JsonNull) return null
        val extensions = value as? JsonObject ?: return SkipReason.EXT_OBJECT
        fun hasState(name: String) = extensions[name]?.let { it != JsonNull } == true
        if (hasState("payments")) {
            val payments = extensions["payments"] as? JsonPrimitive
            if (payments?.isString != false || payments.booleanOrNull == null) return SkipReason.PAYMENT_BOOLEAN
            if (payments.booleanOrNull == true) return SkipReason.PASSKEY_PAYMENT
        }
        if ("hmacSecret" in extensions) return SkipReason.LEGACY_HMAC_SECRET
        if (extensions.keys.any { it !in setOf("hmacCredentials", "credBlob", "largeBlob", "payments") }) {
            return SkipReason.EXT_UNKNOWN_FIELD
        }
        return null
    }

    fun base64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun encodeBase64UrlFlexible(raw: String, minBytes: Int, maxBytes: Int): String? = runCatching {
        val trimmed = raw.trim()
        val bytes = when {
            trimmed.isEmpty() -> return null
            trimmed.contains('+') || trimmed.contains('/') -> Base64.getDecoder().decode(trimmed)
            else -> runCatching { Base64.getUrlDecoder().decode(trimmed) }
                .getOrElse { trimmed.toByteArray(Charsets.UTF_8) }
        }
        if (bytes.size !in minBytes..maxBytes) return null
        base64Url(bytes)
    }.getOrNull()

    private fun requireBase64Url(value: String, minBytes: Int, maxBytes: Int): String {
        require(value.length <= ((maxBytes + 2) / 3) * 4 && value.matches(Regex("[A-Za-z0-9_-]+={0,2}")))
        val bytes = Base64.getUrlDecoder().decode(value)
        require(bytes.size in minBytes..maxBytes)
        return base64Url(bytes)
    }

    private fun JsonObject.text(missing: SkipReason, type: SkipReason): String {
        val el = this[missing.field] ?: throw InvalidPasskeyField(missing)
        return (el as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw InvalidPasskeyField(type)
    }

    private fun JsonObject.binary(
        missing: SkipReason, type: SkipReason, encoding: SkipReason, limit: SkipReason, empty: SkipReason
    ): String {
        val text = text(missing, type)
        if (text.isEmpty()) throw InvalidPasskeyField(empty)
        val bytes = decodeTransferBytes(text, limit.limit, encoding, limit)
        return try { base64Url(bytes) } finally { bytes.fill(0) }
    }

    private fun JsonObject.textOrNull(name: String): String? =
        (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.requiredText(name: String): String = textOrNull(name) ?: throw InvalidDocument()

    private fun JsonObject.unsignedNumber(name: String): Long? =
        (this[name] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull?.takeIf { it >= 0 }

    private fun JsonObject.hasEntityId(): Boolean = runCatching {
        requireBase64Url(requiredText("id"), 1, 64)
    }.isSuccess

    private fun JsonObject.editableValue(name: String, type: String): String? {
        val field = this[name] as? JsonObject ?: return null
        if (field.textOrNull("fieldType") != type) return null
        return field.textOrNull("value")
    }

    private fun JsonObject.timeMillis(name: String, default: Long): Long {
        val seconds = unsignedNumber(name) ?: return default
        return if (seconds in 0..Long.MAX_VALUE / 1000) seconds * 1000 else default
    }

    private fun editableField(type: String, value: String) = buildJsonObject {
        put("fieldType", type)
        put("value", value)
    }

    private fun opaqueId(value: String) = base64Url(value.toByteArray(Charsets.UTF_8))
}
