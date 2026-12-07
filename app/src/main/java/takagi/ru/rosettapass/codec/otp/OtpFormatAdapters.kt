package takagi.ru.rosettapass.codec.otp

import kotlinx.serialization.json.*
import takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec
import takagi.ru.rosettapass.model.*
import java.util.Base64
import java.util.Locale
import java.util.UUID

object OtpFormatAdapters {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val aegisDecryptor = AegisDecryptor()
    private val stratumDecryptor = StratumDecryptor()

    fun looksLikeAegisJson(text: String): Boolean = runCatching {
        val root = json.parseToJsonElement(text.removePrefix("\uFEFF")).jsonObject
        val db = root["db"]
        val hasEncryptedAegis = root["header"] is JsonObject && db is JsonPrimitive && db.isString
        val hasPlainAegis = db is JsonObject && db["entries"] is JsonArray
        hasEncryptedAegis || hasPlainAegis
    }.getOrDefault(false)

    fun isEncryptedAegis(text: String): Boolean = aegisDecryptor.isEncryptedAegisFile(text)

    fun looksLikeSteamMaFile(text: String): Boolean = runCatching {
        val root = json.parseToJsonElement(text.removePrefix("\uFEFF")).jsonObject
        root["shared_secret"] is JsonPrimitive && (root["account_name"] != null || root["uri"] != null || root["identity_secret"] != null)
    }.getOrDefault(false)

    fun looksLikeOtpUriText(text: String): Boolean {
        val lines = text.removePrefix("\uFEFF").lines().map(String::trim).filter(String::isNotEmpty)
        return lines.isNotEmpty() && lines.any {
            it.startsWith("otpauth://", ignoreCase = true) || it.startsWith("motp://", ignoreCase = true) ||
                it.startsWith("otpauth-migration://", ignoreCase = true)
        }
    }

    fun importAegis(text: String, password: String?, sourceLabel: String): VaultBundle {
        val cleaned = text.removePrefix("\uFEFF")
        val root = json.parseToJsonElement(cleaned).jsonObject
        val dbObject: JsonObject = if (aegisDecryptor.isEncryptedAegisFile(cleaned)) {
            require(!password.isNullOrEmpty()) { "Password required to decrypt Aegis backup" }
            val header = root["header"]?.jsonObject ?: throw IllegalArgumentException("Missing Aegis header")
            val slots = header["slots"]?.jsonArray ?: throw IllegalArgumentException("Missing Aegis slots")
            val passwordSlots = slots.mapNotNull { it as? JsonObject }.filter {
                (it["type"] as? JsonPrimitive)?.intOrNull == 1
            }
            require(passwordSlots.isNotEmpty()) { "No password slot found in Aegis backup" }
            var masterKey: ByteArray? = null
            for (slot in passwordSlots) {
                val salt = slot["salt"]?.jsonPrimitive?.content ?: continue
                val keyHex = slot["key"]?.jsonPrimitive?.content ?: continue
                val kp = slot["key_params"]?.jsonObject ?: continue
                val nonce = kp["nonce"]?.jsonPrimitive?.content ?: continue
                val tag = kp["tag"]?.jsonPrimitive?.content ?: continue
                val n = (slot["n"] as? JsonPrimitive)?.intOrNull ?: 32768
                val r = (slot["r"] as? JsonPrimitive)?.intOrNull ?: 8
                val p = (slot["p"] as? JsonPrimitive)?.intOrNull ?: 1
                masterKey = runCatching {
                    aegisDecryptor.decryptMasterKey(password, salt, AegisDecryptor.KeyParams(nonce, tag), keyHex, n, r, p)
                }.getOrNull()
                if (masterKey != null) break
            }
            val key = masterKey ?: throw SecurityException("Incorrect Aegis backup password")
            val params = header["params"]?.jsonObject ?: throw IllegalArgumentException("Missing Aegis DB params")
            val dbNonce = params["nonce"]?.jsonPrimitive?.content ?: throw IllegalArgumentException("Missing DB nonce")
            val dbTag = params["tag"]?.jsonPrimitive?.content ?: throw IllegalArgumentException("Missing DB tag")
            val dbB64 = root["db"]?.jsonPrimitive?.content ?: throw IllegalArgumentException("Missing encrypted Aegis DB")
            val decrypted = try {
                aegisDecryptor.decryptWithKeyBase64(key, AegisDecryptor.KeyParams(dbNonce, dbTag), dbB64)
            } finally {
                key.fill(0)
            }
            json.parseToJsonElement(decrypted.toString(Charsets.UTF_8)).jsonObject
        } else {
            root["db"]?.jsonObject ?: throw IllegalArgumentException("Invalid Aegis JSON structure")
        }

        val groupNames = (dbObject["groups"] as? JsonArray).orEmpty().mapNotNull { el ->
            val g = el as? JsonObject ?: return@mapNotNull null
            val uuid = g["uuid"]?.jsonPrimitive?.contentOrNull
            val name = g["name"]?.jsonPrimitive?.contentOrNull
            if (uuid != null && name != null) uuid to name else null
        }.toMap()

        val items = mutableListOf<VaultItem>()
        val warnings = mutableListOf<String>()
        val entries = (dbObject["entries"] as? JsonArray).orEmpty()
        for ((index, el) in entries.withIndex()) {
            val entry = el as? JsonObject
            val typeStr = entry?.get("type")?.jsonPrimitive?.contentOrNull?.lowercase(Locale.ROOT)
            if (entry == null || typeStr !in setOf("totp", "hotp", "steam", "yandex", "yaotp", "motp")) {
                warnings += "Aegis record ${index + 1}: unsupported or missing OTP type; skipped"
                continue
            }
            val name = entry["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val issuer = entry["issuer"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val note = entry["note"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val favorite = entry["favorite"]?.jsonPrimitive?.booleanOrNull == true
            val folder = (entry["groups"] as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull?.let { groupNames[it] }.orEmpty()
            val info = entry["info"] as? JsonObject
            val rawSecret = info?.get("secret")?.jsonPrimitive?.contentOrNull
            val secret = if (typeStr == "motp") rawSecret else rawSecret?.let(KeePassTotpCodec::normalizeSecret)
            if (info == null || secret.isNullOrBlank() || (typeStr != "motp" && !KeePassTotpCodec.isValidSecret(secret))) {
                warnings += "Aegis record ${index + 1}: missing OTP secret; skipped"
                continue
            }
            val algo = info["algo"]?.jsonPrimitive?.contentOrNull?.uppercase(Locale.ROOT) ?: "SHA1"
            val digits = info["digits"]?.jsonPrimitive?.intOrNull ?: 6
            val period = info["period"]?.jsonPrimitive?.intOrNull ?: 30
            val counter = info["counter"]?.jsonPrimitive?.longOrNull ?: 0L
            val pin = info["pin"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val malformedNumber = listOf("digits", "period", "counter").any {
                info[it] != null && if (it == "counter") (info[it] as? JsonPrimitive)?.longOrNull == null
                else (info[it] as? JsonPrimitive)?.intOrNull == null
            }
            if (malformedNumber || algo !in setOf("SHA1", "SHA256", "SHA512") || digits !in 1..10 || period <= 0 || counter < 0) {
                warnings += "Aegis record ${index + 1}: invalid OTP parameters; skipped"
                continue
            }
            val otpType = when (typeStr) {
                "hotp" -> OtpType.HOTP
                "steam" -> OtpType.STEAM
                "yandex", "yaotp" -> OtpType.YANDEX
                "motp" -> OtpType.MOTP
                else -> OtpType.TOTP
            }
            items += VaultItem(
                type = ItemType.TOTP,
                title = issuer.ifBlank { name.ifBlank { "Authenticator" } },
                folder = folder,
                favorite = favorite,
                username = name,
                totp = OtpCredential(
                    secret = secret,
                    issuer = issuer,
                    accountName = name,
                    period = period,
                    digits = if (otpType == OtpType.STEAM) 5 else digits,
                    algorithm = algo,
                    otpType = otpType,
                    counter = counter,
                    pin = pin
                ),
                notes = note
            )
        }
        return VaultBundle(sourceLabel = sourceLabel, sourceFormat = FormatId.AEGIS_JSON, items = items, warnings = warnings,
            accounting = SourceAccounting(entries.size, items.size, entries.size - items.size))
    }

    fun exportAegis(items: List<VaultItem>): Pair<ByteArray, List<String>> {
        val warnings = mutableListOf<String>()
        val otpItems = items.filter { it.totp != null }
        val skipped = items.size - otpItems.size
        if (skipped > 0) {
            warnings += "Aegis JSON only stores 2FA/OTP tokens ($skipped non-OTP item(s) omitted)."
        }

        val folderUuids = linkedMapOf<String, String>()
        otpItems.map { it.folder.trim() }.filter(String::isNotEmpty).distinct().forEach {
            folderUuids[it] = UUID.randomUUID().toString()
        }

        val root = buildJsonObject {
            put("version", 1)
            putJsonObject("header") {
                put("slots", JsonNull)
                put("params", JsonNull)
            }
            putJsonObject("db") {
                put("version", 3)
                putJsonArray("entries") {
                    otpItems.forEach { item ->
                        val otp = item.totp!!
                        val typeStr = when (otp.otpType) {
                            OtpType.HOTP -> "hotp"
                            OtpType.STEAM -> "steam"
                            OtpType.YANDEX -> "yandex"
                            OtpType.MOTP -> "motp"
                            OtpType.TOTP -> "totp"
                        }
                        addJsonObject {
                            put("type", typeStr)
                            put("uuid", UUID.randomUUID().toString())
                            put("name", otp.accountName.ifBlank { item.username.ifBlank { item.title } })
                            put("issuer", otp.issuer.ifBlank { item.title })
                            put("note", item.notes)
                            put("favorite", item.favorite)
                            put("icon", JsonNull)
                            putJsonObject("info") {
                                put("secret", otp.secret)
                                put("algo", otp.algorithm.uppercase(Locale.ROOT))
                                put("digits", otp.digits)
                                if (otp.otpType == OtpType.HOTP) put("counter", otp.counter)
                                else put("period", otp.period)
                                if (otp.otpType == OtpType.MOTP && otp.pin.isNotEmpty()) put("pin", otp.pin)
                            }
                            putJsonArray("groups") {
                                folderUuids[item.folder.trim()]?.let { add(it) }
                            }
                        }
                    }
                }
                putJsonArray("groups") {
                    folderUuids.forEach { (name, uuid) ->
                        addJsonObject {
                            put("uuid", uuid)
                            put("name", name)
                        }
                    }
                }
            }
        }
        return json.encodeToString(JsonObject.serializer(), root).toByteArray(Charsets.UTF_8) to warnings
    }

    fun importStratum(bytes: ByteArray, password: String?, sourceLabel: String): VaultBundle {
        val type = stratumDecryptor.detectFileType(bytes)
        val content = when (type) {
            StratumDecryptor.StratumFileType.MODERN_ENCRYPTED,
            StratumDecryptor.StratumFileType.LEGACY_ENCRYPTED -> {
                require(!password.isNullOrEmpty()) { "Password required to decrypt Stratum backup" }
                stratumDecryptor.decrypt(bytes, password)
            }
            StratumDecryptor.StratumFileType.UNENCRYPTED -> bytes.toString(Charsets.UTF_8)
            StratumDecryptor.StratumFileType.NOT_STRATUM -> {
                // Fallback: Stratum TXT or HTML containing otpauth:// URIs
                return importOtpUriText(bytes.toString(Charsets.UTF_8), sourceLabel, FormatId.STRATUM_BACKUP)
            }
        }
        val root = json.parseToJsonElement(content.removePrefix("\uFEFF")).jsonObject
        val categories = (root["Categories"] as? JsonArray).orEmpty().mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj["Id"]?.jsonPrimitive?.contentOrNull
            val name = obj["Name"]?.jsonPrimitive?.contentOrNull
            if (id != null && name != null) id to name else null
        }.toMap()
        val authCategories = (root["AuthenticatorCategories"] as? JsonArray).orEmpty().mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val secret = obj["AuthenticatorSecret"]?.jsonPrimitive?.contentOrNull
            val catId = obj["CategoryId"]?.jsonPrimitive?.contentOrNull
            if (secret != null && catId != null) secret to (categories[catId] ?: "") else null
        }.toMap()

        val items = mutableListOf<VaultItem>()
        val records = (root["Authenticators"] as? JsonArray).orEmpty()
        records.forEach { el ->
            val a = el as? JsonObject ?: return@forEach
            val rawSecret = a["Secret"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            val secret = if (a["Type"]?.jsonPrimitive?.intOrNull == 3) rawSecret else KeePassTotpCodec.normalizeSecret(rawSecret)
            if (secret.isBlank()) return@forEach
            val issuer = a["Issuer"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val username = a["Username"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val digits = a["Digits"]?.jsonPrimitive?.intOrNull ?: 6
            val period = a["Period"]?.jsonPrimitive?.intOrNull ?: 30
            val counter = a["Counter"]?.jsonPrimitive?.longOrNull ?: 0L
            val pin = a["Pin"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val algo = when (a["Algorithm"]?.jsonPrimitive?.intOrNull) {
                0, null -> "SHA1"
                1 -> "SHA256"
                2 -> "SHA512"
                else -> return@forEach
            }
            val otpType = when (a["Type"]?.jsonPrimitive?.intOrNull) {
                1 -> OtpType.HOTP
                3 -> OtpType.MOTP
                4 -> OtpType.STEAM
                5 -> OtpType.YANDEX
                2 -> OtpType.TOTP
                else -> return@forEach
            }
            if (digits !in 1..10 || period <= 0 || counter < 0 ||
                (otpType != OtpType.MOTP && !KeePassTotpCodec.isValidSecret(secret))) return@forEach
            items += VaultItem(
                type = ItemType.TOTP,
                title = issuer.ifBlank { username.ifBlank { "Authenticator" } },
                folder = authCategories[rawSecret].orEmpty(),
                username = username,
                totp = OtpCredential(
                    secret = secret, issuer = issuer, accountName = username,
                    period = period, digits = if (otpType == OtpType.STEAM) 5 else digits,
                    algorithm = algo, otpType = otpType, counter = counter, pin = pin
                )
            )
        }
        val skipped = records.size - items.size
        return VaultBundle(sourceLabel = sourceLabel, sourceFormat = FormatId.STRATUM_BACKUP, items = items,
            warnings = if (skipped == 0) emptyList() else listOf("Stratum: $skipped invalid or unsupported OTP record(s) skipped"),
            accounting = SourceAccounting(records.size, items.size, skipped))
    }

    fun importSteamMaFile(text: String, sourceLabel: String): VaultBundle {
        val root = json.parseToJsonElement(text.removePrefix("\uFEFF")).jsonObject
        val sharedSecret = root["shared_secret"]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalArgumentException("Missing shared_secret in Steam maFile")
        val decodedBytes = runCatching { Base64.getDecoder().decode(sharedSecret.trim()) }.getOrNull()
        val base32Secret = if (decodedBytes != null && decodedBytes.isNotEmpty()) {
            KeePassTotpCodec.encodeBase32(decodedBytes)
        } else {
            KeePassTotpCodec.normalizeSecret(sharedSecret)
        }
        val account = root["account_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val item = VaultItem(
            type = ItemType.TOTP,
            title = if (account.isNotBlank()) "Steam ($account)" else "Steam Guard",
            urls = listOf("https://steamcommunity.com"),
            username = account,
            totp = OtpCredential(
                secret = base32Secret,
                issuer = "Steam",
                accountName = account,
                period = 30,
                digits = 5,
                algorithm = "SHA1",
                otpType = OtpType.STEAM
            )
        )
        return VaultBundle(sourceLabel = sourceLabel, sourceFormat = FormatId.STEAM_MAFILE, items = listOf(item), accounting = SourceAccounting(1, 1))
    }

    fun importOtpUriText(text: String, sourceLabel: String, format: FormatId = FormatId.OTP_URI_TXT): VaultBundle {
        if (text.contains("otpauth-migration://", ignoreCase = true)) {
            val links = Regex("(?:otpauth-migration|otpauth|motp)://[^\\s\"'<>]+", RegexOption.IGNORE_CASE)
                .findAll(text).map { OtpQrCodec.parse(it.value) }.toList()
            return OtpQrCollection().add(links).bundle(sourceLabel).copy(sourceFormat = format)
        }
        val uriRegex = Regex("(otpauth|motp)://[^\\s\"'<>]+", RegexOption.IGNORE_CASE)
        val matches = uriRegex.findAll(text.removePrefix("\uFEFF")).toList()
        val items = matches.mapNotNull { match ->
            val otp = KeePassTotpCodec.parseOtpAuthUri(match.value) ?: return@mapNotNull null
            VaultItem(
                type = ItemType.TOTP,
                title = otp.issuer.ifBlank { otp.accountName.ifBlank { "Authenticator" } },
                username = otp.accountName,
                totp = otp
            )
        }.toList()
        val skipped = matches.size - items.size
        return VaultBundle(sourceLabel = sourceLabel, sourceFormat = format, items = items,
            warnings = if(skipped == 0) emptyList() else listOf("OTP text: $skipped invalid URI(s) skipped"),
            accounting = SourceAccounting(matches.size, items.size, skipped))
    }

    fun exportOtpUriText(items: List<VaultItem>): Pair<ByteArray, List<String>> {
        val warnings = mutableListOf<String>()
        val otpItems = items.filter { it.totp != null }
        val skipped = items.size - otpItems.size
        if (skipped > 0) {
            warnings += "OTP URI text only stores 2FA/OTP tokens ($skipped non-OTP item(s) omitted)."
        }
        val lines = otpItems.joinToString("\n") { item ->
            KeePassTotpCodec.buildOtpAuthUri(item.totp!!, item.title)
        }
        return lines.toByteArray(Charsets.UTF_8) to warnings
    }
}
