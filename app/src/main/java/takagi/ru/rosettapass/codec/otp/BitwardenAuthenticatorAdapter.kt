package takagi.ru.rosettapass.codec.otp

import kotlinx.serialization.json.*
import takagi.ru.rosettapass.codec.bitwarden.BitwardenFormatAdapter
import takagi.ru.rosettapass.codec.keepass.KeePassTotpCodec
import takagi.ru.rosettapass.model.*

/** Native Android Authenticator JSON is a subset of the password-manager JSON schema. */
object BitwardenAuthenticatorAdapter {
    fun canExport(item: VaultItem) = item.totp?.otpType in setOf(OtpType.TOTP, OtpType.STEAM)

    fun importBytes(bytes: ByteArray, label: String): VaultBundle {
        val bundle = BitwardenFormatAdapter.importJson(bytes, null, label)
        val selected = bundle.items.filter(::canExport)
        return bundle.copy(sourceFormat = FormatId.BITWARDEN_AUTH_JSON,
            accounting = bundle.accounting.copy(imported = selected.size, skipped = bundle.accounting.skipped + bundle.items.size - selected.size),
            items = selected.map { it.copy(type = ItemType.TOTP, password = "", urls = emptyList(), passkey = null, card = null) },
            warnings = bundle.warnings + if (selected.size < bundle.items.size)
                listOf("Bitwarden Authenticator: non-TOTP/Steam records skipped") else emptyList())
    }

    fun exportBytes(items: List<VaultItem>): Pair<ByteArray, List<String>> {
        val selected = items.filter(::canExport)
        val root = buildJsonObject {
            put("encrypted", false)
            putJsonArray("items") {
                selected.forEach { item ->
                    val otp = item.totp!!
                    addJsonObject {
                        put("id", item.id); put("name", otp.issuer.ifEmpty { item.title }); put("type", 1)
                        put("favorite", item.favorite); put("folderId", JsonNull); put("organizationId", JsonNull)
                        put("collectionIds", JsonNull); put("notes", JsonNull)
                        putJsonObject("login") {
                            put("totp", if (otp.otpType == OtpType.STEAM) "steam://${otp.secret}"
                                else KeePassTotpCodec.buildOtpAuthUri(otp, item.title))
                        }
                    }
                }
            }
        }
        return root.toString().toByteArray() to buildList {
            if (selected.size != items.size) add("Bitwarden Authenticator only stores TOTP and Steam tokens")
            if (selected.any { it.notes.isNotEmpty() || it.folder.isNotEmpty() || it.customFields.isNotEmpty() })
                add("Bitwarden Authenticator does not restore notes, folders or custom fields")
        }
    }
}
