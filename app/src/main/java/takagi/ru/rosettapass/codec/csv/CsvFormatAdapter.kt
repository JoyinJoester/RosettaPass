package takagi.ru.rosettapass.codec.csv

import takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec
import takagi.ru.rosettapass.model.*
import java.io.BufferedReader
import java.io.StringReader
import java.util.Locale

object CsvFormatAdapter {
    private val nativeAuthenticatorHeader = listOf("folder", "favorite", "type", "name", "login_uri", "login_totp")

    fun detectCsvFormat(text: String): FormatId {
        val reader = BufferedReader(StringReader(text.removePrefix("\uFEFF")))
        val firstRecord = CsvRecords.read(reader)?.trim().orEmpty()
        if (firstRecord.isBlank()) return FormatId.CHROME_CSV
        val headers = CsvRecords.fields(firstRecord, CsvRecords.delimiter(firstRecord)).map { it.trim().lowercase(Locale.ROOT) }
        val headerSet = headers.toSet()
        ManagerCsvAdapter.detect(headerSet)?.let { return it }
        if (headers == nativeAuthenticatorHeader) return FormatId.BITWARDEN_AUTH_CSV

        if (headers.firstOrNull() == "secretinputexportfile") {
            return FormatId.PASSWORD_KEYBOARD_CSV
        }
        if ("login_username" in headerSet || "login_password" in headerSet || "login_uri" in headerSet) {
            return FormatId.BITWARDEN_CSV
        }
        if ("totp" in headerSet && "folder" in headerSet && "name" in headerSet && "login_password" !in headerSet && "password" !in headerSet) {
            return FormatId.BITWARDEN_AUTH_CSV
        }
        if ("group" in headerSet && "title" in headerSet && "password" in headerSet) {
            return FormatId.KEEPASS_CSV
        }
        BrowserCsvAdapter.detect(headerSet)?.let { return it }
        if ("otpauth" in headerSet || ("title" in headerSet && "website" in headerSet && "username" in headerSet)) {
            return FormatId.ONEPASSWORD_CSV
        }
        if ("name" in headerSet && "url" in headerSet && "totp" in headerSet && "password" in headerSet) {
            return FormatId.PROTON_PASS_CSV
        }
        if (("cardno" in headerSet || "card_no" in headerSet || "cardnumber" in headerSet || "卡号" in headerSet) && "title" in headerSet) {
            return FormatId.PASSWORD_KEYBOARD_CSV
        }
        return FormatId.CHROME_CSV
    }

    fun importCsv(text: String, formatOverride: FormatId?, sourceLabel: String): VaultBundle {
        val cleaned = text.removePrefix("\uFEFF")
        val format = formatOverride ?: detectCsvFormat(cleaned)
        if (format in BrowserCsvAdapter.formats) return BrowserCsvAdapter.importCsv(cleaned, format, sourceLabel)
        val reader = BufferedReader(StringReader(cleaned))

        val firstRecord = CsvRecords.read(reader) ?: return VaultBundle(sourceLabel, format, emptyList())
        val firstFields = CsvRecords.fields(firstRecord)
        val firstLower = firstFields.map { it.trim().lowercase(Locale.ROOT) }

        var secretInputMode: String? = null
        val headerFields: List<String> = if (firstLower.firstOrNull() == "secretinputexportfile") {
            secretInputMode = firstLower.getOrNull(1)
            val next = CsvRecords.read(reader) ?: return VaultBundle(sourceLabel, format, emptyList())
            CsvRecords.fields(next).map { it.trim().lowercase(Locale.ROOT) }
        } else {
            firstLower
        }

        val headerMap = headerFields.withIndex().associate { (i, h) -> h to i }
        val credentialHeaders = setOf("username", "user", "login", "account", "email", "login_username", "用户名", "账号",
            "password", "pass", "pwd", "login_password", "密码", "notes", "note", "comment", "comments", "remarks", "remark", "extra", "备注",
            "totp", "otpauth", "otp", "one-time password", "login_totp", "secret", "cardno", "card_no", "cardnumber", "card number", "卡号")
        require(headerFields.any { it in credentialHeaders }) { "Unrecognized CSV headers; select a supported password manager export" }
        require(headerFields.filter(String::isNotEmpty).distinct().size == headerFields.count(String::isNotEmpty)) { "CSV contains duplicate column names" }
        val items = mutableListOf<VaultItem>()
        val warnings = mutableListOf<String>()
        var records = 0

        while (true) {
            val record = CsvRecords.read(reader) ?: break
            if (record.isBlank()) continue
            records++
            val cols = CsvRecords.fields(record)
            // The Android Authenticator exporter appends issuer/period/digits without naming them.
            val nativeAuthenticatorExtras = format == FormatId.BITWARDEN_AUTH_CSV &&
                headerFields == nativeAuthenticatorHeader && cols.size == 9
            require(cols.size <= headerFields.size || nativeAuthenticatorExtras) { "CSV row contains more fields than its header" }
            fun col(vararg names: String): String {
                for (n in names) {
                    val idx = headerMap[n.lowercase(Locale.ROOT)] ?: continue
                    val value = cols.getOrNull(idx)
                    if (!value.isNullOrEmpty()) return value
                }
                return ""
            }

            when (format) {
                FormatId.BITWARDEN_AUTH_CSV -> {
                    val folder = col("folder")
                    val name = col("name", "title")
                    val favorite = col("favorite") in setOf("1", "true")
                    val totpRaw = col("totp", "login_totp", "otpauth", "secret")
                    val otp = KeePassTotpCodec.parse(KeePassTotpCodec.Fields(otp = totpRaw, issuer = name))
                    if (nativeAuthenticatorExtras) require(otp != null && cols[6] == otp.issuer &&
                        cols[7].toIntOrNull() == otp.period && cols[8].toIntOrNull() == otp.digits) {
                        "Bitwarden Authenticator trailing OTP metadata does not match the URI"
                    }
                    if (otp != null) {
                        items += VaultItem(
                            type = ItemType.TOTP,
                            title = name.ifBlank { otp.issuer.ifBlank { otp.accountName.ifBlank { "TOTP" } } },
                            folder = folder,
                            favorite = favorite,
                            username = otp.accountName,
                            totp = otp
                        )
                    } else if (totpRaw.isNotBlank()) {
                        warnings += "Skipped invalid TOTP entry: '$name'"
                    }
                }

                FormatId.BITWARDEN_CSV -> {
                    val folder = col("folder")
                    val favorite = col("favorite") in setOf("1", "true")
                    val typeStr = col("type").lowercase(Locale.ROOT)
                    val name = col("name", "title")
                    val notes = col("notes", "note")
                    val fieldsRaw = col("fields")
                    val customFields = parseBitwardenCsvFields(fieldsRaw)
                    val uri = col("login_uri", "url", "website")
                    val user = col("login_username", "username")
                    val pass = col("login_password", "password")
                    val totpRaw = col("login_totp", "totp")
                    val totp = if (totpRaw.isNotBlank()) {
                        KeePassTotpCodec.parse(KeePassTotpCodec.Fields(otp = totpRaw, issuer = name, accountName = user))
                    } else null

                    val isNote = typeStr == "note" || (user.isEmpty() && pass.isEmpty() && uri.isEmpty() && totp == null && notes.isNotEmpty())
                    val itemType = when {
                        isNote -> ItemType.NOTE
                        user.isEmpty() && pass.isEmpty() && uri.isEmpty() && totp != null -> ItemType.TOTP
                        else -> ItemType.LOGIN
                    }
                    if (name.isNotBlank() || user.isNotBlank() || pass.isNotBlank() || notes.isNotBlank() || totp != null) {
                        items += VaultItem(
                            type = itemType,
                            title = name.ifBlank { uri.ifBlank { user.ifBlank { "Untitled" } } },
                            folder = folder,
                            favorite = favorite,
                            urls = uri.split(",", " ", "\n").map(String::trim).filter(String::isNotEmpty),
                            username = user,
                            password = pass,
                            totp = totp,
                            notes = notes,
                            customFields = customFields
                        )
                    }
                }

                FormatId.PASSWORD_KEYBOARD_CSV -> {
                    val title = col("title", "name", "标题")
                    val notes = col("remarks", "remark", "notes", "note", "备注")
                    val cardNumber = col("cardno", "card_no", "cardnumber", "card number", "卡号")
                    if (secretInputMode == "card" || cardNumber.isNotBlank()) {
                        val expiry = col("expiry", "expdate", "有效期")
                        val expParts = expiry.split("/", "-").map(String::trim)
                        items += VaultItem(
                            type = ItemType.CARD,
                            title = title.ifBlank { "Card" },
                            card = CardCredential(
                                cardholderName = col("cardholder", "holder", "持卡人"),
                                brand = col("bank", "brand", "银行"),
                                number = cardNumber,
                                expMonth = expParts.getOrNull(0).orEmpty(),
                                expYear = expParts.getOrNull(1).orEmpty(),
                                code = col("cvv", "cvc", "securitycode", "安全码")
                            ),
                            notes = notes
                        )
                    } else if (secretInputMode == "normal" || (col("password").isBlank() && col("username").isBlank() && notes.isNotBlank())) {
                        items += VaultItem(
                            type = ItemType.NOTE,
                            title = title.ifBlank { "Note" },
                            notes = notes
                        )
                    } else {
                        val user = col("username", "account", "用户名", "账号")
                        val pass = col("password", "pwd", "密码")
                        val url = col("website", "url", "网址")
                        if (title.isNotBlank() || user.isNotBlank() || pass.isNotBlank()) {
                            items += VaultItem(
                                type = ItemType.LOGIN,
                                title = title.ifBlank { url.ifBlank { user.ifBlank { "Login" } } },
                                urls = listOfNotNull(url.takeIf { it.isNotBlank() }),
                                username = user,
                                password = pass,
                                notes = notes
                            )
                        }
                    }
                }

                else -> {
                    // Chrome, KeePass, 1Password, Proton Pass, Generic CSV
                    val folder = col("group", "folder", "vault", "category")
                    val title = col("title", "name", "service", "appname", "标题")
                    val url = col("url", "website", "uri", "origin", "login_uri", "网址")
                    val user = col("username", "user", "login", "account", "email", "login_username", "用户名")
                    val pass = col("password", "pass", "pwd", "login_password", "密码")
                    val notes = col("notes", "note", "comment", "comments", "remarks", "extra", "备注")
                    val totpRaw = col("totp", "otpauth", "otp", "one-time password", "login_totp")
                    val totp = if (totpRaw.isNotBlank()) {
                        KeePassTotpCodec.parse(KeePassTotpCodec.Fields(otp = totpRaw, issuer = title, accountName = user))
                    } else null

                    val itemType = when {
                        user.isEmpty() && pass.isEmpty() && url.isEmpty() && totp != null -> ItemType.TOTP
                        user.isEmpty() && pass.isEmpty() && url.isEmpty() && notes.isNotEmpty() -> ItemType.NOTE
                        else -> ItemType.LOGIN
                    }
                    if (title.isNotBlank() || user.isNotBlank() || pass.isNotBlank() || url.isNotBlank() || totp != null || notes.isNotBlank()) {
                        items += VaultItem(
                            type = itemType,
                            title = title.ifBlank { url.ifBlank { user.ifBlank { "Untitled" } } },
                            folder = folder,
                            urls = listOfNotNull(url.takeIf { it.isNotBlank() }),
                            username = user,
                            password = pass,
                            totp = totp,
                            notes = notes
                        )
                    }
                }
            }
        }

        return VaultBundle(sourceLabel = sourceLabel, sourceFormat = format, items = items, warnings = warnings,
            accounting = SourceAccounting(records, items.size, records - items.size))
    }

    fun exportCsv(items: List<VaultItem>, targetFormat: FormatId): Pair<ByteArray, List<String>> {
        if (targetFormat in BrowserCsvAdapter.formats) return BrowserCsvAdapter.exportCsv(items, targetFormat)
        val sb = StringBuilder()
        val warnings = mutableListOf<String>()
        var skippedPasskeys = 0
        var skippedCards = 0
        var skippedNotes = 0
        var skippedTotps = 0

        when (targetFormat) {
            FormatId.CHROME_CSV -> {
                sb.appendLine("name,url,username,password,note")
                for (item in items) {
                    if (item.passkey != null) skippedPasskeys++
                    when (item.type) {
                        ItemType.LOGIN -> {
                            if (item.totp != null) skippedTotps++
                            sb.appendLine(
                                CsvRecords.row(
                                    item.title,
                                    item.urls.firstOrNull().orEmpty(),
                                    item.username,
                                    item.password,
                                    item.notes
                                )
                            )
                        }
                        ItemType.TOTP -> skippedTotps++
                        ItemType.NOTE -> skippedNotes++
                        ItemType.CARD, ItemType.IDENTITY, ItemType.ADDRESS, ItemType.SSH_KEY, ItemType.WIFI, ItemType.LICENSE -> skippedCards++
                        ItemType.PASSKEY -> Unit
                    }
                }
            }

            FormatId.BITWARDEN_CSV -> {
                sb.appendLine("folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp")
                for (item in items) {
                    if (item.passkey != null) skippedPasskeys++
                    when (item.type) {
                        ItemType.LOGIN, ItemType.TOTP -> {
                            val fieldsStr = item.customFields.joinToString("\n") { "${it.name}: ${it.value}" }
                            val totpUri = item.totp?.let { KeePassTotpCodec.buildOtpAuthUri(it, item.title) }.orEmpty()
                            sb.appendLine(
                                CsvRecords.row(
                                    item.folder,
                                    if (item.favorite) "1" else "",
                                    "login",
                                    item.title,
                                    item.notes,
                                    fieldsStr,
                                    "",
                                    item.urls.joinToString(","),
                                    item.username,
                                    item.password,
                                    totpUri
                                )
                            )
                        }
                        ItemType.NOTE -> {
                            val fieldsStr = item.customFields.joinToString("\n") { "${it.name}: ${it.value}" }
                            sb.appendLine(
                                CsvRecords.row(
                                    item.folder,
                                    if (item.favorite) "1" else "",
                                    "note",
                                    item.title,
                                    item.notes,
                                    fieldsStr,
                                    "", "", "", "", ""
                                )
                            )
                        }
                        ItemType.CARD, ItemType.IDENTITY, ItemType.ADDRESS, ItemType.SSH_KEY, ItemType.WIFI, ItemType.LICENSE -> skippedCards++
                        ItemType.PASSKEY -> Unit
                    }
                }
            }

            FormatId.KEEPASS_CSV -> {
                sb.appendLine("Group,Title,Username,Password,URL,Notes,TOTP")
                for (item in items) {
                    if (item.passkey != null) skippedPasskeys++
                    when (item.type) {
                        ItemType.LOGIN, ItemType.TOTP, ItemType.NOTE -> {
                            val totpUri = item.totp?.let { KeePassTotpCodec.buildOtpAuthUri(it, item.title) }.orEmpty()
                            sb.appendLine(
                                CsvRecords.row(
                                    item.folder.ifBlank { "Root" },
                                    item.title,
                                    item.username,
                                    item.password,
                                    item.urls.firstOrNull().orEmpty(),
                                    item.notes,
                                    totpUri
                                )
                            )
                        }
                        ItemType.CARD, ItemType.IDENTITY, ItemType.ADDRESS, ItemType.SSH_KEY, ItemType.WIFI, ItemType.LICENSE -> skippedCards++
                        ItemType.PASSKEY -> Unit
                    }
                }
            }

            FormatId.ONEPASSWORD_CSV -> {
                sb.appendLine("Title,Website,Username,Password,OTPAuth,Notes")
                for (item in items) {
                    if (item.passkey != null) skippedPasskeys++
                    when (item.type) {
                        ItemType.LOGIN, ItemType.TOTP, ItemType.NOTE -> {
                            val totpUri = item.totp?.let { KeePassTotpCodec.buildOtpAuthUri(it, item.title) }.orEmpty()
                            sb.appendLine(
                                CsvRecords.row(
                                    item.title,
                                    item.urls.firstOrNull().orEmpty(),
                                    item.username,
                                    item.password,
                                    totpUri,
                                    item.notes
                                )
                            )
                        }
                        ItemType.CARD, ItemType.IDENTITY, ItemType.ADDRESS, ItemType.SSH_KEY, ItemType.WIFI, ItemType.LICENSE -> skippedCards++
                        ItemType.PASSKEY -> Unit
                    }
                }
            }

            FormatId.PROTON_PASS_CSV -> {
                sb.appendLine("name,url,username,password,note,totp")
                for (item in items) {
                    if (item.passkey != null) skippedPasskeys++
                    when (item.type) {
                        ItemType.LOGIN, ItemType.TOTP, ItemType.NOTE -> {
                            val totpUri = item.totp?.let { KeePassTotpCodec.buildOtpAuthUri(it, item.title) }.orEmpty()
                            sb.appendLine(
                                CsvRecords.row(
                                    item.title,
                                    item.urls.firstOrNull().orEmpty(),
                                    item.username,
                                    item.password,
                                    item.notes,
                                    totpUri
                                )
                            )
                        }
                        ItemType.CARD, ItemType.IDENTITY, ItemType.ADDRESS, ItemType.SSH_KEY, ItemType.WIFI, ItemType.LICENSE -> skippedCards++
                        ItemType.PASSKEY -> Unit
                    }
                }
            }

            FormatId.BITWARDEN_AUTH_CSV -> {
                sb.appendLine("folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp")
                for (item in items) {
                    val otp = item.totp ?: continue
                    val totpUri = KeePassTotpCodec.buildOtpAuthUri(otp, item.title)
                    sb.appendLine(
                        CsvRecords.row(
                            item.folder,
                            if (item.favorite) "1" else "",
                            "login",
                            item.title,
                            item.notes,
                            "", "", "", "", "",
                            totpUri
                        )
                    )
                }
            }

            else -> error("Unsupported CSV export format: $targetFormat")
        }

        if (skippedPasskeys > 0) warnings += "CSV cannot store Passkeys ($skippedPasskeys omitted)."
        if (skippedCards > 0) warnings += "Target CSV format skipped $skippedCards payment card(s)."
        if (skippedNotes > 0) warnings += "Chrome CSV skipped $skippedNotes secure note(s)."
        if (skippedTotps > 0) warnings += "Chrome CSV does not support TOTP ($skippedTotps omitted)."

        return sb.toString().toByteArray(Charsets.UTF_8) to warnings
    }

    private fun parseBitwardenCsvFields(raw: String): List<CustomField> {
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val idx = line.indexOf(':')
            // Bitwarden inserts exactly one separator space after the colon.
            if (idx <= 0) null else CustomField(line.substring(0, idx), line.substring(idx + 1).removePrefix(" "))
        }
    }
}
