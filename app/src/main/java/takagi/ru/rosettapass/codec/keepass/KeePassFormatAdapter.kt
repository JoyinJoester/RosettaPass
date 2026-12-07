package takagi.ru.rosettapass.codec.keepass

import app.keemobile.kotpass.cryptography.EncryptedValue
import app.keemobile.kotpass.cryptography.format.BaseCiphers
import app.keemobile.kotpass.cryptography.format.CipherProvider
import app.keemobile.kotpass.cryptography.format.TwofishCipher
import app.keemobile.kotpass.database.Credentials
import app.keemobile.kotpass.database.KeePassDatabase
import app.keemobile.kotpass.database.decode
import app.keemobile.kotpass.database.encode
import app.keemobile.kotpass.database.modifiers.modifyParentGroup
import app.keemobile.kotpass.database.modifiers.binaries
import app.keemobile.kotpass.database.modifiers.modifyBinaries
import app.keemobile.kotpass.models.BinaryData
import app.keemobile.kotpass.models.BinaryReference
import okio.ByteString
import okio.ByteString.Companion.toByteString
import takagi.ru.rosettapass.codec.readVaultBytes
import kotlinx.serialization.json.*
import app.keemobile.kotpass.models.Entry
import app.keemobile.kotpass.models.EntryFields
import app.keemobile.kotpass.models.EntryValue
import app.keemobile.kotpass.models.Group
import app.keemobile.kotpass.models.Meta
import takagi.ru.rosettapass.codec.passkey.CxfPasskeyMaterial
import takagi.ru.rosettapass.codec.passkey.PasskeyCredentialIdCodec
import takagi.ru.rosettapass.codec.passkey.PasskeyPrivateKeySupport
import takagi.ru.rosettapass.codec.passkey.PasskeyRpIdNormalizer
import takagi.ru.rosettapass.model.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.UUID

object KeePassFormatAdapter {
    private val KDBX_SIG_1 = byteArrayOf(0x03, 0xD9.toByte(), 0xA2.toByte(), 0x9A.toByte())
    private val KDBX_SIG_2 = byteArrayOf(0x67, 0xFB.toByte(), 0x4B, 0xB5.toByte())
    private val cipherProviders: List<CipherProvider> = BaseCiphers.entries + listOf(TwofishCipher)

    private const val FIELD_PK_USERNAME = "KPEX_PASSKEY_USERNAME"
    private const val FIELD_PK_PRIVATE_KEY = "KPEX_PASSKEY_PRIVATE_KEY_PEM"
    private const val FIELD_PK_CREDENTIAL_ID = "KPEX_PASSKEY_CREDENTIAL_ID"
    private const val FIELD_PK_USER_HANDLE = "KPEX_PASSKEY_USER_HANDLE"
    private const val FIELD_PK_RP = "KPEX_PASSKEY_RELYING_PARTY"
    private const val FIELD_PK_BE = "KPEX_PASSKEY_FLAG_BE"
    private const val FIELD_PK_BS = "KPEX_PASSKEY_FLAG_BS"
    private const val FIELD_PK_MARKER = "Passkey"

    private val passkeyFieldNames = setOf(
        FIELD_PK_USERNAME, FIELD_PK_PRIVATE_KEY, FIELD_PK_CREDENTIAL_ID,
        FIELD_PK_USER_HANDLE, FIELD_PK_RP, FIELD_PK_BE, FIELD_PK_BS, FIELD_PK_MARKER
    )
    private val standardFieldNames = setOf("Title", "UserName", "Password", "URL", "Notes")

    fun looksLikeKdbx(bytes: ByteArray): Boolean {
        if (bytes.size < 8) return false
        for (i in 0..3) if (bytes[i] != KDBX_SIG_1[i]) return false
        for (i in 0..3) if (bytes[i + 4] != KDBX_SIG_2[i]) return false
        return true
    }

    fun importKdbx(
        bytes: ByteArray,
        password: String?,
        keyFileBytes: ByteArray?,
        sourceLabel: String
    ): VaultBundle {
        val creds = buildCredentials(password, keyFileBytes)
        val db = KeePassDatabase.decode(
            ByteArrayInputStream(bytes),
            creds,
            contentParser = KeePassXmlContentParser,
            cipherProviders = cipherProviders
        )
        var attachmentBytes = 0L
        val binaryCache = mutableMapOf<ByteString, ByteString>()
        fun readBinary(hash: ByteString): ByteString = binaryCache.getOrPut(hash) {
            val data = db.binaries[hash] ?: error("Missing KeePass attachment")
            val raw = data.inputStream().use { it.readVaultBytes(16 * 1024 * 1024) }
            try {
                attachmentBytes += raw.size
                require(attachmentBytes <= 32 * 1024 * 1024) { "Attachment total exceeds 32 MiB" }
                raw.toByteString()
            } finally { raw.fill(0) }
        }
        val recycleBinUuid = db.content.meta.recycleBinUuid
        val items = mutableListOf<VaultItem>()
        val warnings = mutableListOf<String>()
        var total = 0
        var skipped = 0
        var attachments = 0
        var history = 0
        var tagRecords = 0
        var autoTypes = 0
        fun countGroup(group: Group): Int = group.entries.size + group.groups.sumOf(::countGroup)

        fun walkGroup(group: Group, pathPrefix: String, isRoot: Boolean) {
            if (!isRoot && group.uuid == recycleBinUuid) { val count = countGroup(group); total += count; skipped += count; return }
            val currentPath = when {
                isRoot -> ""
                pathPrefix.isBlank() -> group.name
                else -> "$pathPrefix/${group.name}"
            }
            for (entry in group.entries) {
                takagi.ru.rosettapass.codec.ConversionWork.checkpoint()
                total++
                attachments += entry.binaries.size
                history += entry.history.size
                if(entry.tags.isNotEmpty()) tagRecords++
                if(entry.autoType != null) autoTypes++
                val parsed = parseEntry(entry, currentPath, ::readBinary)
                if(parsed == null) skipped++ else items += parsed
            }
            for (child in group.groups) {
                walkGroup(child, currentPath, isRoot = false)
            }
        }

        walkGroup(db.content.group, "", isRoot = true)
        if(skipped > 0) warnings += "KeePass: skipped $skipped empty/recycle-bin records."
        if(autoTypes > 0) warnings += "KeePass omitted: $autoTypes auto-type configurations."
        return VaultBundle(
            sourceLabel = sourceLabel,
            sourceFormat = FormatId.KEEPASS_KDBX,
            items = items,
            warnings = warnings,
            accounting = SourceAccounting(total, items.size, skipped, attachments = attachments, history = history)
        )
    }

    fun exportKdbx(items: List<VaultItem>, password: String): Pair<ByteArray, List<String>> {
        require(password.isNotEmpty()) { "Password is required to create a KDBX4 database" }
        val credentials = Credentials.from(EncryptedValue.fromString(password))
        val warnings = mutableListOf<String>()
        var skippedPasskeyExtensions = 0

        val binaries = linkedMapOf<ByteString, BinaryData>()
        val entriesByFolder = linkedMapOf<String, MutableList<Entry>>()
        for (item in items) {
            if (item.passkey?.blobs != null) {
                skippedPasskeyExtensions++
            }
            val entry = buildEntry(item, binaries)
            entriesByFolder.getOrPut(item.folder.trim()) { mutableListOf() }.add(entry)
        }

        val rootEntries = entriesByFolder[""].orEmpty()
        val folderGroups = buildFolderTree(entriesByFolder.filterKeys { it.isNotEmpty() })

        val database = KeePassDatabase.Ver4x.create(
            rootName = "RosettaPass",
            meta = Meta(generator = "RosettaPass", name = "RosettaPass Export"),
            credentials = credentials
        ).modifyParentGroup {
            copy(entries = rootEntries, groups = folderGroups)
        }.modifyBinaries { binaries }

        if (skippedPasskeyExtensions > 0) {
            warnings += "KeePassDX passkey fields do not store FIDO2 PRF/largeBlob extensions ($skippedPasskeyExtensions passkey(s) exported without extensions)."
        }

        val output = ByteArrayOutputStream()
        database.encode(output, contentParser = KeePassXmlContentParser, cipherProviders = cipherProviders)
        return output.toByteArray() to warnings
    }

    /** Uses the exact entry encoder/decoder without running a KDF for every preview row. */
    internal fun previewItem(item: VaultItem): List<VaultItem> {
        val binaries = linkedMapOf<ByteString, BinaryData>()
        val entry = buildEntry(item, binaries)
        return listOfNotNull(parseEntry(entry,
            item.folder.split('/', '\\').map(String::trim).filter(String::isNotEmpty).joinToString("/"),
            { hash -> binaries.getValue(hash).rawContent.toByteString() }))
    }

    private fun buildCredentials(password: String?, keyFileBytes: ByteArray?): Credentials {
        val pwd = password?.takeIf { it.isNotEmpty() }
        val key = keyFileBytes?.takeIf { it.isNotEmpty() }
        return when {
            pwd != null && key != null -> Credentials.from(EncryptedValue.fromString(pwd), key)
            pwd != null -> Credentials.from(EncryptedValue.fromString(pwd))
            key != null -> Credentials.from(key)
            else -> throw IllegalArgumentException("Password or key file required to unlock KDBX")
        }
    }

    private fun parseEntry(entry: Entry, folderPath: String, binary: (ByteString) -> ByteString, depth: Int = 0): VaultItem? {
        require(depth <= 1) { "Nested KeePass history is not supported" }
        require(entry.history.size <= 1000) { "Too many history revisions" }
        val map: Map<String, String> = entry.fields.entries.associate { (k, v) -> k to v.content }
        fun get(name: String) = map[name].orEmpty()

        val title = get("Title")
        val username = get("UserName")
        val password = get("Password")
        val url = get("URL")
        val notes = get("Notes")
        val createdAt = entry.times?.creationTime?.toEpochMilli() ?: System.currentTimeMillis()
        val modifiedAt = entry.times?.lastModificationTime?.toEpochMilli() ?: createdAt

        val totp = KeePassTotpCodec.parseFields(::get, issuer = title, accountName = username)
        val passkey = parseKeePassDxPasskey(::get, title)

        val customFields = entry.fields.entries.mapNotNull { (k, v) ->
            if (k == "RosettaPass.Structure.v1" || k in standardFieldNames || k in passkeyFieldNames || KeePassTotpCodec.isOtpField(k)) null
            else CustomField(k, v.content, isHidden = v is EntryValue.Encrypted)
        }

        val urls = buildList {
            if (url.isNotBlank()) add(url)
            // Keep secondary URLs like KP2A_URL_1
            customFields.filter { it.name.startsWith("KP2A_URL_", ignoreCase = true) && it.value.isNotBlank() }
                .forEach { add(it.value) }
        }.distinct()

        val structure = map["RosettaPass.Structure.v1"]?.let { Json.parseToJsonElement(it).jsonObject }
        val structuredType = structure?.get("type")?.jsonPrimitive?.content?.let { ItemType.valueOf(it) }
        val structured = (structure?.get("fields") as? JsonObject)?.mapValues { it.value.jsonPrimitive.content }.orEmpty()
        val type = structuredType ?: when {
            username.isNotBlank() || password.isNotBlank() || urls.isNotEmpty() -> ItemType.LOGIN
            passkey != null -> ItemType.PASSKEY
            totp != null -> ItemType.TOTP
            notes.isNotBlank() || customFields.isNotEmpty() -> ItemType.NOTE
            title.isNotBlank() -> ItemType.NOTE
            else -> return null
        }

        return VaultItem(
            type = type,
            title = title.ifBlank { passkey?.rpId ?: totp?.issuer?.ifBlank { totp.accountName } ?: url.ifBlank { "Untitled" } },
            folder = folderPath,
            urls = urls,
            username = username.ifBlank { passkey?.username.orEmpty() },
            password = password,
            totp = totp,
            passkey = passkey,
            notes = notes,
            customFields = customFields,
            createdAt = createdAt,
            modifiedAt = modifiedAt,
            structuredFields = structured,
            tags = entry.tags,
            attachments = entry.binaries.map { VaultAttachment(it.name, binary(it.hash)) },
            history = entry.history.mapNotNull { parseEntry(it, folderPath, binary, depth + 1) }
        )
    }

    private fun parseKeePassDxPasskey(getField: (String) -> String, title: String): PasskeyCredential? {
        val username = getField(FIELD_PK_USERNAME).trim()
        val privateKeyPem = getField(FIELD_PK_PRIVATE_KEY)
        val rawCredId = getField(FIELD_PK_CREDENTIAL_ID).trim()
        val userHandle = getField(FIELD_PK_USER_HANDLE).trim()
        val rpRaw = getField(FIELD_PK_RP).trim()
        if (privateKeyPem.isBlank() || rawCredId.isBlank() || rpRaw.isBlank()) return null

        val pkcs8Url = PasskeyPrivateKeySupport.exportPkcs8Base64Url(privateKeyPem) ?: return null
        val keyBytes = Base64.getUrlDecoder().decode(pkcs8Url)
        val material = try { CxfPasskeyMaterial.decode(keyBytes) } finally { keyBytes.fill(0) } ?: return null
        val rpId = PasskeyRpIdNormalizer.normalize(rpRaw) ?: rpRaw
        val webAuthnId = PasskeyCredentialIdCodec.toWebAuthnId(rawCredId) ?: rawCredId

        return PasskeyCredential(
            credentialId = webAuthnId,
            rpId = rpId,
            rpName = title.removeSuffix(" [Passkey]").ifBlank { rpId },
            username = username,
            userDisplayName = username,
            userHandle = userHandle,
            privateKeyPkcs8Base64Url = pkcs8Url,
            algorithm = material.algorithm,
            cosePublicKey = material.cosePublicKey,
            signCount = 0L,
            backupEligible = parseBool(getField(FIELD_PK_BE)),
            backupState = parseBool(getField(FIELD_PK_BS))
        )
    }

    private fun buildEntry(item: VaultItem, binaries: MutableMap<ByteString, BinaryData>, depth: Int = 0): Entry {
        require(depth <= 1 && item.history.size <= 1000) { "Unsupported nested or excessive history" }
        val fields = linkedMapOf<String, EntryValue>()
        fields["Title"] = EntryValue.Plain(item.title.ifBlank { "Untitled" })
        if (item.username.isNotEmpty()) fields["UserName"] = EntryValue.Plain(item.username)
        if (item.password.isNotEmpty()) fields["Password"] = EntryValue.Encrypted(EncryptedValue.fromString(item.password))
        item.urls.firstOrNull()?.takeIf { it.isNotBlank() }?.let { fields["URL"] = EntryValue.Plain(it) }
        item.urls.drop(1).forEachIndexed { idx, extraUrl ->
            if (extraUrl.isNotBlank()) fields["KP2A_URL_${idx + 1}"] = EntryValue.Plain(extraUrl)
        }
        if (item.notes.isNotEmpty()) fields["Notes"] = EntryValue.Plain(item.notes)

        item.card?.let { card ->
            if (card.cardholderName.isNotBlank()) fields["Cardholder Name"] = EntryValue.Plain(card.cardholderName)
            if (card.brand.isNotBlank()) fields["Card Brand"] = EntryValue.Plain(card.brand)
            if (card.number.isNotBlank()) fields["Card Number"] = EntryValue.Encrypted(EncryptedValue.fromString(card.number))
            if (card.expMonth.isNotBlank() || card.expYear.isNotBlank()) {
                fields["Card Expiry"] = EntryValue.Plain("${card.expMonth}/${card.expYear}".trim('/'))
            }
            if (card.code.isNotBlank()) fields["CVV"] = EntryValue.Encrypted(EncryptedValue.fromString(card.code))
        }

        item.totp?.let { otp ->
            KeePassTotpCodec.toKeePassFields(otp, item.title).forEach { (k, v) ->
                fields[k] = if (KeePassTotpCodec.isSecretField(k)) {
                    EntryValue.Encrypted(EncryptedValue.fromString(v))
                } else {
                    EntryValue.Plain(v)
                }
            }
        }

        item.passkey?.let { pk ->
            val pem = PasskeyPrivateKeySupport.exportPem(pk.privateKeyPkcs8Base64Url)
            if (pem != null) {
                val webId = PasskeyCredentialIdCodec.toWebAuthnId(pk.credentialId) ?: pk.credentialId
                val rpId = PasskeyRpIdNormalizer.normalize(pk.rpId) ?: pk.rpId
                fields[FIELD_PK_MARKER] = EntryValue.Plain("")
                fields[FIELD_PK_USERNAME] = EntryValue.Plain(pk.username.ifBlank { pk.userDisplayName })
                fields[FIELD_PK_PRIVATE_KEY] = EntryValue.Encrypted(EncryptedValue.fromString(pem))
                fields[FIELD_PK_CREDENTIAL_ID] = EntryValue.Encrypted(EncryptedValue.fromString(webId))
                fields[FIELD_PK_USER_HANDLE] = EntryValue.Encrypted(EncryptedValue.fromString(pk.userHandle))
                fields[FIELD_PK_RP] = EntryValue.Plain(rpId)
                fields[FIELD_PK_BE] = EntryValue.Plain((pk.backupEligible ?: true).toString())
                fields[FIELD_PK_BS] = EntryValue.Plain((pk.backupState ?: true).toString())
            }
        }

        if(item.structuredFields.isNotEmpty() || item.type in setOf(ItemType.IDENTITY, ItemType.ADDRESS, ItemType.SSH_KEY, ItemType.WIFI, ItemType.LICENSE)) {
            fields["RosettaPass.Structure.v1"] = EntryValue.Encrypted(EncryptedValue.fromString(buildJsonObject {
                put("type", item.type.name)
                putJsonObject("fields") { item.structuredFields.forEach { (key, value) -> put(key, value) } }
            }.toString()))
        }
        item.customFields.forEach { cf ->
            if (cf.name.isNotBlank() && cf.name !in fields) {
                fields[cf.name] = if (cf.isHidden) {
                    EntryValue.Encrypted(EncryptedValue.fromString(cf.value))
                } else {
                    EntryValue.Plain(cf.value)
                }
            }
        }

        val attachments = item.attachments.map {
            require(it.content.size <= 16 * 1024 * 1024) { "Attachment exceeds 16 MiB" }
            val data = BinaryData.Uncompressed(true, it.content.toByteArray())
            binaries.putIfAbsent(data.hash, data)
            BinaryReference(data.hash, it.name)
        }
        require(binaries.values.sumOf { it.rawContent.size.toLong() } <= 32 * 1024 * 1024) { "Attachment total exceeds 32 MiB" }
        val entryId = UUID.randomUUID()
        val created = java.time.Instant.ofEpochMilli(item.createdAt.coerceAtLeast(0))
        val modified = java.time.Instant.ofEpochMilli(item.modifiedAt.coerceAtLeast(0))
        return Entry(uuid = entryId, fields = EntryFields(fields), tags = item.tags,
            times = app.keemobile.kotpass.models.TimeData(created, modified, modified, modified, null),
            binaries = attachments, history = item.history.map { buildEntry(it, binaries, depth + 1).copy(uuid = entryId) })
    }

    private class FolderNode(val name: String) {
        val children = linkedMapOf<String, FolderNode>()
        val entries = mutableListOf<Entry>()
    }

    private fun buildFolderTree(entriesByPath: Map<String, List<Entry>>): List<Group> {
        val root = FolderNode("")
        for ((rawPath, list) in entriesByPath) {
            val segments = rawPath.split('/', '\\').map(String::trim).filter(String::isNotEmpty)
            var current = root
            for (seg in segments) {
                current = current.children.getOrPut(seg) { FolderNode(seg) }
            }
            current.entries.addAll(list)
        }
        fun toGroup(node: FolderNode): Group = Group(
            uuid = UUID.randomUUID(),
            name = node.name,
            entries = node.entries,
            groups = node.children.values.map(::toGroup)
        )
        return root.children.values.map(::toGroup)
    }

    private fun parseBool(raw: String): Boolean? = when (raw.trim().lowercase()) {
        "true", "1", "yes" -> true
        "false", "0", "no" -> false
        else -> null
    }
}
