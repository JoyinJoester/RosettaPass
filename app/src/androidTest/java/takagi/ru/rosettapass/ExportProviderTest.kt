package takagi.ru.rosettapass

import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.state.ShareExportCache
import java.io.FileNotFoundException

class ExportProviderTest {
    @Test fun expiredAndClearedSharesCannotBeOpenedAndLiveSharesAreReadOnly() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cache = ShareExportCache(context.cacheDir)
        val file = cache.create("provider-test.txt", "synthetic export".toByteArray())
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        try {
            assertEquals("synthetic export", context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() })
            assertThrows(FileNotFoundException::class.java) { context.contentResolver.openOutputStream(uri, "w")?.close() }
            assertTrue(file.setLastModified(System.currentTimeMillis() - ShareExportCache.TTL_MILLIS - 1000))
            // Do not prune: the provider must deny a retained expired file by itself.
            assertTrue(file.exists())
            assertThrows(FileNotFoundException::class.java) { context.contentResolver.openInputStream(uri)?.close() }
            assertTrue(file.setLastModified(System.currentTimeMillis()))
            assertTrue(file.delete())
            assertThrows(FileNotFoundException::class.java) { context.contentResolver.openInputStream(uri)?.close() }
        } finally { file.delete() }
    }
}
