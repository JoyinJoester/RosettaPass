package takagi.ru.rosettapass.state

import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileNotFoundException

/** Enforce expiry even when a recipient still holds a URI grant and the app has not reopened. */
class ExpiringExportProvider : FileProvider() {
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read-only export")
        val parts = uri.pathSegments
        if (parts.size != 2 || parts[0] != "exports") throw FileNotFoundException("Invalid export URI")
        val app = requireNotNull(context)
        try { ShareExportCache(app.cacheDir).requireReadable(File(File(app.cacheDir, "exports"), parts[1])) }
        catch (_: IllegalArgumentException) { throw FileNotFoundException("Share expired or cleared") }
        return super.openFile(uri, mode) ?: throw FileNotFoundException("Export unavailable")
    }
}
