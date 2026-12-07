package takagi.ru.rosettapass

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.state.*
import takagi.ru.rosettapass.ui.components.*
import takagi.ru.rosettapass.ui.screens.*
import takagi.ru.rosettapass.ui.theme.RosettaPassTheme
import java.io.File

@RunWith(AndroidJUnit4::class)
class ConverterUiTest {
    @get:Rule val compose = createAndroidComposeRule<UiTestActivity>()
    @org.junit.Before fun portraitFixture() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
            .setRotation(android.app.UiAutomation.ROTATION_FREEZE_0)
    }
    @org.junit.After fun restoreRotation() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
            .setRotation(android.app.UiAutomation.ROTATION_UNFREEZE)
    }
    private var dark by mutableStateOf(false)
    private var large by mutableStateOf(false)
    private var tab by mutableIntStateOf(0)
    private var inspector by mutableStateOf(false)
    private var state by mutableStateOf(StagingRepository.StagingState())
    private var ui by mutableStateOf(ConverterUiState())
    private var saved: ByteArray? = null
    private var cxfImports = 0
    private val synthetic = listOf(
        VaultItem(id = "sample-login", type = ItemType.LOGIN, title = "GitHub", username = "alex@example.com", password = "sample-only", folder = "工作"),
        VaultItem(id = "sample-otp", type = ItemType.TOTP, title = "邮箱验证器", totp = OtpCredential(secret = "JBSWY3DPEHPK3PXP")),
        VaultItem(id = "sample-note", type = ItemType.NOTE, title = "恢复代码", notes = "Synthetic fixture only")
    )

    private fun load(append: Boolean) {
        // Exercise the real codec using public synthetic data, never the user's staging store.
        val bytes = FormatRegistry.exportBytes(synthetic, FormatId.MONICA_ZIP).first
        val bundle = FormatRegistry.importBytes(bytes, "Monica-backup.zip", ui.selectedImportOverride)
        val all = if (append) state.items + bundle.items else bundle.items
        state = StagingRepository.StagingState(
            sources = (if (append) state.sources else emptyList()) + StagingRepository.SourceMeta(bundle.sourceLabel, bundle.sourceFormat, bundle.items.size),
            items = all, selectedIds = all.mapTo(mutableSetOf()) { it.id })
    }

    private fun render() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1.25f, if (large) 1.5f else 1f)) {
                RosettaPassTheme(darkTheme = dark, appearance = AppearanceConfig(palette = AppPalette.OCEAN_BLUE)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
                        Scaffold(Modifier.width(if (large) 320.dp else 400.dp).fillMaxHeight().testTag("showcase"),
                            topBar = { RosettaTopBar(onOpenSettings = {}) }, bottomBar = { RosettaNavigation(tab, onSelectTab = { tab = it }) }) { padding ->
                            if (tab == 1) FormatsGuideScreen(Modifier.padding(padding)) else ConverterScreen(
                                state, ui, onImportCxf = { cxfImports++ }, onPickFile = ::load,
                                onSelectImportOverride = { ui = ui.copy(selectedImportOverride = it) },
                                onSelectTargetFormat = { ui = ui.copy(targetFormat = it) }, onOpenInspector = { inspector = true },
                                onExportFile = { saved = FormatRegistry.exportBytes(state.selectedItems, ui.targetFormat).first },
                                onShareFile = {}, onRefreshCxf = {}, onWipeAll = { state = StagingRepository.StagingState() },
                                modifier = Modifier.padding(padding))
                        }
                    }
                    if (inspector) ItemInspectorSheet(state.items, state.selectedIds, null, "", {}, {},
                        onToggleItem = { id -> state = state.copy(selectedIds = if (id in state.selectedIds) state.selectedIds - id else state.selectedIds + id) },
                        onSelectAll = { state = state.copy(selectedIds = state.items.mapTo(mutableSetOf()) { it.id }) },
                        onDeselectAll = { state = state.copy(selectedIds = emptySet()) }, onDismiss = { inspector = false })
                }
            }
        }
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onNodeWithTag("showcase").captureToImage().asAndroidBitmap()
        val directory = File(compose.activity.getExternalFilesDir(null), "ui-preview").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun importSelectAndExportWithSearchableFormatPicker() {
        render()
        screenshot("home-light")
        compose.onNodeWithText("从其他应用接收").performClick()
        compose.runOnIdle { assertEquals(1, cxfImports) }
        compose.onNodeWithText("Monica", useUnmergedTree = true).performScrollTo().performClick()
        compose.onNodeWithText("Monica-backup.zip").assertExists()
        compose.onNodeWithText("查看并勾选").performScrollTo().performClick()
        compose.onNodeWithText("取消筛选结果").performClick()
        compose.runOnIdle { assertTrue(state.selectedIds.isEmpty()); inspector = false }
        compose.onNodeWithText("转换并保存").assertIsNotEnabled()
        compose.runOnIdle { state = state.copy(selectedIds = state.items.mapTo(mutableSetOf()) { it.id }) }
        compose.onNodeWithText("KeePass KDBX4 数据库").performScrollTo().performClick()
        compose.onNodeWithText("搜索应用或格式").performTextInput("Monica")
        compose.onNode(hasText("Monica ZIP 备份") and hasClickAction()).performClick()
        compose.onNodeWithText("转换并保存").assertIsEnabled().performClick()
        compose.runOnIdle {
            val output = requireNotNull(saved)
            assertEquals(3, FormatRegistry.importBytes(output, "export.zip").items.size)
        }
        screenshot("convert-light")
        compose.runOnIdle { dark = true }
        screenshot("convert-dark")
    }

    @Test fun guideFiltersDetailsAndLargeTextLayout() {
        render()
        compose.runOnIdle { dark = true }
        screenshot("home-dark")
        compose.onNodeWithText("格式", useUnmergedTree = true).performClick()
        compose.onNodeWithText("搜索应用或格式").performTextInput("monica")
        compose.onNodeWithText("Monica 备份 JSON").assertExists()
        compose.onAllNodesWithText("可导出").filter(hasClickAction()).onFirst().performClick()
        compose.onNodeWithText("Monica 备份 JSON").assertDoesNotExist()
        compose.onNodeWithText("Monica 加密备份").performClick()
        compose.onNodeWithText(FormatId.MONICA_ZIP_ENCRYPTED.notesZh).assertExists()
        screenshot("formats-dark")
        compose.runOnIdle { dark = false; large = true; tab = 0 }
        compose.onNodeWithText("打开备份文件").assertIsDisplayed()
        compose.onNodeWithText("文件格式").performScrollTo().performClick()
        compose.onNodeWithText("搜索应用或格式").performTextInput("zz-no-format")
        compose.onNodeWithText("没有找到匹配的格式，请换个关键词。").assertExists()
    }

    @Test fun browserShortcutAndFormatSearchExposeNativeDialects() {
        render()
        compose.onNodeWithText("浏览器密码").performScrollTo().performClick()
        compose.onNodeWithText("搜索应用或格式").performTextInput("Via")
        compose.onNodeWithText("Via 浏览器密码 CSV").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("Firefox")
        compose.onNodeWithText("Firefox 火狐密码 CSV").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("Safari")
        compose.onNodeWithText("Safari / Apple 密码 CSV").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("Brave")
        compose.onNodeWithText("Chrome / Edge 浏览器 CSV").assertIsDisplayed()
    }
}
