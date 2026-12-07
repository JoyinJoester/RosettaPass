package takagi.ru.rosettapass

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import takagi.ru.rosettapass.state.CsvVaultStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import takagi.ru.rosettapass.state.StagingRepository

@RunWith(AndroidJUnit4::class)
class ToolsScreenUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun setup() { compose.runOnIdle { StagingRepository.clear() } }
    @After fun cleanup() { compose.runOnIdle { StagingRepository.clear(); CsvVaultStore.forContext(compose.activity).deleteAll() } }

    private fun isZh(): Boolean =
        compose.activity.resources.configuration.locales[0].language.startsWith("zh")

    @Test
    fun toolsHubAndDualPaneDiffToggleWork() {
        val zh = isZh()
        compose.onNodeWithText(compose.activity.getString(R.string.nav_tools)).performClick()
        compose.waitForIdle()

        // Verify both Monica SettingsSection groups are present
        compose.onNodeWithText(if (zh) "数据清洗与整理" else "Clean & organize").assertIsDisplayed()
        compose.onNodeWithText(if (zh) "备份与灾备" else "Backup & recovery").assertIsDisplayed()

        // Open Monica-style dual-pane Backup Diff
        val diffTitle = if (zh) "备份差异对比" else "Backup diff"
        compose.onNodeWithText(diffTitle).performScrollTo().performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("diff-pane-0").assertIsDisplayed()
        compose.onNodeWithTag("diff-pane-1").assertIsDisplayed()
        compose.onNodeWithTag("diff-action-bar").assertIsDisplayed()

        // Toggle to single-pane and verify only active pane is shown
        compose.onNodeWithTag("diff-toggle-dual").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("diff-pane-0").assertIsDisplayed()
        compose.onNodeWithTag("diff-pane-1").assertDoesNotExist()

        // Toggle back to dual-pane
        compose.onNodeWithTag("diff-toggle-dual").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("diff-pane-1").assertIsDisplayed()
    }

    @Test
    fun shamirAndEmergencyToolsRenderCleanly() {
        val zh = isZh()
        compose.onNodeWithText(compose.activity.getString(R.string.nav_tools)).performClick()
        compose.waitForIdle()

        compose.onNodeWithText(if (zh) "门限分片与还原" else "Secret sharing (M-of-N)")
            .performScrollTo().performClick()
        compose.waitForIdle()

        // Switch to Restore tab and verify QR scan & image decode buttons exist
        compose.onNodeWithText(if (zh) "还原秘密" else "Combine").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(if (zh) "相机扫码" else "Scan QR").assertIsDisplayed()
        compose.onNodeWithText(if (zh) "识别图片" else "From image").assertIsDisplayed()

        // Back to Hub and open Emergency Kit & Share
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText(if (zh) "应急恢复卡与加密分享" else "Emergency kit & share")
            .performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(if (zh) "加密密文分享" else "Encrypted share").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(if (zh) "解密密文导入" else "Decrypt & import").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(if (zh) "相机扫码" else "Scan QR").assertIsDisplayed()
        assert(compose.onAllNodesWithText(if (zh) "识别图片" else "From image").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun csvOrganizerPasteSaveEncryptedAndPrepareCxfForMonica() {
        val zh = isZh()
        compose.onNodeWithText(compose.activity.getString(R.string.nav_tools)).performClick()
        compose.waitForIdle()

        compose.onNodeWithText(if (zh) "CSV 整理与 CXF 导入" else "CSV organizer & CXF")
            .performScrollTo().performClick()
        compose.waitForIdle()

        // Paste CSV text
        compose.onNodeWithText(if (zh) "粘贴表格" else "Paste CSV").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("title,username,password,url\nGitHub,me@example.com,***,https://github.com")
            .performTextInput("标题,账号,密码,网址\nGitHub,alice@example.com,Pass#2026!,https://github.com/login")
        compose.onNodeWithText(if (zh) "下一步映射列" else "Map columns").performClick()
        compose.waitForIdle()

        // Parse into CSV organizer
        compose.onNodeWithText(if (zh) "解析并进入 CSV 整理" else "Parse & open organizer").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("GitHub").assertIsDisplayed()

        // Save encrypted & mark ready for CXF import into Monica
        compose.onNodeWithText(if (zh) "CXF 导入 Monica" else "CXF to Monica").performClick()
        compose.waitUntil(5000) { StagingRepository.state.value.items.size == 1 }

        val stored = CsvVaultStore.forContext(compose.activity).loadCxfReadyVault()
        assertNotNull(stored)
        assertEquals(1, stored!!.items.size)
        assertEquals("GitHub", stored.items.single().title)
        assertEquals("Pass#2026!", stored.items.single().password)
    }
}
