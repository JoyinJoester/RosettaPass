package takagi.ru.rosettapass.codec

import takagi.ru.rosettapass.codec.bitwarden.BitwardenFormatAdapter
import takagi.ru.rosettapass.codec.csv.CsvFormatAdapter
import takagi.ru.rosettapass.codec.csv.BrowserCsvAdapter
import takagi.ru.rosettapass.codec.csv.CsvText
import takagi.ru.rosettapass.codec.csv.ManagerCsvAdapter
import takagi.ru.rosettapass.codec.cxf.CxfCredentialCodec
import takagi.ru.rosettapass.codec.keepass.KeePassFormatAdapter
import takagi.ru.rosettapass.codec.monica.MonicaFormatAdapter
import takagi.ru.rosettapass.codec.monica.MonicaArchive
import takagi.ru.rosettapass.codec.onepassword.OnePassword1PuxAdapter
import takagi.ru.rosettapass.codec.otp.OtpFormatAdapters
import takagi.ru.rosettapass.codec.otp.StratumDecryptor
import takagi.ru.rosettapass.codec.otp.TwoFasAdapter
import takagi.ru.rosettapass.codec.otp.EnteAuthAdapter
import takagi.ru.rosettapass.codec.otp.BitwardenAuthenticatorAdapter
import takagi.ru.rosettapass.codec.otp.EnteBackupCrypto
import takagi.ru.rosettapass.codec.passkey.PasskeyPrivateKeySupport
import takagi.ru.rosettapass.model.*
import java.util.Locale

object FormatRegistry {
    private val stratumDecryptor = StratumDecryptor()

    fun detectFormat(bytes: ByteArray, fileName: String = ""): FormatId {
        if (KeePassFormatAdapter.looksLikeKdbx(bytes)) return FormatId.KEEPASS_KDBX
        MonicaFormatAdapter.detectFormat(bytes, fileName)?.let { return it }
        if (OnePassword1PuxAdapter.looksLike1Pux(bytes, fileName)) return FormatId.ONEPASSWORD_1PUX
        NativeBackupAdapter.detect(bytes)?.let { return it }
        require(!MonicaArchive.isZip(bytes)) { "无法识别 ZIP 备份格式 / Unrecognized ZIP backup" }
        TwoFasAdapter.detect(bytes)?.let { return it }
        if (EnteBackupCrypto.detect(bytes)) return FormatId.ENTE_AUTH_ENCRYPTED
        if (EnteAuthAdapter.detect(bytes)) return FormatId.ENTE_AUTH_TXT
        if (stratumDecryptor.detectFileType(bytes) != StratumDecryptor.StratumFileType.NOT_STRATUM) {
            return FormatId.STRATUM_BACKUP
        }
        val lowerName = fileName.lowercase(Locale.ROOT)
        if (lowerName.endsWith(".kdbx")) return FormatId.KEEPASS_KDBX

        val text = runCatching { bytes.toString(Charsets.UTF_8) }.getOrNull().orEmpty()
        if (CxfCredentialCodec.looksLikeCxf(text)) return FormatId.CXF_JSON
        if (BitwardenFormatAdapter.looksLikeBitwardenJson(bytes)) {
            return if (BitwardenFormatAdapter.requiresPassword(bytes)) {
                FormatId.BITWARDEN_JSON_ENCRYPTED
            } else {
                FormatId.BITWARDEN_JSON
            }
        }
        if (OtpFormatAdapters.looksLikeAegisJson(text)) return FormatId.AEGIS_JSON
        if (OtpFormatAdapters.looksLikeSteamMaFile(text) || lowerName.endsWith(".mafile")) {
            return FormatId.STEAM_MAFILE
        }
        if (lowerName.endsWith(".stratum") || lowerName.endsWith(".authpro")) {
            return FormatId.STRATUM_BACKUP
        }
        if (OtpFormatAdapters.looksLikeOtpUriText(text) && !lowerName.endsWith(".csv")) {
            if (lowerName.contains("ente") || text.contains("codeDisplay=")) return FormatId.ENTE_AUTH_TXT
            return FormatId.OTP_URI_TXT
        }
        return CsvFormatAdapter.detectCsvFormat(CsvText.decode(bytes))
    }

    fun requiresPasswordToImport(bytes: ByteArray, format: FormatId): Boolean = when (format) {
        FormatId.ENTE_AUTH_ENCRYPTED -> true
        FormatId.TWO_FAS_JSON, FormatId.TWO_FAS_ENCRYPTED -> TwoFasAdapter.detect(bytes) == FormatId.TWO_FAS_ENCRYPTED
        FormatId.MONICA_ZIP_ENCRYPTED -> true
        FormatId.MONICA_ZIP, FormatId.MONICA_JSON, FormatId.MONICA_CSV -> MonicaFormatAdapter.isEncrypted(bytes)
        FormatId.KEEPASS_KDBX -> true
        FormatId.BITWARDEN_JSON, FormatId.BITWARDEN_JSON_ENCRYPTED ->
            BitwardenFormatAdapter.requiresPassword(bytes)
        FormatId.AEGIS_JSON ->
            OtpFormatAdapters.isEncryptedAegis(bytes.toString(Charsets.UTF_8))
        FormatId.STRATUM_BACKUP ->
            stratumDecryptor.requiresPassword(bytes)
        else -> false
    }

    fun importBytes(
        bytes: ByteArray,
        fileName: String,
        formatOverride: FormatId? = null,
        password: String? = null,
        keyFileBytes: ByteArray? = null
    ): VaultBundle {
        val format = formatOverride ?: detectFormat(bytes, fileName)
        val label = fileName.ifBlank { format.displayNameEn }
        return when (format) {
            FormatId.ENTE_AUTH_ENCRYPTED -> {
                require(password != null) { "Ente backup password required" }
                val plain = EnteBackupCrypto.decrypt(bytes, password)
                try { EnteAuthAdapter.importBytes(plain, label).copy(sourceFormat = format) } finally { plain.fill(0) }
            }
            FormatId.BITWARDEN_AUTH_JSON -> BitwardenAuthenticatorAdapter.importBytes(bytes, label)
            FormatId.PROTON_PASS_JSON, FormatId.DASHLANE_ZIP -> NativeBackupAdapter.importBytes(bytes, format, label)
            FormatId.LASTPASS_CSV, FormatId.NORDPASS_CSV, FormatId.DASHLANE_CSV -> ManagerCsvAdapter.importCsv(CsvText.decode(bytes), format, label)
            FormatId.TWO_FAS_JSON, FormatId.TWO_FAS_ENCRYPTED -> TwoFasAdapter.importBytes(bytes, password, label)
            FormatId.ENTE_AUTH_TXT -> EnteAuthAdapter.importBytes(bytes, label)
            FormatId.MONICA_ZIP, FormatId.MONICA_ZIP_ENCRYPTED, FormatId.MONICA_JSON, FormatId.MONICA_CSV ->
                MonicaFormatAdapter.importBytes(bytes, format, password, label)
            FormatId.CXF_SYSTEM, FormatId.CXF_JSON -> {
                val decoded = CxfCredentialCodec.decode(bytes.toString(Charsets.UTF_8))
                val warnings = decoded.skipped.entries.filter { it.value > 0 }.map { (reason, count) ->
                    "Skipped $count item(s): ${reason.name}"
                }
                VaultBundle(
                    sourceLabel = if (fileName.isNotBlank()) fileName else decoded.exporterName,
                    sourceFormat = format,
                    items = decoded.items,
                    warnings = warnings,
                    accounting = decoded.accounting
                )
            }

            FormatId.KEEPASS_KDBX -> KeePassFormatAdapter.importKdbx(bytes, password, keyFileBytes, label)
            FormatId.ONEPASSWORD_1PUX -> OnePassword1PuxAdapter.import1Pux(bytes, label)
            FormatId.BITWARDEN_JSON, FormatId.BITWARDEN_JSON_ENCRYPTED ->
                BitwardenFormatAdapter.importJson(bytes, password, label)

            FormatId.AEGIS_JSON -> OtpFormatAdapters.importAegis(bytes.toString(Charsets.UTF_8), password, label)
            FormatId.STRATUM_BACKUP -> OtpFormatAdapters.importStratum(bytes, password, label)
            FormatId.STEAM_MAFILE -> OtpFormatAdapters.importSteamMaFile(bytes.toString(Charsets.UTF_8), label)
            FormatId.OTP_URI_TXT -> OtpFormatAdapters.importOtpUriText(bytes.toString(Charsets.UTF_8), label)

            FormatId.CHROME_CSV,
            FormatId.VIA_CSV, FormatId.FIREFOX_CSV, FormatId.SAFARI_CSV,
            FormatId.BITWARDEN_CSV,
            FormatId.KEEPASS_CSV,
            FormatId.ONEPASSWORD_CSV,
            FormatId.PROTON_PASS_CSV,
            FormatId.BITWARDEN_AUTH_CSV,
            FormatId.PASSWORD_KEYBOARD_CSV -> CsvFormatAdapter.importCsv(CsvText.decode(bytes), formatOverride ?: format, label)
        }
    }

    fun exportBytes(
        items: List<VaultItem>,
        targetFormat: FormatId,
        password: String? = null
    ): Pair<ByteArray, List<String>> = when (targetFormat) {
        FormatId.BITWARDEN_AUTH_JSON -> BitwardenAuthenticatorAdapter.exportBytes(items)
        FormatId.LASTPASS_CSV, FormatId.NORDPASS_CSV, FormatId.DASHLANE_CSV -> ManagerCsvAdapter.exportCsv(items, targetFormat)
        FormatId.TWO_FAS_JSON, FormatId.TWO_FAS_ENCRYPTED -> TwoFasAdapter.exportBytes(items, targetFormat == FormatId.TWO_FAS_ENCRYPTED, password)
        FormatId.ENTE_AUTH_TXT -> EnteAuthAdapter.exportBytes(items)
        FormatId.MONICA_ZIP, FormatId.MONICA_ZIP_ENCRYPTED ->
            MonicaFormatAdapter.exportBytes(items, targetFormat == FormatId.MONICA_ZIP_ENCRYPTED, password)
        FormatId.CXF_SYSTEM, FormatId.CXF_JSON -> {
            val warnings = mutableListOf<String>()
            val cardCount = items.count { it.type == ItemType.CARD }
            if (cardCount > 0) warnings += "CXF export currently focuses on logins, passkeys, TOTP & notes ($cardCount card(s) omitted)."
            val nonzeroPasskeys = items.count { (it.passkey?.signCount ?: 0L) != 0L }
            if (nonzeroPasskeys > 0) warnings += "Skipped $nonzeroPasskeys passkey(s) with non-zero signCount per CXF spec."
            val cxfText = CxfCredentialCodec.encode(items)
            cxfText.toByteArray(Charsets.UTF_8) to warnings
        }

        FormatId.KEEPASS_KDBX -> {
            require(!password.isNullOrEmpty()) { "Password required for KDBX export" }
            KeePassFormatAdapter.exportKdbx(items, password)
        }

        FormatId.ONEPASSWORD_1PUX -> OnePassword1PuxAdapter.export1Pux(items)
        FormatId.BITWARDEN_JSON -> BitwardenFormatAdapter.exportJson(items, password = null)
        FormatId.BITWARDEN_JSON_ENCRYPTED -> {
            require(!password.isNullOrEmpty()) { "Password required for encrypted Bitwarden JSON" }
            BitwardenFormatAdapter.exportJson(items, password = password)
        }

        FormatId.AEGIS_JSON -> OtpFormatAdapters.exportAegis(items)
        FormatId.OTP_URI_TXT -> OtpFormatAdapters.exportOtpUriText(items)

        FormatId.CHROME_CSV,
        FormatId.VIA_CSV, FormatId.FIREFOX_CSV, FormatId.SAFARI_CSV,
        FormatId.BITWARDEN_CSV,
        FormatId.KEEPASS_CSV,
        FormatId.ONEPASSWORD_CSV,
        FormatId.PROTON_PASS_CSV,
        FormatId.BITWARDEN_AUTH_CSV -> CsvFormatAdapter.exportCsv(items, targetFormat)

        else -> throw UnsupportedOperationException("Export not supported for $targetFormat")
    }

    fun forecastCompatibility(items: List<VaultItem>, target: FormatId, isZh: Boolean): CompatibilityForecast {
        val warnings = mutableListOf<String>()
        var exportable = 0
        var skipped = 0

        val passkeyCount = items.count { it.passkey != null }
        val nonEs256Passkeys = items.count { it.passkey != null && it.passkey.algorithm != PasskeyPrivateKeySupport.ALGORITHM_ES256 }
        val extensionPasskeys = items.count { it.passkey?.blobs != null }
        val cardCount = items.count { it.type == ItemType.CARD }
        val noteCount = items.count { it.type == ItemType.NOTE }
        val totpAttachedOrStandalone = items.count { it.totp != null }

        for (item in items) {
            val supported = when (target) {
                FormatId.BITWARDEN_AUTH_JSON -> BitwardenAuthenticatorAdapter.canExport(item)
                FormatId.MONICA_ZIP_ENCRYPTED -> true
                FormatId.MONICA_ZIP -> item.type != ItemType.PASSKEY
                FormatId.AEGIS_JSON, FormatId.OTP_URI_TXT, FormatId.BITWARDEN_AUTH_CSV -> item.totp != null
                FormatId.TWO_FAS_JSON, FormatId.TWO_FAS_ENCRYPTED -> TwoFasAdapter.canExport(item)
                FormatId.ENTE_AUTH_TXT -> EnteAuthAdapter.canExport(item)
                FormatId.LASTPASS_CSV, FormatId.NORDPASS_CSV, FormatId.DASHLANE_CSV -> ManagerCsvAdapter.canExport(item, target)
                FormatId.CHROME_CSV, FormatId.VIA_CSV, FormatId.FIREFOX_CSV, FormatId.SAFARI_CSV -> item.type == ItemType.LOGIN
                FormatId.CXF_SYSTEM, FormatId.CXF_JSON -> CxfCredentialCodec.hasExportableCredential(item)
                FormatId.BITWARDEN_JSON, FormatId.BITWARDEN_JSON_ENCRYPTED -> {
                    if (item.type == ItemType.PASSKEY && item.username.isBlank() && item.password.isBlank() && item.totp == null) {
                        item.passkey?.algorithm == PasskeyPrivateKeySupport.ALGORITHM_ES256 && item.passkey.blobs == null
                    } else item.type in target.supportedTypes
                }
                FormatId.KEEPASS_KDBX -> true
                FormatId.ONEPASSWORD_1PUX -> item.type != ItemType.PASSKEY || item.username.isNotBlank() || item.password.isNotBlank() || item.totp != null || item.notes.isNotBlank()
                FormatId.BITWARDEN_CSV, FormatId.KEEPASS_CSV, FormatId.ONEPASSWORD_CSV, FormatId.PROTON_PASS_CSV ->
                    item.type in setOf(ItemType.LOGIN, ItemType.TOTP, ItemType.NOTE)
                else -> false
            }
            if (supported) exportable++ else skipped++
        }

        if (target in BrowserCsvAdapter.formats) warnings += BrowserCsvAdapter.exportWarnings(items, target, isZh)
        if (target in ManagerCsvAdapter.formats) warnings += ManagerCsvAdapter.warnings(items, target, isZh)
        if (target.mimeType == "text/csv" && items.any { '\r' in it.password }) warnings += if (isZh)
            "密码含 CR 换行：Bitwarden 等目标软件的 CSV 导入器可能将其改为 LF，导致密码变化。迁移到 Bitwarden 请优先使用 JSON；也可使用 KDBX。"
        else "A password contains CR line breaks. CSV importers such as Bitwarden normalize them to LF and change the password. Prefer Bitwarden JSON or KDBX."
        if (target in setOf(FormatId.CXF_SYSTEM, FormatId.CXF_JSON)) {
            if (items.any { it.totp != null && it.totp.otpType != OtpType.TOTP })
                warnings += if (isZh) "CXF 只写入标准 TOTP；HOTP、Steam 等令牌不会写入" else "CXF only writes standard TOTP; HOTP, Steam and other tokens are omitted"
            if (items.any { (it.passkey?.signCount ?: 0) != 0L })
                warnings += if (isZh) "CXF 不写入签名计数非零的通行密钥" else "CXF omits passkeys with a non-zero signature counter"
        }
        if (target == FormatId.MONICA_ZIP || target == FormatId.MONICA_ZIP_ENCRYPTED) {
            warnings += MonicaFormatAdapter.exportWarnings(items, target == FormatId.MONICA_ZIP_ENCRYPTED)
        } else if (items.any { it.monicaSource != null }) {
            warnings += if (isZh) "Monica 专有元数据和记录关联仅在转换回 Monica 备份时保留；其他格式保留可映射的凭证字段"
            else "Monica-specific metadata and record links are retained only when exporting back to Monica; other formats preserve mapped credential fields"
        }
        if (target != FormatId.MONICA_ZIP && !target.supportsInlinePasskey && passkeyCount > 0) {
            warnings += if (isZh) {
                "${target.displayNameZh} 不支持通行密钥（Passkey），将跳过 $passkeyCount 条通行密钥"
            } else {
                "${target.displayNameEn} does not support Passkeys ($passkeyCount will be skipped)"
            }
        }
        if (target in setOf(FormatId.BITWARDEN_JSON, FormatId.BITWARDEN_JSON_ENCRYPTED)) {
            if (nonEs256Passkeys > 0) {
                warnings += if (isZh) {
                    "Bitwarden 仅支持 ES256 通行密钥，将跳过 $nonEs256Passkeys 条非 ES256 密钥"
                } else {
                    "Bitwarden only supports ES256 Passkeys ($nonEs256Passkeys skipped)"
                }
            }
            if (extensionPasskeys > 0) {
                warnings += if (isZh) {
                    "Bitwarden 不支持 FIDO2 PRF/Blob 扩展，将跳过 $extensionPasskeys 条含扩展通行密钥"
                } else {
                    "Bitwarden omits Passkeys with FIDO2 PRF/blob extensions ($extensionPasskeys skipped)"
                }
            }
        }
        if (target == FormatId.KEEPASS_KDBX && extensionPasskeys > 0) {
            warnings += if (isZh) {
                "KDBX 不保存 FIDO2 PRF/Blob 扩展，$extensionPasskeys 条通行密钥将仅保留基础密钥"
            } else {
                "KDBX exports Passkeys without FIDO2 PRF/blob extensions ($extensionPasskeys affected)"
            }
        }
        if (!target.supportsInlineTotp && totpAttachedOrStandalone > 0) {
            warnings += if (isZh) {
                "${target.displayNameZh} 不支持 TOTP 动态令牌，将忽略 $totpAttachedOrStandalone 条令牌"
            } else {
                "${target.displayNameEn} does not store TOTP codes ($totpAttachedOrStandalone omitted)"
            }
        }
        if (ItemType.CARD !in target.supportedTypes && cardCount > 0) {
            warnings += if (isZh) {
                "目标格式不支持银行卡，将跳过 $cardCount 张银行卡"
            } else {
                "Target format does not store payment cards ($cardCount skipped)"
            }
        }
        if (ItemType.NOTE !in target.supportedTypes && noteCount > 0) {
            warnings += if (isZh) {
                "目标格式不支持独立安全笔记，将跳过 $noteCount 条笔记"
            } else {
                "Target format does not store standalone notes ($noteCount skipped)"
            }
        }
        if (!target.supportsFolders && items.any { it.folder.isNotBlank() }) {
            warnings += if (isZh) {
                "目标格式不含文件夹层级，原分组结构将被展平"
            } else {
                "Target format does not preserve folder hierarchy"
            }
        }

        return CompatibilityForecast(
            targetFormat = target,
            exportableCount = exportable,
            skippedCount = skipped,
            warnings = warnings
        )
    }

    fun suggestedFileName(format: FormatId): String {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(java.util.Date())
        return "rosettapass-$stamp.${format.defaultExtension}"
    }
}
