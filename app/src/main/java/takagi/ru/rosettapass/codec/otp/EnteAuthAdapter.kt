package takagi.ru.rosettapass.codec.otp

import kotlinx.serialization.json.*
import takagi.ru.rosettapass.codec.csv.CsvText
import takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec
import takagi.ru.rosettapass.model.*
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

object EnteAuthAdapter {
    fun detect(bytes: ByteArray): Boolean = runCatching {
        val root = Json.parseToJsonElement(CsvText.decode(bytes)).jsonObject
        val items = root["items"] as? JsonArray ?: return false
        items.isNotEmpty() && items.all { (it as? JsonObject)?.get("rawData") is JsonPrimitive }
    }.getOrDefault(false)

    fun importBytes(bytes: ByteArray, label: String): VaultBundle {
        val text = CsvText.decode(bytes)
        val sources: List<Pair<String, JsonObject?>> = if (text.trimStart().startsWith('{')) {
            val root = try { Json.parseToJsonElement(text).jsonObject } catch (_: Exception) { throw IllegalArgumentException("Invalid Ente export") }
            require(root["encryptedData"] == null) { "Export plaintext from Ente Auth first" }
            (root["items"] as? JsonArray ?: throw IllegalArgumentException("Missing Ente items")).map {
                val row = it.jsonObject
                row["rawData"]!!.jsonPrimitive.content to (row["display"] as? JsonObject)
            }
        } else text.lineSequence().filter { it.isNotBlank() }.map { it to null }.toList()
        val warnings = mutableListOf<String>()
        val items = sources.mapIndexedNotNull { index, (line, explicitDisplay) ->
            try {
                val otp = requireNotNull(KeePassTotpCodec.parseOtpAuthUri(line))
                require(otp.otpType in setOf(OtpType.TOTP, OtpType.HOTP, OtpType.STEAM))
                val uri = URI(line.trim())
                require(uri.fragment == null && uri.scheme == "otpauth")
                val query = linkedMapOf<String, String>()
                for (part in uri.rawQuery.orEmpty().split('&')) {
                    val key = URLDecoder.decode(part.substringBefore('='), "UTF-8")
                    require(!query.containsKey(key))
                    val raw = part.substringAfter('=', "")
                    query[key] = URLDecoder.decode(if (key == "codeDisplay") raw else raw.replace("+", "%2B"), "UTF-8")
                }
                query["period"]?.let { require((it.toIntOrNull() ?: 0) > 0) }
                query["digits"]?.let { require((it.toIntOrNull() ?: 0) in 1..10) }
                query["counter"]?.let { require((it.toLongOrNull() ?: -1) >= 0) }
                val display = explicitDisplay ?: query["codeDisplay"]?.let { Json.parseToJsonElement(it).jsonObject } ?: buildJsonObject { }
                if (display["trashed"] == JsonPrimitive(true)) { warnings += "Ente record ${index + 1}: trashed token skipped"; return@mapIndexedNotNull null }
                val tags = (display["tags"] as? JsonArray).orEmpty().map { it.jsonPrimitive.content }
                VaultItem(type = ItemType.TOTP, title = otp.issuer.ifEmpty { otp.accountName }, username = otp.accountName,
                    totp = otp, folder = tags.firstOrNull().orEmpty(), notes = display["note"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    favorite = display["pinned"] == JsonPrimitive(true), customFields = if (tags.isEmpty()) emptyList() else
                        listOf(CustomField("Ente:tags", JsonArray(tags.map(::JsonPrimitive)).toString())))
            } catch (_: Exception) { throw IllegalArgumentException("Invalid Ente OTP at line ${index + 1}") }
        }.toList()
        return VaultBundle(label, FormatId.ENTE_AUTH_TXT, items, warnings, SourceAccounting(sources.size, items.size, sources.size - items.size))
    }
    fun canExport(item: VaultItem) = item.totp?.otpType in setOf(OtpType.TOTP, OtpType.HOTP, OtpType.STEAM)
    fun exportBytes(items: List<VaultItem>): Pair<ByteArray, List<String>> {
        val selected = items.filter(::canExport)
        val text = selected.joinToString("\n", postfix = if (selected.isEmpty()) "" else "\n") { item ->
            val tags = item.customFields.firstOrNull { it.name == "Ente:tags" }?.value?.let { Json.parseToJsonElement(it).jsonArray }
                ?: JsonArray(listOfNotNull(item.folder.takeIf(String::isNotEmpty)).map(::JsonPrimitive))
            val display = buildJsonObject {
                put("tags", tags); put("note", item.notes); put("pinned", item.favorite); put("trashed", false)
            }
            val uri = KeePassTotpCodec.buildOtpAuthUri(item.totp!!, item.title)
            (if (item.totp.otpType == OtpType.STEAM) uri.replace("otpauth://totp/", "otpauth://steam/").replace("&encoder=steam", "") else uri) +
                "&codeDisplay=" + URLEncoder.encode(display.toString(), "UTF-8").replace("+", "%20")
        }
        return text.toByteArray() to buildList {
            if (selected.size != items.size) add("Ente text: unsupported records or OTP types omitted")
            if (selected.any { it.customFields.any { field -> field.name != "Ente:tags" } }) add("Ente text does not preserve arbitrary custom fields")
        }
    }
}
