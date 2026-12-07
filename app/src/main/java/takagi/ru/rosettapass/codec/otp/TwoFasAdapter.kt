package takagi.ru.rosettapass.codec.otp

import kotlinx.serialization.json.*
import takagi.ru.rosettapass.codec.csv.CsvText
import takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec
import takagi.ru.rosettapass.model.*
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object TwoFasAdapter {
    private const val REFERENCE = "tRViSsLKzd86Hprh4ceC2OP7xazn4rrt4xhfEUbOjxLX8Rc3mkISXE0lWbmnWfggogbBJhtYgpK6fMl1D6mtsy92R3HkdGfwuXbzLebqVFJsR7IZ2w58t938iymwG4824igYy1wi6n2WDpO1Q1P69zwJGs2F5a1qP4MyIiDSD7NCV2OvidXQCBnDlGfmz0f1BQySRkkt4ryiJeCjD2o4QsveJ9uDBUn8ELyOrESv5R5DMDkD4iAF8TXU7KyoJujd"
    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
    fun detect(bytes: ByteArray): FormatId? = runCatching {
        val root = Json.parseToJsonElement(CsvText.decode(bytes)).jsonObject
        if (root["schemaVersion"] == null || (root["services"] !is JsonArray && root["servicesEncrypted"] == null)) null
        else if (root.text("servicesEncrypted").isNotEmpty() || root.text("reference").isNotEmpty()) FormatId.TWO_FAS_ENCRYPTED else FormatId.TWO_FAS_JSON
    }.getOrNull()

    fun importBytes(bytes: ByteArray, password: String?, label: String): VaultBundle {
        val root = try { Json.parseToJsonElement(CsvText.decode(bytes)).jsonObject }
        catch (_: Exception) { throw IllegalArgumentException("Invalid 2FAS backup") }
        require(root["schemaVersion"]?.jsonPrimitive?.intOrNull in setOf(3, 4)) { "Unsupported 2FAS backup version" }
        val encrypted = root.text("servicesEncrypted").isNotEmpty() || root.text("reference").isNotEmpty()
        val services = if (encrypted) {
            require(password != null) { "2FAS backup password required" }
            try {
                val reference = decrypt(root.text("reference"), password)
                try { require(reference.decodeToString() == REFERENCE) { "Invalid 2FAS reference" } } finally { reference.fill(0) }
                val decoded = decrypt(root.text("servicesEncrypted"), password)
                try { Json.parseToJsonElement(CsvText.decode(decoded)).jsonArray } finally { decoded.fill(0) }
            } catch (_: Exception) { throw IllegalArgumentException("2FAS 备份密码错误或数据损坏 / Incorrect password or damaged 2FAS backup") }
        } else root["services"] as? JsonArray ?: throw IllegalArgumentException("Missing 2FAS services")
        val groups = (root["groups"] as? JsonArray).orEmpty().associate { it.jsonObject.text("id") to it.jsonObject.text("name") }
        val warnings = mutableListOf<String>()
        val items = services.mapIndexedNotNull { index, value ->
            try {
                val s = value.jsonObject
                val o = s["otp"]!!.jsonObject
                val type = when (o.text("tokenType").uppercase(Locale.ROOT)) {
                    "", "TOTP" -> OtpType.TOTP; "HOTP" -> OtpType.HOTP
                    else -> { warnings += "2FAS record ${index + 1}: unsupported OTP type skipped"; return@mapIndexedNotNull null }
                }
                val secret = KeePassTotpCodec.normalizeSecret(s.text("secret"))
                require(KeePassTotpCodec.isValidSecret(secret))
                val algorithm = requireNotNull(KeePassTotpCodec.normalizeAlgorithm(o.text("algorithm")))
                require(listOf("digits", "period", "counter").none { o[it] != null && o[it] != JsonNull && (o[it] as? JsonPrimitive)?.intOrNull == null })
                val digits = (o["digits"] as? JsonPrimitive)?.intOrNull ?: 6
                val period = (o["period"] as? JsonPrimitive)?.intOrNull ?: 30
                val counter = (o["counter"] as? JsonPrimitive)?.longOrNull ?: 0
                require(digits in setOf(6, 8) && period > 0 && counter in 0..Int.MAX_VALUE.toLong())
                val account = o.text("account").ifEmpty { o.text("label") }
                VaultItem(type = ItemType.TOTP, title = s.text("name"), folder = groups[s.text("groupId")].orEmpty(), username = account,
                    modifiedAt = (s["updatedAt"] as? JsonPrimitive)?.longOrNull ?: 0,
                    totp = OtpCredential(secret, o.text("issuer"), account, period, digits, algorithm, type, counter))
            } catch (_: Exception) { throw IllegalArgumentException("Invalid 2FAS record ${index + 1}") }
        }
        return VaultBundle(label, if (encrypted) FormatId.TWO_FAS_ENCRYPTED else FormatId.TWO_FAS_JSON, items, warnings,
            SourceAccounting(services.size, items.size, services.size - items.size))
    }

    fun canExport(item: VaultItem): Boolean = item.totp?.let { it.otpType in setOf(OtpType.TOTP, OtpType.HOTP) &&
        it.counter in 0..Int.MAX_VALUE.toLong() && it.digits in setOf(6, 8) && it.period > 0 &&
        KeePassTotpCodec.isValidSecret(it.secret) && KeePassTotpCodec.normalizeAlgorithm(it.algorithm) != null } == true

    fun exportBytes(items: List<VaultItem>, encrypted: Boolean, password: String?): Pair<ByteArray, List<String>> {
        if (encrypted) require(!password.isNullOrEmpty()) { "2FAS backup password required" }
        val selected = items.filter(::canExport)
        val groups = selected.map { it.folder }.filter(String::isNotEmpty).distinct().associateWith { UUID.randomUUID().toString() }
        val services = JsonArray(selected.mapIndexed { index, item ->
            val otp = item.totp!!
            buildJsonObject {
                put("name", item.title); put("secret", otp.secret); put("updatedAt", item.modifiedAt)
                put("serviceTypeID", JsonNull); put("badge", JsonNull); put("icon", JsonNull)
                put("groupId", groups[item.folder]?.let(::JsonPrimitive) ?: JsonNull)
                putJsonObject("order") { put("position", index) }
                putJsonObject("otp") {
                    put("link", KeePassTotpCodec.buildOtpAuthUri(otp, item.title)); put("label", otp.accountName)
                    put("account", otp.accountName); put("issuer", otp.issuer); put("digits", otp.digits)
                    put("period", otp.period); put("algorithm", otp.algorithm); put("counter", otp.counter)
                    put("tokenType", otp.otpType.name); put("source", "Manual")
                }
            }
        })
        val root = buildJsonObject {
            put("schemaVersion", 4); put("appOrigin", "android"); put("appVersionName", "RosettaPass"); put("appVersionCode", 0)
            put("updatedAt", System.currentTimeMillis())
            put("groups", JsonArray(groups.map { (name, id) -> buildJsonObject {
                put("id", id); put("name", name); put("isExpanded", true); put("updatedAt", System.currentTimeMillis())
            } }))
            if (encrypted) {
                val salt = ByteArray(256).also(SecureRandom()::nextBytes)
                val key = key(password!!, salt)
                try {
                    put("services", JsonArray(emptyList()))
                    put("servicesEncrypted", encrypt(services.toString(), key, salt))
                    put("reference", encrypt(REFERENCE, key, salt))
                } finally { key.fill(0) }
            } else put("services", services)
        }
        val warnings = buildList {
            if (selected.size != items.size) add("2FAS: ${items.size - selected.size} unsupported record(s) omitted; only TOTP/HOTP with supported parameters are written")
            if (selected.any { it.notes.isNotEmpty() || it.customFields.isNotEmpty() }) add("2FAS does not store notes or custom fields")
        }
        return root.toString().toByteArray() to warnings
    }

    private fun key(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, 10_000, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }
    private fun encrypt(text: String, key: ByteArray, salt: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        val plain = text.toByteArray()
        return try { listOf(cipher.doFinal(plain), salt, cipher.iv).joinToString(":") { Base64.getEncoder().encodeToString(it) } }
        finally { plain.fill(0) }
    }
    private fun decrypt(text: String, password: String): ByteArray {
        val parts = text.split(':'); require(parts.size == 3)
        val data = Base64.getDecoder().decode(parts[0]); val salt = Base64.getDecoder().decode(parts[1]); val iv = Base64.getDecoder().decode(parts[2])
        require(salt.size in 16..256 && iv.size == 12 && data.size >= 16)
        val key = key(password, salt)
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)); doFinal(data) }
        } finally { key.fill(0) }
    }
}
