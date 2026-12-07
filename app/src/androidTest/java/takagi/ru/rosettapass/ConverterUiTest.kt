package takagi.ru.rosettapass

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
                    val snackbar = remember { SnackbarHostState() }
                    var exportBarHeightPx by remember { mutableIntStateOf(0) }
                    val exportBarInset = with(LocalDensity.current) { exportBarHeightPx.toDp() }
                    LaunchedEffect(ui.snackbarMessage) {
                        ui.snackbarMessage?.let { snackbar.showSnackbar(it) }
                    }
                    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
                        Scaffold(Modifier.width(if (large) 320.dp else 400.dp)
                            .height(if (large) 640.dp else 800.dp).testTag("showcase"),
                            snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = exportBarInset)) },
                            topBar = { RosettaTopBar(stagedCount = state.items.size, isDirty = state.dirty, onOpenSettings = {}) },
                            bottomBar = { RosettaNavigation(tab, stagedCount = state.items.size, onSelectTab = { tab = it }) }) { padding ->
                            when (tab) { 1 -> takagi.ru.rosettapass.ui.screens.ToolsScreen(state, onPickIntoWorkbench = { load(false) }, onOpenWorkbench = { tab = 0 }, modifier = Modifier.padding(padding)); 2 -> FormatsGuideScreen(Modifier.padding(padding)); else -> ConverterScreen(
                                state, ui, onImportCxf = { cxfImports++ }, onPickFile = ::load,
                                onSelectImportOverride = { ui = ui.copy(selectedImportOverride = it) },
                                onSelectTargetFormat = { ui = ui.copy(targetFormat = it) }, onOpenInspector = { inspector = true },
                                onExportFile = { saved = FormatRegistry.exportBytes(state.selectedItems, ui.targetFormat).first },
                                onShareFile = {}, onRefreshCxf = {}, onWipeAll = { state = StagingRepository.StagingState() },
                                modifier = Modifier.padding(padding), onExportBarHeight = { exportBarHeightPx = it }) }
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

    private fun screenshot(name: String): Bitmap {
        compose.waitForIdle()
        val bitmap = compose.onNodeWithTag("showcase").captureToImage().asAndroidBitmap()
        val directory = File(compose.activity.getExternalFilesDir(null), "ui-preview").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    @Test fun importSelectAndExportWithSearchableFormatPicker() {
        render()
        screenshot("home-light")
        compose.onNodeWithText("从其他应用接收").performScrollTo().performClick()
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
        compose.runOnIdle { dark = false; large = true }
        compose.onNodeWithText("转换并保存").assertIsDisplayed().assertIsEnabled()
        screenshot("convert-large-text")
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

    @Test fun captureActualImportTransition() {
        compose.mainClock.autoAdvance = false
        render()
        compose.mainClock.advanceTimeBy(1000)
        val restingFrame = screenshot("motion-press-00")
        compose.onNodeWithText("打开备份文件").performTouchInput { down(center) }
        var pressedFrame: Bitmap? = null
        for (frame in 1..6) {
            compose.mainClock.advanceTimeBy(48)
            pressedFrame = screenshot("motion-press-${frame.toString().padStart(2, '0')}")
        }
        assertFalse("Held import button should visibly change shape", restingFrame.sameAs(requireNotNull(pressedFrame)))
        screenshot("motion-import-00")
        compose.onNodeWithText("打开备份文件").performTouchInput { up() }
        var earlyFrame: Bitmap? = null
        for (frame in 1..12) {
            compose.mainClock.advanceTimeBy(48)
            val bitmap = screenshot("motion-import-${frame.toString().padStart(2, '0')}")
            if (frame == 1) earlyFrame = bitmap
        }
        compose.mainClock.advanceTimeBy(1500)
        compose.onNodeWithText("转换并保存").assertIsDisplayed().assertIsEnabled()
        val settledFrame = screenshot("motion-import-13")
        assertFalse("Import should visibly transition before settling", requireNotNull(earlyFrame).sameAs(settledFrame))
        compose.mainClock.autoAdvance = true
    }

    @Test fun statusMessageStaysAboveExportActionsAfterBackground() {
        render()
        compose.runOnIdle { load(false) }
        compose.onNodeWithContentDescription("分享").assertIsDisplayed()
        compose.runOnIdle { ui = ui.copy(snackbarMessage = "Synthetic share complete") }
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        compose.mainClock.advanceTimeBy(300)
        val message = compose.onNodeWithText("Synthetic share complete").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val share = compose.onNodeWithContentDescription("分享").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Status message must stay above the export actions", message.bottom < share.top)
        screenshot("after-snackbar-return")
        compose.mainClock.advanceTimeBy(6000)
        compose.onNodeWithContentDescription("分享").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("转换并保存").assertIsDisplayed().assertIsEnabled()
    }
}
