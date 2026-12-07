package takagi.ru.rosettapass

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.codec.csv.*
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.state.*
import java.io.File

class WorkbenchDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)
    private fun idle(vm: ConverterViewModel) {
        val deadline = SystemClock.elapsedRealtime() + 30000
        while(vm.ui.value.isBusy && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(20)
        assertFalse("Operation did not finish", vm.ui.value.isBusy)
    }
    @Test fun clearSessionAlsoDisposesOtherActivityPendingData() {
        val first = ConverterViewModel(); val second = ConverterViewModel()
        val store = ViewModelStore().apply { put("first", first); put("second", second) }
        val file = File(context.cacheDir, "cross-activity-mapping.csv")
        try {
            file.writeText("title,password\nSynthetic, secret \n")
            main { second.handleCustomCsv(context, Uri.fromFile(file)) }; idle(second)
            val pending = requireNotNull(second.ui.value.pendingCsv).bytes
            assertTrue(pending.any { it != 0.toByte() })
            main {
                StagingRepository.activeTransfers++
                try { assertFalse(first.wipeAll(context, "cleared")) }
                finally { StagingRepository.activeTransfers-- }
                assertNotNull(second.ui.value.pendingCsv)
                assertTrue(first.wipeAll(context, "cleared"))
            }
            assertNull(second.ui.value.pendingCsv)
            assertTrue("Pending bytes in the other Activity were wiped", pending.all { it == 0.toByte() })
            assertTrue(StagingRepository.state.value.items.isEmpty())
        } finally { file.delete(); main { store.clear(); StagingRepository.clear() } }
    }
    @Test fun changedReviewCannotExportAndLossyOutputKeepsDirtyState() {
        val vm = ConverterViewModel(); val store = ViewModelStore().apply { put("vm", vm) }
        val original = VaultItem(type = ItemType.LOGIN, title = "Synthetic", password = " old ",
            customFields = listOf(CustomField("synthetic-extra", "retained only in source", true)))
        try {
            main {
                StagingRepository.replaceWith(VaultBundle("fixture", FormatId.BITWARDEN_JSON, listOf(original)))
                vm.setTargetFormat(FormatId.BITWARDEN_JSON); vm.beginFileExport(false)
            }; idle(vm)
            main { StagingRepository.edit(original.copy(password = " changed ")); vm.confirmExportReview() }; idle(vm)
            assertNull("A stale approval cannot produce an export", vm.ui.value.pendingSavePayload)
            main { vm.setTargetFormat(FormatId.CHROME_CSV); vm.beginFileExport(false) }; idle(vm)
            main { vm.confirmExportReview() }; idle(vm)
            val payload = requireNotNull(vm.ui.value.pendingSavePayload)
            assertTrue("Lossy output does not claim to save source data", payload.sourceItems.isEmpty())
            main { StagingRepository.markSaved(payload.sourceItems) }
            assertTrue(StagingRepository.state.value.dirty)
        } finally { main { store.clear(); StagingRepository.clear() } }
    }
    @Test fun backgroundExpiryAndExternalPickerBoundary() {
        val workflow = (context.applicationContext as RosettaPassApp).workflow
        val previous = workflow.state.value
        val original = VaultItem(type = ItemType.LOGIN, title = "Synthetic session", password = " fixture ")
        val scenario = androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java)
        try {
            main { workflow.update(previous.copy(clearAfterMinutes = 1, lockOnBackground = true)); StagingRepository.replaceWith(VaultBundle("fixture", FormatId.CHROME_CSV, listOf(original))) }
            scenario.onActivity { it.externalPickerActive = true }
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            main { SessionGate.leftAt = SystemClock.elapsedRealtime() - 61_000 }
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            instrumentation.waitForIdleSync()
            assertEquals(listOf(original), StagingRepository.state.value.items)
            assertFalse("Picker does not lock the task", SessionGate.locked)
            scenario.onActivity { it.externalPickerActive = false }
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            main { SessionGate.leftAt = SystemClock.elapsedRealtime() - 61_000 }
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            val deadline = SystemClock.elapsedRealtime() + 5000
            while(StagingRepository.state.value.items.isNotEmpty() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(25)
            assertTrue("Expired background task is cleared on return", StagingRepository.state.value.items.isEmpty())
            assertTrue("Returning from ordinary background requires authentication", SessionGate.locked)
        } finally {
            main { workflow.update(previous); SessionGate.locked = false; SessionGate.expired = false; SessionGate.leftAt = null; StagingRepository.clear() }
            scenario.close()
        }
    }
    @Test fun multiFileQueueContinuesAfterFailureAndCanUndoLastImport() {
        val vm = ConverterViewModel(); val store = ViewModelStore().apply { put("vm", vm) }
        val files = listOf("queue-first.csv", "queue-broken.bin", "queue-last.csv").map { File(context.cacheDir, it) }
        try {
            files[0].writeText("name,url,username,password,note\nFirst,https://first.invalid,one, p1 ,n\n")
            files[1].writeText("invalid fixture")
            files[2].writeText("name,url,username,password,note\nLast,https://last.invalid,two, p2 ,n\n")
            main { StagingRepository.clear(); vm.setTargetFormat(FormatId.BITWARDEN_JSON); vm.requestIncoming(context, files.map(Uri::fromFile)) }
            idle(vm)
            assertEquals(listOf(QueueStatus.DONE, QueueStatus.FAILED, QueueStatus.DONE), vm.ui.value.importQueue.map { it.status })
            assertEquals(listOf(" p1 ", " p2 "), vm.staging.value.items.map { it.password })
            assertEquals(FormatId.BITWARDEN_JSON, vm.ui.value.targetFormat)
            main { StagingRepository.undo() }
            assertEquals(" p1 ", vm.staging.value.items.single().password)
        } finally { files.forEach(File::delete); main { store.clear(); StagingRepository.clear() } }
    }
    @Test fun customCsvReadReviewAndDownloadsActuallyPreserveOutput() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 29)
        val vm = ConverterViewModel(); val store = ViewModelStore().apply { put("vm", vm) }
        val file = File(context.cacheDir, "mapping-fixture.csv")
        var downloaded: Uri? = null
        try {
            file.writeText("title;user;secret\nSynthetic mapped; user ;\"  p,\"\"q\"\"\nline  \"\n")
            main { StagingRepository.clear(); vm.handleCustomCsv(context, Uri.fromFile(file)) }; idle(vm)
            assertNotNull(vm.ui.value.pendingCsv)
            main { vm.confirmCsv(context, CsvMapping(delimiter = ';', columns = mapOf(0 to CsvColumn.TITLE, 1 to CsvColumn.USERNAME, 2 to CsvColumn.PASSWORD))) }; idle(vm)
            assertEquals("  p,\"q\"\nline  ", vm.staging.value.items.single().password)
            main { vm.setTargetFormat(FormatId.BITWARDEN_JSON); vm.beginDownloadsExport() }; idle(vm)
            assertNotNull(vm.ui.value.pendingExportReview)
            main { vm.confirmExportReview() }; idle(vm)
            val payload = requireNotNull(vm.ui.value.pendingSavePayload).copy(suggestedName = "rosetta-device-${System.nanoTime()}.json")
            main { vm.writeExportToDownloads(context, payload) }; idle(vm)
            assertNotNull(vm.ui.value.lastExportResult)
            context.contentResolver.query(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf("_id"), "_display_name = ?", arrayOf(payload.suggestedName), null)!!.use {
                assertTrue("Published download exists", it.moveToFirst())
                downloaded = android.content.ContentUris.withAppendedId(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, it.getLong(0))
            }
            val bytes = context.contentResolver.openInputStream(downloaded!!)!!.use { it.readBytes() }
            assertEquals("  p,\"q\"\nline  ", FormatRegistry.importBytes(bytes, "download.json", FormatId.BITWARDEN_JSON).items.single().password)
            main { vm.prepareReport() }; idle(vm)
            val report = vm.ui.value.pendingSavePayload!!.bytes.toString(Charsets.UTF_8)
            assertTrue(report.contains("\"generatedOutputVerified\":true"))
            assertFalse(report.contains("Synthetic mapped"))
            assertFalse(report.contains(" user "))
        } finally {
            downloaded?.let { context.contentResolver.delete(it, null, null) }; file.delete()
            main { store.clear(); StagingRepository.clear() }
        }
    }
    @Test fun replacementAndDirtyWipeRequireExplicitChoice() {
        val vm = ConverterViewModel(); val store = ViewModelStore().apply { put("vm", vm) }
        val file = File(context.cacheDir, "incoming-fixture.csv")
        try {
            file.writeText("name,url,username,password,note\nNew,https://new.invalid,u,p,n\n")
            val original = VaultItem(type = ItemType.LOGIN, title = "Original", password = " old ")
            main {
                StagingRepository.replaceWith(VaultBundle("fixture", FormatId.CHROME_CSV, listOf(original)))
                vm.setImportFormatOverride(FormatId.KEEPASS_KDBX)
                vm.requestIncoming(context, listOf(Uri.fromFile(file)), external = true)
                assertNull(vm.ui.value.selectedImportOverride)
                assertTrue(vm.ui.value.incomingFiles.isNotEmpty())
                vm.resolveIncoming(null)
                vm.requestWipe(context, "cleared")
                assertTrue(vm.ui.value.confirmWipe)
                vm.dismissWipe()
            }
            assertEquals(listOf(original), vm.staging.value.items)
        } finally { file.delete(); main { store.clear(); StagingRepository.clear() } }
    }
}
