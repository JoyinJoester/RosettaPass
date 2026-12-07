package takagi.ru.rosettapass

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.state.*
import java.io.File

class OperationCancellationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val password = "synthetic-master-password"
    private val otp = VaultItem(type = ItemType.TOTP, title = "Synthetic OTP",
        totp = OtpCredential(secret = "JBSWY3DPEHPK3PXP"))

    private fun awaitIdle(vm: ConverterViewModel) {
        val deadline = SystemClock.elapsedRealtime() + 30000
        while (vm.ui.value.isBusy && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(20)
        assertFalse("Operation finished", vm.ui.value.isBusy)
    }

    @Test fun cancelEncryptedExportDiscardsOutputAndAllowsRetry() {
        val vm = ConverterViewModel()
        val store = ViewModelStore().apply { put("test", vm) }
        try {
            instrumentation.runOnMainSync {
                StagingRepository.replaceWith(VaultBundle("synthetic", FormatId.TWO_FAS_JSON, listOf(otp)))
                vm.setTargetFormat(FormatId.TWO_FAS_ENCRYPTED)
                vm.beginFileExport(false)
            }
            awaitIdle(vm)
            instrumentation.runOnMainSync {
                vm.confirmExportReview()
                vm.confirmEncryptedExport(password)
                assertTrue(vm.ui.value.isBusy)
                // Keep Main occupied until cancellation, covering dispatch-return races too.
                vm.cancelOperation()
            }
            awaitIdle(vm)
            assertNull(vm.ui.value.pendingSavePayload)
            assertEquals(listOf(otp), vm.staging.value.items)
            instrumentation.runOnMainSync {
                vm.beginFileExport(false)
            }
            awaitIdle(vm)
            instrumentation.runOnMainSync {
                vm.confirmExportReview()
                vm.confirmEncryptedExport(password)
            }
            awaitIdle(vm)
            val payload = requireNotNull(vm.ui.value.pendingSavePayload)
            val restored = FormatRegistry.importBytes(payload.bytes, "synthetic.2fas", FormatId.TWO_FAS_ENCRYPTED, password)
            assertEquals(otp.totp?.secret, restored.items.single().totp?.secret)
        } finally { instrumentation.runOnMainSync { store.clear(); StagingRepository.clear() } }
    }

    @Test fun cancelDecryptKeepsOriginalStagingAndEncryptedInputForRetry() {
        val vm = ConverterViewModel()
        val store = ViewModelStore().apply { put("test", vm) }
        val input = File(context.cacheDir, "synthetic-cancel.2fas")
        val old = VaultItem(type = ItemType.LOGIN, title = "Existing synthetic", password = " keep ")
        try {
            val bytes = FormatRegistry.exportBytes(listOf(otp), FormatId.TWO_FAS_ENCRYPTED, password).first
            try { input.writeBytes(bytes) } finally { bytes.fill(0) }
            instrumentation.runOnMainSync {
                StagingRepository.replaceWith(VaultBundle("existing", FormatId.CHROME_CSV, listOf(old)))
                vm.handlePickedFile(context, Uri.fromFile(input), false)
            }
            awaitIdle(vm)
            assertNotNull(vm.ui.value.pendingUnlock)
            instrumentation.runOnMainSync {
                vm.unlockAndImportPendingFile(context, password, null)
                assertTrue(vm.ui.value.isBusy)
                vm.cancelOperation()
            }
            awaitIdle(vm)
            assertEquals(listOf(old), vm.staging.value.items)
            assertNotNull(vm.ui.value.pendingUnlock)
            assertNull(vm.ui.value.unlockError)
            instrumentation.runOnMainSync { vm.unlockAndImportPendingFile(context, password, null) }
            awaitIdle(vm)
            assertNull(vm.ui.value.pendingUnlock)
            assertEquals(otp.totp?.secret, vm.staging.value.items.single().totp?.secret)
        } finally {
            input.delete()
            instrumentation.runOnMainSync { store.clear(); StagingRepository.clear() }
        }
    }
}
