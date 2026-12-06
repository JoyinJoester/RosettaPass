package takagi.ru.rosettapass.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import takagi.ru.rosettapass.codec.passkey.PasskeyBlobs
import java.util.UUID

enum class ItemType {
    LOGIN,
    PASSKEY,
    TOTP,
    NOTE,
    CARD
}

enum class OtpType {
    TOTP,
    HOTP,
    STEAM,
    YANDEX,
    MOTP
}

data class OtpCredential(
    val secret: String,
    val issuer: String = "",
    val accountName: String = "",
    val period: Int = 30,
    val digits: Int = 6,
    val algorithm: String = "SHA1",
    val otpType: OtpType = OtpType.TOTP,
    val counter: Long = 0L,
    val pin: String = ""
) {
    override fun toString() = "OtpCredential(issuer=$issuer, type=$otpType, <redacted>)"
}

data class PasskeyCredential(
    val credentialId: String,
    val rpId: String,
    val rpName: String = rpId,
    val username: String = "",
    val userDisplayName: String = username,
    val userHandle: String = "",
    /** Base64URL or standard Base64 PKCS#8 private key bytes */
    val privateKeyPkcs8Base64Url: String,
    /** COSE algorithm (-7 = ES256, -257 = RS256, -37 = PS256, -8 = EdDSA) */
    val algorithm: Int = -7,
    /** Standard Base64 COSE public key */
    val cosePublicKey: String = "",
    val signCount: Long = 0L,
    val backupEligible: Boolean? = true,
    val backupState: Boolean? = true,
    val discoverable: Boolean = true,
    val blobs: PasskeyBlobs? = null
) {
    override fun toString() = "PasskeyCredential(rpId=$rpId, alg=$algorithm, <redacted>)"
}

data class CardCredential(
    val cardholderName: String = "",
    val brand: String = "",
    val number: String = "",
    val expMonth: String = "",
    val expYear: String = "",
    val code: String = ""
) {
    override fun toString() = "CardCredential(brand=$brand, <redacted>)"
}

data class CustomField(
    val name: String,
    val value: String,
    val isHidden: Boolean = false
) {
    override fun toString() = "CustomField(name=$name, <redacted>)"
}

data class VaultItem(
    val id: String = UUID.randomUUID().toString(),
    val type: ItemType,
    val title: String,
    val folder: String = "",
    val favorite: Boolean = false,
    val urls: List<String> = emptyList(),
    val username: String = "",
    val password: String = "",
    val totp: OtpCredential? = null,
    val passkey: PasskeyCredential? = null,
    val card: CardCredential? = null,
    val notes: String = "",
    val customFields: List<CustomField> = emptyList(),
    val androidApps: JsonArray = JsonArray(emptyList()),
    val createdAt: Long = System.currentTimeMillis(),
    val modifiedAt: Long = createdAt,
    val monicaSource: MonicaSourceRecord? = null
) {
    override fun toString() = "VaultItem(id=$id, type=$type, title=$title)"
}

/** Keeps native per-item extensions when converting back to a Monica backup. */
data class MonicaSourceRecord(val kind: String, val record: JsonObject, val batchId: String) {
    override fun toString() = "MonicaSourceRecord(kind=$kind, <redacted>)"
}

data class VaultBundle(
    val sourceLabel: String,
    val sourceFormat: FormatId,
    val items: List<VaultItem>,
    val warnings: List<String> = emptyList()
) {
    val loginCount get() = items.count { it.type == ItemType.LOGIN }
    val passkeyCount get() = items.count { it.type == ItemType.PASSKEY || it.passkey != null }
    val totpCount get() = items.count { it.type == ItemType.TOTP || it.totp != null }
    val noteCount get() = items.count { it.type == ItemType.NOTE }
    val cardCount get() = items.count { it.type == ItemType.CARD }
}

enum class FormatCategory {
    CXF,
    ENCRYPTED_VAULT,
    STANDARD_FILE
}

enum class FormatId(
    val displayNameEn: String,
    val displayNameZh: String,
    val shortBadge: String,
    val defaultExtension: String,
    val mimeType: String,
    val category: FormatCategory,
    val canImport: Boolean,
    val canExport: Boolean,
    val requiresPasswordOnExport: Boolean,
    val supportedTypes: Set<ItemType>,
    val supportsInlineTotp: Boolean,
    val supportsInlinePasskey: Boolean,
    val supportsFolders: Boolean,
    val notesEn: String,
    val notesZh: String
) {
    MONICA_ZIP_ENCRYPTED(
        "Monica Encrypted Backup", "Monica 加密备份", "MONICA ENC", "enc.zip",
        "application/octet-stream", FormatCategory.ENCRYPTED_VAULT, true, true, true,
        setOf(ItemType.LOGIN, ItemType.PASSKEY, ItemType.TOTP, ItemType.NOTE, ItemType.CARD),
        true, true, true,
        "Reads Monica V1/V2 encrypted ZIP; writes compatible V1. Credentials only; attachments, settings and history are excluded.",
        "读取 Monica V1/V2 加密 ZIP，导出兼容 V1 备份。支持凭证转换，不包含附件、设置和历史记录。"
    ),
    MONICA_ZIP(
        "Monica ZIP Backup", "Monica ZIP 备份", "MONICA ZIP", "zip",
        "application/zip", FormatCategory.STANDARD_FILE, true, true, false,
        setOf(ItemType.LOGIN, ItemType.PASSKEY, ItemType.TOTP, ItemType.NOTE, ItemType.CARD),
        true, false, true,
        "Monica native file/cloud backup. Passkey private keys require encrypted ZIP export.",
        "Monica 原生文件/云备份；导出通行密钥私钥时请选择 Monica 加密备份。"
    ),
    MONICA_JSON(
        "Monica Backup JSON", "Monica 备份 JSON", "MONICA JSON", "json",
        "application/json", FormatCategory.STANDARD_FILE, true, false, false,
        setOf(ItemType.LOGIN, ItemType.PASSKEY, ItemType.TOTP, ItemType.NOTE, ItemType.CARD),
        true, true, true,
        "Imports individual JSON records extracted from Monica backups. Export back using Monica ZIP.",
        "导入从 Monica 备份中提取的 JSON 记录；转换回 Monica 请使用 ZIP 备份。"
    ),
    MONICA_CSV(
        "Monica Legacy CSV", "Monica 旧版 CSV", "MONICA CSV", "csv",
        "text/csv", FormatCategory.STANDARD_FILE, true, false, false,
        setOf(ItemType.LOGIN, ItemType.TOTP, ItemType.NOTE, ItemType.CARD),
        true, false, true,
        "Imports legacy typed CSV and Monica password CSV with custom fields. Export back using Monica ZIP.",
        "导入旧版分类 CSV 及含自定义字段的 Monica 密码 CSV；转换回 Monica 请使用 ZIP 备份。"
    ),
    CXF_SYSTEM(
        displayNameEn = "Android CXF Transfer",
        displayNameZh = "CXF 系统直传",
        shortBadge = "CXF",
        defaultExtension = "cxf.json",
        mimeType = "application/json",
        category = FormatCategory.CXF,
        canImport = true,
        canExport = true,
        requiresPasswordOnExport = false,
        supportedTypes = setOf(ItemType.LOGIN, ItemType.PASSKEY, ItemType.TOTP, ItemType.NOTE),
        supportsInlineTotp = true,
        supportsInlinePasskey = true,
        supportsFolders = false,
        notesEn = "Direct app-to-app transfer via Android Credential Exchange Protocol (CXF 1.0).",
        notesZh = "通过 Android 系统凭证交换协议 (CXF 1.0) 直接在密码管理器之间免文件传输。"
    ),
    CXF_JSON(
        displayNameEn = "CXF 1.0 JSON File",
        displayNameZh = "CXF 1.0 JSON 文件",
        shortBadge = "CXF JSON",
        defaultExtension = "cxf.json",
        mimeType = "application/json",
        category = FormatCategory.STANDARD_FILE,
        canImport = true,
        canExport = true,
        requiresPasswordOnExport = false,
        supportedTypes = setOf(ItemType.LOGIN, ItemType.PASSKEY, ItemType.TOTP, ItemType.NOTE),
        supportsInlineTotp = true,
        supportsInlinePasskey = true,
        supportsFolders = false,
        notesEn = "FIDO Alliance Credential Exchange Format 1.0 portable JSON file.",
        notesZh = "FIDO 联盟标准 CXF 1.0 通用明文凭证交换文件。"
    ),
    KEEPASS_KDBX(
        displayNameEn = "KeePass KDBX4",
        displayNameZh = "KeePass KDBX4 数据库",
        shortBadge = "KDBX",
        defaultExtension = "kdbx",
        mimeType = "application/octet-stream",
        category = FormatCategory.ENCRYPTED_VAULT,
        canImport = true,
        canExport = true,
        requiresPasswordOnExport = true,
        supportedTypes = setOf(ItemType.LOGIN, ItemType.PASSKEY, ItemType.TOTP, ItemType.NOTE, ItemType.CARD),
        supportsInlineTotp = true,
        supportsInlinePasskey = true,
        supportsFolders = true,
        notesEn = "Password-encrypted KeePass 4 database with KeePassDX/XC Passkeys, TOTP & folder tree.",
        notesZh = "标准 KDBX4 加密库，完整兼容 KeePassDX / KeePassXC 通行密钥、TOTP 与分组目录。"
    ),
    BITWARDEN_JSON_ENCRYPTED(
        displayNameEn = "Bitwarden Encrypted JSON",
        displayNameZh = "Bitwarden 加密 JSON",
        shortBadge = "BW ENC",
        defaultExtension = "json",
        mimeType = "application/json",
        category = FormatCategory.ENCRYPTED_VAULT,
        canImport = true,
        canExport = true,
        requiresPasswordOnExport = true,
        supportedTypes = setOf(ItemType.LOGIN, ItemType.PASSKEY, ItemType.TOTP, ItemType.NOTE, ItemType.CARD),
        supportsInlineTotp = true,
        supportsInlinePasskey = true,
        supportsFolders = true,
        notesEn = "Password-protected Bitwarden JSON (PBKDF2-SHA256 + AES-256-CBC-HMAC). ES256 Passkeys supported.",
        notesZh = "密码保护的 Bitwarden 加密 JSON，兼容 Bitwarden / Vaultwarden 官方导入（支持 ES256 通行密钥）。"
    ),
    BITWARDEN_JSON(
        displayNameEn = "Bitwarden Plaintext JSON",
        displayNameZh = "Bitwarden 明文 JSON",
        shortBadge = "BW JSON",
        defaultExtension = "json",
        mimeType = "application/json",
        category = FormatCategory.STANDARD_FILE,
        canImport = true,
        canExport = true,
        requiresPasswordOnExport = false,
        supportedTypes = setOf(ItemType.LOGIN, ItemType.PASSKEY, ItemType.TOTP, ItemType.NOTE, ItemType.CARD),
        supportsInlineTotp = true,
        supportsInlinePasskey = true,
        supportsFolders = true,
        notesEn = "Standard unencrypted Bitwarden export JSON with folders, custom fields, TOTP & ES256 Passkeys.",
        notesZh = "标准 Bitwarden 明文 JSON，保留文件夹、自定义字段、TOTP 及 ES256 通行密钥。"
    ),
    ONEPASSWORD_1PUX(
        displayNameEn = "1Password (.1pux)",
        displayNameZh = "1Password (.1pux)",
        shortBadge = "1PUX",
        defaultExtension = "1pux",
        mimeType = "application/zip",
        category = FormatCategory.STANDARD_FILE,
        canImport = true,
        canExport = true,
        requiresPasswordOnExport = false,
        supportedTypes = setOf(ItemType.LOGIN, ItemType.TOTP, ItemType.NOTE, ItemType.CARD),
        supportsInlineTotp = true,
        supportsInlinePasskey = false,
        supportsFolders = true,
        notesEn = "Official 1Password v3 unencrypted export (.1pux ZIP) with vaults, logins, TOTP, cards, notes & custom fields.",
        notesZh = "1Password 官方 v3 导出格式（.1pux），保留保管库分组、密码、TOTP、银行卡、安全笔记与自定义字段。"
    ),
    CHROME_CSV(
        displayNameEn = "Chrome / Edge CSV",
        displayNameZh = "Chrome / Edge 浏览器 CSV",
        shortBadge = "Chrome",
        defaultExtension = "csv",
        mimeType = "text/csv",
        category = FormatCategory.STANDARD_FILE,
        canImport = true,
        canExport = true,
        requiresPasswordOnExport = false,
        supportedTypes = setOf(ItemType.LOGIN),
        supportsInlineTotp = false,
        supportsInlinePasskey = false,
        supportsFolders = false,
        notesEn = "Password CSV for Chrome, Edge, Brave, Opera / Opera GX and Vivaldi (name, url, username, password, note). Export from the browser's password manager. Firefox and Safari also have dedicated formats below.",
        notesZh = "Chrome、Edge、Brave、Opera / Opera GX、Vivaldi 的密码 CSV（name、url、username、password、note）。请在浏览器密码管理器中导出。Firefox 与 Safari 另有专用格式。"
    ),
    VIA_CSV(
        displayNameEn = "Via Browser Password CSV",
        displayNameZh = "Via 浏览器密码 CSV",
        shortBadge = "Via", defaultExtension = "csv", mimeType = "text/csv",
        category = FormatCategory.STANDARD_FILE, canImport = true, canExport = true,
        requiresPasswordOnExport = false, supportedTypes = setOf(ItemType.LOGIN),
        supportsInlineTotp = false, supportsInlinePasskey = false, supportsFolders = false,
        notesEn = "Via: Password manager → Export passwords. Via 7.5.0 uses name, url, username, password, note, the same columns as Chrome. Keeps login notes. Choose the password CSV, not a full browser backup.",
        notesZh = "Via：密码管理器 → 导出密码。已核对 Via 7.5.0：name、url、username、password、note，与 Chrome 同表头，保留备注。请选择账号密码 CSV，而非浏览器完整备份。"
    ),
    FIREFOX_CSV(
        displayNameEn = "Firefox Password CSV",
        displayNameZh = "Firefox 火狐密码 CSV",
        shortBadge = "Firefox", defaultExtension = "csv", mimeType = "text/csv",
        category = FormatCategory.STANDARD_FILE, canImport = true, canExport = true,
        requiresPasswordOnExport = false, supportedTypes = setOf(ItemType.LOGIN),
        supportsInlineTotp = false, supportsInlinePasskey = false, supportsFolders = false,
        notesEn = "Desktop Firefox / Firefox-based browsers: Passwords (about:logins) → menu → Export passwords. Retains HTTP realm, form URL, GUID and timestamps. Firefox CSV does not store notes or TOTP.",
        notesZh = "桌面 Firefox / 火狐衍生浏览器：密码（about:logins）→ 菜单 → 导出密码。保留 HTTP 认证域、表单网址、GUID 和时间信息；此格式不保存备注和 TOTP。"
    ),
    SAFARI_CSV(
        displayNameEn = "Safari / Apple Passwords CSV",
        displayNameZh = "Safari / Apple 密码 CSV",
        shortBadge = "Safari", defaultExtension = "csv", mimeType = "text/csv",
        category = FormatCategory.STANDARD_FILE, canImport = true, canExport = true,
        requiresPasswordOnExport = false, supportedTypes = setOf(ItemType.LOGIN),
        supportsInlineTotp = true, supportsInlinePasskey = false, supportsFolders = false,
        notesEn = "Safari / Apple Passwords CSV: Title, URL, Username, Password, Notes, OTPAuth. Retains verification codes when the source includes OTPAuth. Choose Export Passwords; Passkeys are not included in CSV.",
        notesZh = "Safari / Apple 密码应用 CSV：Title、URL、Username、Password、Notes、OTPAuth。源文件包含 OTPAuth 时保留验证码；请选择“导出密码”，CSV 不包含通行密钥。"
    ),
    BITWARDEN_CSV(
        displayNameEn = "Bitwarden CSV",
        displayNameZh = "Bitwarden CSV",
        shortBadge = "BW CSV",
        defaultExtension = "csv",
        mimeType = "text/csv",
        category = FormatCategory.STANDARD_FILE,
        canImport = true,
        canExport = true,
        requiresPasswordOnExport = false,
        supportedTypes = setOf(ItemType.LOGIN, ItemType.TOTP, ItemType.NOTE),
        supportsInlineTotp = true,
        supportsInlinePasskey = false,
        supportsFolders = true,
        notesEn = "Bitwarden tabular CSV with folder, favorite, login_uri, login_totp & secure notes.",
        notesZh = "Bitwarden 表格 CSV，支持文件夹、登录密码、TOTP 与安全笔记。"
    ),
    KEEPASS_CSV(
        displayNameEn = "KeePass CSV",
        displayNameZh = "KeePass CSV",
        shortBadge = "KP CSV",
        defaultExtension = "csv",
        mimeType = "text/csv",
        category = FormatCategory.STANDARD_FILE,
        canImport = true,
        canExport = true,
        requiresPasswordOnExport = false,
        supportedTypes = setOf(ItemType.LOGIN, ItemType.TOTP, ItemType.NOTE),
        supportsInlineTotp = true,
        supportsInlinePasskey = false,
        supportsFolders = true,
        notesEn = "KeePassXC / KeePass 2.x CSV (Group, Title, Username, Password, URL, Notes, TOTP).",
        notesZh = "KeePassXC / KeePass 通用 CSV（含分组、TOTP 与备注）。"
    ),
    ONEPASSWORD_CSV(
        displayNameEn = "1Password CSV",
        displayNameZh = "1Password CSV",
        shortBadge = "1Pass",
        defaultExtension = "csv",
        mimeType = "text/csv",
        category = FormatCategory.STANDARD_FILE,
        canImport = true,
        canExport = true,
        requiresPasswordOnExport = false,
        supportedTypes = setOf(ItemType.LOGIN, ItemType.TOTP, ItemType.NOTE),
        supportsInlineTotp = true,
        supportsInlinePasskey = false,
        supportsFolders = false,
        notesEn = "1Password import/export CSV (Title, Website, Username, Password, OTPAuth, Notes).",
        notesZh = "1Password 兼容 CSV 格式（包含 OTPAuth 令牌列）。"
    ),
    PROTON_PASS_CSV(
        displayNameEn = "Proton Pass CSV",
        displayNameZh = "Proton Pass CSV",
        shortBadge = "Proton",
        defaultExtension = "csv",
        mimeType = "text/csv",
        category = FormatCategory.STANDARD_FILE,
        canImport = true,
        canExport = true,
        requiresPasswordOnExport = false,
        supportedTypes = setOf(ItemType.LOGIN, ItemType.TOTP, ItemType.NOTE),
        supportsInlineTotp = true,
        supportsInlinePasskey = false,
        supportsFolders = false,
        notesEn = "Proton Pass CSV format (name, url, username, password, note, totp).",
        notesZh = "Proton Pass 兼容 CSV 格式（含 TOTP 令牌列）。"
    ),
    BITWARDEN_AUTH_CSV(
        displayNameEn = "Bitwarden Authenticator CSV",
        displayNameZh = "Bitwarden 验证器 CSV",
        shortBadge = "BW Auth",
        defaultExtension = "csv",
        mimeType = "text/csv",
        category = FormatCategory.STANDARD_FILE,
        canImport = true,
        canExport = true,
        requiresPasswordOnExport = false,
        supportedTypes = setOf(ItemType.TOTP),
        supportsInlineTotp = true,
        supportsInlinePasskey = false,
        supportsFolders = true,
        notesEn = "Bitwarden Authenticator 2FA export CSV.",
        notesZh = "Bitwarden Authenticator 验证器专用 CSV。"
    ),
    AEGIS_JSON(
        displayNameEn = "Aegis Authenticator JSON",
        displayNameZh = "Aegis 验证器 JSON",
        shortBadge = "Aegis",
        defaultExtension = "json",
        mimeType = "application/json",
        category = FormatCategory.STANDARD_FILE,
        canImport = true,
        canExport = true,
        requiresPasswordOnExport = false,
        supportedTypes = setOf(ItemType.TOTP),
        supportsInlineTotp = true,
        supportsInlinePasskey = false,
        supportsFolders = true,
        notesEn = "Import plaintext or password-encrypted Aegis backups; export standard Aegis JSON.",
        notesZh = "支持导入明文或加密的 Aegis 备份；支持导出标准 Aegis JSON。"
    ),
    OTP_URI_TXT(
        displayNameEn = "OTP URI List (.txt)",
        displayNameZh = "OTP URI 文本列表 (.txt)",
        shortBadge = "OTP TXT",
        defaultExtension = "txt",
        mimeType = "text/plain",
        category = FormatCategory.STANDARD_FILE,
        canImport = true,
        canExport = true,
        requiresPasswordOnExport = false,
        supportedTypes = setOf(ItemType.TOTP),
        supportsInlineTotp = true,
        supportsInlinePasskey = false,
        supportsFolders = false,
        notesEn = "One otpauth:// URI per line; also imports Google Authenticator otpauth-migration:// links (include every part). Use Import authenticator QR codes on the home screen to scan or choose images. Exports standard OTP links, compatible with 2FAS, FreeOTP, Ente Auth and Stratum.",
        notesZh = "每行一条 otpauth:// 链接，也支持 Google 谷歌验证器的 otpauth-migration:// 迁移链接（需收齐全部分片）。首页“导入验证器二维码”可扫码或选择图片。导出为标准 OTP 链接，兼容 2FAS、FreeOTP、Ente Auth、Stratum。"
    ),
    STRATUM_BACKUP(
        displayNameEn = "Stratum / Authenticator Pro",
        displayNameZh = "Stratum / Auth Pro 备份",
        shortBadge = "Stratum",
        defaultExtension = "stratum",
        mimeType = "application/octet-stream",
        category = FormatCategory.STANDARD_FILE,
        canImport = true,
        canExport = false,
        requiresPasswordOnExport = false,
        supportedTypes = setOf(ItemType.TOTP),
        supportsInlineTotp = true,
        supportsInlinePasskey = false,
        supportsFolders = false,
        notesEn = "Import plaintext JSON, password-encrypted .stratum, TXT or HTML backups.",
        notesZh = "支持导入明文 JSON、密码加密 .stratum、TXT 或 HTML 备份。"
    ),
    STEAM_MAFILE(
        displayNameEn = "Steam Guard (.maFile)",
        displayNameZh = "Steam 令牌 (.maFile)",
        shortBadge = "Steam",
        defaultExtension = "maFile",
        mimeType = "application/json",
        category = FormatCategory.STANDARD_FILE,
        canImport = true,
        canExport = false,
        requiresPasswordOnExport = false,
        supportedTypes = setOf(ItemType.TOTP),
        supportsInlineTotp = true,
        supportsInlinePasskey = false,
        supportsFolders = false,
        notesEn = "Import Steam Desktop Authenticator / SDA .maFile tokens.",
        notesZh = "导入 Steam Desktop Authenticator (.maFile) 令牌文件。"
    ),
    PASSWORD_KEYBOARD_CSV(
        displayNameEn = "SecretInput / Password Keyboard CSV",
        displayNameZh = "密码键盘 CSV",
        shortBadge = "KeyCSV",
        defaultExtension = "csv",
        mimeType = "text/csv",
        category = FormatCategory.STANDARD_FILE,
        canImport = true,
        canExport = false,
        requiresPasswordOnExport = false,
        supportedTypes = setOf(ItemType.LOGIN, ItemType.NOTE, ItemType.CARD),
        supportsInlineTotp = false,
        supportsInlinePasskey = false,
        supportsFolders = false,
        notesEn = "Import SecretInput / Password Keyboard password, note & card CSV exports.",
        notesZh = "导入密码键盘（SecretInput）导出的密码、笔记或银行卡 CSV。"
    );

    fun displayName(isZh: Boolean): String = if (isZh) displayNameZh else displayNameEn
    fun notes(isZh: Boolean): String = if (isZh) notesZh else notesEn
}

data class CompatibilityForecast(
    val targetFormat: FormatId,
    val exportableCount: Int,
    val skippedCount: Int,
    val warnings: List<String>
)
