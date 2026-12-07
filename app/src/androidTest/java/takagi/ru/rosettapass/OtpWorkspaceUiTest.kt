package takagi.ru.rosettapass

import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.ui.components.OtpWorkspace
import takagi.ru.rosettapass.ui.theme.RosettaPassTheme

class OtpWorkspaceUiTest {
    @get:Rule val compose = createAndroidComposeRule<UiTestActivity>()

    @Test fun secretsDisappearOnFirstFrameOfHideAndAccountSwitch() {
        val accounts = listOf("First", "Second").map {
            VaultItem(id = it, type = ItemType.TOTP, title = it,
                totp = OtpCredential(secret = "JBSWY3DPEHPK3PXP"))
        }
        compose.mainClock.autoAdvance = false
        compose.setContent { RosettaPassTheme { OtpWorkspace(accounts) {} } }
        compose.mainClock.advanceTimeBy(1000)
        fun scrollTo(text: String) {
            // Smaller emulators need animated scrolling before the clock is frozen for assertions.
            compose.mainClock.autoAdvance = true
            compose.onNodeWithText(text).performScrollTo()
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
        }
        fun reveal() {
            scrollTo("显示二维码与验证码")
            compose.onNodeWithText("显示二维码与验证码").performClick()
            compose.mainClock.advanceTimeBy(1000)
            compose.onNodeWithContentDescription("验证器迁移二维码").assertExists()
        }
        fun hidden() {
            // Account cards may keep animating; secret-bearing content must be removed immediately.
            compose.mainClock.advanceTimeByFrame()
            compose.onNodeWithContentDescription("验证器迁移二维码").assertDoesNotExist()
            compose.onAllNodes(SemanticsMatcher("live OTP code") { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { Regex("[0-9]{6}").matches(it.text) } == true
            }).assertCountEquals(0)
        }
        reveal()
        compose.onNodeWithText("下一个").performClick()
        hidden()
        compose.mainClock.advanceTimeBy(1000)
        reveal()
        scrollTo("隐藏二维码与验证码")
        compose.onNodeWithText("隐藏二维码与验证码").performClick()
        hidden()
    }
}
