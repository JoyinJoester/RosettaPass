package takagi.ru.rosettapass.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import takagi.ru.rosettapass.ui.icons.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.model.ItemType

fun FormatId.icon(): ImageVector = when (this) {
    FormatId.MONICA_ZIP -> Icons.Rounded.Inventory2
    FormatId.MONICA_ZIP_ENCRYPTED -> Icons.Rounded.EnhancedEncryption
    FormatId.MONICA_JSON -> Icons.Rounded.DataObject
    FormatId.MONICA_CSV -> Icons.Rounded.TableRows
    FormatId.CXF_SYSTEM -> Icons.Rounded.SwapHoriz
    FormatId.CXF_JSON -> Icons.Rounded.DataObject
    FormatId.KEEPASS_KDBX -> Icons.Rounded.Key
    FormatId.BITWARDEN_JSON_ENCRYPTED -> Icons.Rounded.EnhancedEncryption
    FormatId.BITWARDEN_JSON -> Icons.Rounded.Shield
    FormatId.CHROME_CSV -> Icons.Rounded.Public
    FormatId.VIA_CSV, FormatId.FIREFOX_CSV, FormatId.SAFARI_CSV -> Icons.Rounded.Public
    FormatId.BITWARDEN_CSV -> Icons.Rounded.TableChart
    FormatId.KEEPASS_CSV -> Icons.Rounded.TableRows
    FormatId.ONEPASSWORD_1PUX -> Icons.Rounded.Inventory2
    FormatId.ONEPASSWORD_CSV -> Icons.Rounded.LooksOne
    FormatId.PROTON_PASS_CSV -> Icons.Rounded.VerifiedUser
    FormatId.PROTON_PASS_JSON -> Icons.Rounded.Inventory2
    FormatId.LASTPASS_CSV, FormatId.NORDPASS_CSV, FormatId.DASHLANE_CSV -> Icons.Rounded.TableRows
    FormatId.DASHLANE_ZIP -> Icons.Rounded.Inventory2
    FormatId.TWO_FAS_JSON, FormatId.ENTE_AUTH_TXT -> Icons.Rounded.Timer
    FormatId.TWO_FAS_ENCRYPTED, FormatId.ENTE_AUTH_ENCRYPTED -> Icons.Rounded.EnhancedEncryption
    FormatId.BITWARDEN_AUTH_CSV, FormatId.BITWARDEN_AUTH_JSON -> Icons.Rounded.Timer
    FormatId.AEGIS_JSON -> Icons.Rounded.Security
    FormatId.OTP_URI_TXT -> Icons.Rounded.QrCode2
    FormatId.STRATUM_BACKUP -> Icons.Rounded.Layers
    FormatId.STEAM_MAFILE -> Icons.Rounded.SportsEsports
    FormatId.PASSWORD_KEYBOARD_CSV -> Icons.Rounded.Keyboard
}

fun ItemType.icon(): ImageVector = when (this) {
    ItemType.LOGIN -> Icons.Rounded.Password
    ItemType.PASSKEY -> Icons.Rounded.Fingerprint
    ItemType.TOTP -> Icons.Rounded.Timer
    ItemType.NOTE -> Icons.Rounded.Description
    ItemType.CARD -> Icons.Rounded.CreditCard
    else -> Icons.Rounded.Description
}
