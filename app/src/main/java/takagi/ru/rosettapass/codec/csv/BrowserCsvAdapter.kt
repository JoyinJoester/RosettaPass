package takagi.ru.rosettapass.codec.csv

import takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec
import takagi.ru.rosettapass.model.*
import java.io.BufferedReader
import java.io.StringReader
import java.util.Locale
import java.util.UUID

/** Native browser password CSV dialects. Field values are never trimmed or URL-decoded. */
object BrowserCsvAdapter {
    val formats = setOf(FormatId.CHROME_CSV, FormatId.VIA_CSV, FormatId.FIREFOX_CSV, FormatId.SAFARI_CSV)
    private val aliases = mapOf(
        "title" to setOf("name", "title", "service", "网站名称", "名称", "标题"),
        "url" to setOf("url", "website", "uri", "origin", "hostname", "网址", "网站", "网站地址", "网站网址", "链接"),
        "username" to setOf("username", "user name", "user", "login", "account", "email", "用户名", "用户名称", "账号", "帐号", "账户"),
        "password" to setOf("password", "pass", "pwd", "密码", "口令"),
        "notes" to setOf("note", "notes", "comment", "comments", "remark", "remarks", "备注", "注释"),
        "otp" to setOf("otpauth", "totp", "otp", "one-time password")
    )
    private val firefoxMetadata = listOf("httpRealm", "formActionOrigin", "guid", "timeCreated", "timeLastUsed", "timePasswordChanged")
    private fun normalize(value: String) = value.trim().lowercase(Locale.ROOT)

    fun detect(headers: Set<String>): FormatId? = when {
        headers.any { it in setOf("httprealm", "formactionorigin", "timepasswordchanged") } -> FormatId.FIREFOX_CSV
        "hostname" in headers && "password" in headers -> FormatId.FIREFOX_CSV
        "title" in headers && "url" in headers && "password" in headers && "group" !in headers -> FormatId.SAFARI_CSV
        else -> null
    }

    fun importCsv(text: String, format: FormatId, label: String): VaultBundle {
        val reader = BufferedReader(StringReader(text.removePrefix("\uFEFF")))
        val header = CsvRecords.read(reader) ?: return VaultBundle(label, format, emptyList())
        if (header.isBlank()) return VaultBundle(label, format, emptyList())
        val delimiter = CsvRecords.delimiter(header)
        val originalHeaders = CsvRecords.fields(header, delimiter)
        val headers = originalHeaders.map(::normalize)
        require(headers.distinct().size == headers.size) { "CSV contains duplicate column names / CSV 有重复列名" }
        val mapped = aliases.mapValues { (_, names) ->
            val indexes = headers.withIndex().filter { it.value in names }.map { it.index }
            require(indexes.size <= 1) { "CSV contains conflicting credential columns / CSV 的账号密码列存在歧义" }
            indexes.singleOrNull()
        }
        require(mapped["password"] != null) { "未找到密码列，请选择浏览器“导出密码”的 CSV / No password column in browser CSV" }
        val consumed = mapped.values.filterNotNull().toSet()
        val items = mutableListOf<VaultItem>()
        var skippedInternal = 0
        var row = 1
        var records = 0
        while (true) {
            val record = CsvRecords.read(reader) ?: break
            row++
            if (record.isBlank()) continue
            records++
            val values = CsvRecords.fields(record, delimiter)
            require(values.size == headers.size) { "CSV 第 $row 行列数与表头不一致 / CSV row $row has a different column count" }
            if (values.all(String::isEmpty)) continue
            fun value(key: String) = mapped[key]?.let { values[it] }.orEmpty()
            fun metadata(key: String) = headers.indexOf(normalize(key)).takeIf { it >= 0 }?.let { values[it] }.orEmpty()
            val url = value("url")
            if (format == FormatId.FIREFOX_CSV && url == "chrome://FirefoxAccounts") { skippedInternal++; continue }
            val title = value("title").ifEmpty { url.ifEmpty { value("username").ifEmpty { "Login" } } }
            val otpRaw = value("otp")
            val otp = if (otpRaw.isNotEmpty()) {
                KeePassTotpCodec.parse(KeePassTotpCodec.Fields(otp = otpRaw, issuer = title, accountName = value("username")))
                    ?: throw IllegalArgumentException("CSV 第 $row 行的验证码字段无效 / Invalid OTP in CSV row $row")
            } else null
            val fields = headers.indices.filter { it !in consumed && values[it].isNotEmpty() }.map {
                CustomField("Browser:${originalHeaders[it].trim()}", values[it])
            }
            val created = metadata("timeCreated").toLongOrNull()?.takeIf { it >= 0 } ?: System.currentTimeMillis()
            val modified = metadata("timePasswordChanged").toLongOrNull()?.takeIf { it >= 0 } ?: created
            items += VaultItem(type = ItemType.LOGIN, title = title, urls = listOfNotNull(url.takeIf(String::isNotEmpty)),
                username = value("username"), password = value("password"), notes = value("notes"), totp = otp,
                customFields = fields, createdAt = created, modifiedAt = modified)
        }
        val warnings = if (skippedInternal > 0) listOf("已跳过 $skippedInternal 条 Firefox 内部同步记录 / Skipped $skippedInternal internal Firefox sync record(s)") else emptyList()
        return VaultBundle(label, format, items, warnings, SourceAccounting(records, items.size, records - items.size))
    }

    fun exportCsv(items: List<VaultItem>, format: FormatId): Pair<ByteArray, List<String>> {
        require(format in formats)
        val headers = when (format) {
            FormatId.FIREFOX_CSV -> listOf("url", "username", "password") + firefoxMetadata
            FormatId.SAFARI_CSV -> listOf("Title", "URL", "Username", "Password", "Notes", "OTPAuth")
            else -> listOf("name", "url", "username", "password", "note")
        }
        val output = StringBuilder(CsvRecords.row(*headers.toTypedArray())).append("\r\n")
        items.filter { it.type == ItemType.LOGIN }.forEach { item ->
            fun meta(name: String) = item.customFields.firstOrNull { it.name.equals("Browser:$name", true) }?.value
            val values = when (format) {
                FormatId.FIREFOX_CSV -> listOf(item.urls.firstOrNull().orEmpty(), item.username, item.password,
                    meta("httpRealm").orEmpty(), meta("formActionOrigin").orEmpty(), meta("guid") ?: "{${UUID.nameUUIDFromBytes(item.id.toByteArray(Charsets.UTF_8))}}",
                    meta("timeCreated") ?: item.createdAt.toString(), meta("timeLastUsed") ?: item.modifiedAt.toString(),
                    meta("timePasswordChanged") ?: item.modifiedAt.toString())
                FormatId.SAFARI_CSV -> listOf(item.title, item.urls.firstOrNull().orEmpty(), item.username, item.password,
                    item.notes, item.totp?.let { KeePassTotpCodec.buildOtpAuthUri(it, item.title) }.orEmpty())
                else -> listOf(item.title, item.urls.firstOrNull().orEmpty(), item.username, item.password, item.notes)
            }
            output.append(CsvRecords.row(*values.toTypedArray())).append("\r\n")
        }
        val warnings = exportWarnings(items, format, isZh = false).toMutableList()
        if (items.any { it.type != ItemType.LOGIN }) warnings += "Browser password CSV exports login items only."
        if (!format.supportsInlineTotp && items.any { it.totp != null }) warnings += "This browser CSV does not store OTP credentials."
        if (items.any { it.passkey != null }) warnings += "Browser password CSV does not store Passkeys."
        return output.toString().toByteArray(Charsets.UTF_8) to warnings
    }

    fun exportWarnings(items: List<VaultItem>, format: FormatId, isZh: Boolean): List<String> {
        val logins = items.filter { it.type == ItemType.LOGIN }
        return buildList {
            if (format == FormatId.FIREFOX_CSV && logins.any { it.notes.isNotEmpty() })
                add(if (isZh) "此浏览器 CSV 不保存密码条目的备注" else "This browser CSV does not preserve login notes")
            if (format == FormatId.FIREFOX_CSV && logins.any { it.title.isNotEmpty() })
                add(if (isZh) "Firefox CSV 没有标题列，导入后使用网址作为标题" else "Firefox CSV has no title column; imported titles use the URL")
            if (logins.any { it.urls.size > 1 })
                add(if (isZh) "此浏览器 CSV 每条记录仅保存第一个网址" else "This browser CSV stores only the first URL per login")
            if (logins.any { item -> item.customFields.any { field ->
                format != FormatId.FIREFOX_CSV || firefoxMetadata.none { field.name.equals("Browser:$it", true) }
            } }) add(if (isZh) "目标浏览器 CSV 无法保存部分扩展字段；如需完整保留，请选择 KeePass 或 Bitwarden JSON"
                else "Some extra fields cannot be stored in the target browser CSV; use KeePass or Bitwarden JSON to retain them")
        }
    }
}
