package takagi.ru.rosettapass

import androidx.compose.ui.test.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.codec.otp.*
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.state.*
import java.io.File

@RunWith(AndroidJUnit4::class)
class OtpQrImportTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val assets get() = InstrumentationRegistry.getInstrumentation().context.assets
    private val vm get() = ViewModelProvider(compose.activity)[ConverterViewModel::class.java]
    private fun asset(name: String) = assets.open("otp-qr/$name").use { it.readBytes() }
    private fun fixture(name: String) = Json.parseToJsonElement(asset("fixtures.json").decodeToString()).jsonObject.getValue(name).jsonPrimitive.content
    private fun text(res: Int) = compose.activity.getString(res)
    private fun click(res: Int) {
        val node = compose.onNodeWithText(text(res))
        if (!node.isDisplayed()) node.performScrollTo()
        node.performClick()
    }
    private fun paste(value: String) {
        compose.onNodeWithTag("qr_uri").performScrollTo().performTextReplacement(value)
        click(R.string.qr_parse)
        compose.waitUntil(10000) { !vm.ui.value.isBusy }
    }
    @Before fun setup() { compose.runOnIdle { StagingRepository.clear() } }
    @After fun cleanup() { compose.runOnIdle { StagingRepository.clear(); vm.closeQrImport() } }

    @Test fun realQrImagesDecodeIncludingRotationAndMultipleCodes() {
        for (name in listOf("standard.png", "rotated.jpg", "migration.png")) {
            val codes = OtpQrImageDecoder.decode(asset(name))
            assertEquals(1, codes.size)
            assertEquals(if (name == "migration.png") 3 else 1, OtpQrCodec.parse(codes.single()).credentials.size)
        }
        val collection = OtpQrCollection().add(OtpQrImageDecoder.decode(asset("two-codes.png")).map(OtpQrCodec::parse))
        assertTrue(collection.canImport)
        assertEquals(2, collection.credentials.size)
        try { OtpQrImageDecoder.decode(asset("blank.png")); fail("Blank image accepted") }
        catch (e: OtpQrException) { assertEquals(OtpQrError.NO_QR, e.reason) }
        try { OtpQrImageDecoder.decode(byteArrayOf(1, 2, 3)); fail("Broken image accepted") }
        catch (e: OtpQrException) { assertEquals(OtpQrError.IMAGE, e.reason) }
    }

    @Test fun importReviewSurvivesRotationRejectsBadCodeAndPreservesExistingItems() {
        compose.runOnIdle { StagingRepository.replaceWith(VaultBundle("Existing", FormatId.CHROME_CSV,
            listOf(VaultItem(type = ItemType.LOGIN, title = "Existing login", password = "synthetic")))) }
        click(R.string.action_append_source)
        click(R.string.qr_import)
        paste(fixture("part1"))
        compose.onNodeWithText(text(R.string.qr_confirm)).assertIsNotEnabled()
        assertEquals(1, StagingRepository.state.value.items.size)
        compose.activityRule.scenario.recreate()
        assertEquals(1, vm.ui.value.qrCollection.missingParts)
        paste("https://example.invalid")
        compose.onNodeWithTag("qr_error").assertExists()
        assertEquals(1, vm.ui.value.qrCollection.credentials.size)
        paste(fixture("part0"))
        paste(fixture("part0"))
        assertEquals(2, vm.ui.value.qrCollection.credentials.size)
        click(R.string.qr_confirm)
        // The two migration parts share a secret, so the user must explicitly keep both accounts.
        compose.onNodeWithTag("merge_confirm").assertIsNotEnabled()
        val conflictIndex = compose.runOnIdle {
            assertEquals(1, StagingRepository.state.value.items.size)
            vm.ui.value.pendingMerge!!.conflicts.single().incomingIndex
        }
        compose.onNodeWithTag("merge_${conflictIndex}_KEEP_BOTH").performScrollTo().performClick()
        compose.onNodeWithTag("merge_confirm").assertIsEnabled().performClick()
        compose.runOnIdle {
            val all = StagingRepository.state.value.items
            assertEquals(3, all.size)
            assertEquals("synthetic", all.first().password)
            val bytes = FormatRegistry.exportBytes(all, FormatId.MONICA_ZIP).first
            val imported = FormatRegistry.importBytes(bytes, "converted.zip")
            assertEquals(setOf("first", "second"), imported.items.mapNotNull { it.totp?.accountName }.toSet())
        }
    }

    @Test fun selectedImageUsesReviewAndClosingDiscardsUnconfirmedScans() {
        val file = File(compose.activity.cacheDir, "exports/qr-fixture.png").apply {
            parentFile!!.mkdirs(); writeBytes(asset("migration.png"))
        }
        val uri = FileProvider.getUriForFile(compose.activity, "${compose.activity.packageName}.fileprovider", file)
        compose.runOnIdle {
            vm.readQrImages(compose.activity, listOf(uri))
        }
        compose.waitUntil(10000) { vm.ui.value.qrCollection.credentials.size == 3 }
        compose.onNodeWithText(text(R.string.qr_confirm)).assertIsEnabled()
        compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
            val output = File(compose.activity.getExternalFilesDir(null), "otp-qr-review.png")
            output.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        assertTrue(StagingRepository.state.value.items.isEmpty())
        click(R.string.qr_close)
        click(R.string.qr_import)
        assertTrue(vm.ui.value.qrCollection.credentials.isEmpty())
        assertTrue(StagingRepository.state.value.items.isEmpty())
        file.delete()
    }

    @Test fun cameraDenialLeavesImageAndLinkImportAvailable() {
        click(R.string.qr_import)
        click(R.string.qr_scan)
        compose.onNodeWithText(text(R.string.qr_permission)).assertExists()
        click(R.string.qr_close)
        compose.onNodeWithText(text(R.string.qr_images)).assertIsEnabled()
        paste(fixture("standard"))
        click(R.string.qr_confirm)
        compose.waitUntil(10000) { !vm.ui.value.isBusy && StagingRepository.state.value.items.size == 1 }
        assertEquals(1, StagingRepository.state.value.items.size)
    }
}
