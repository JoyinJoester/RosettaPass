package takagi.ru.rosettapass

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.state.*
import takagi.ru.rosettapass.ui.components.*
import takagi.ru.rosettapass.ui.theme.RosettaPassTheme

@RunWith(AndroidJUnit4::class)
class MigrationReviewUiTest {
    @get:Rule val compose = createAndroidComposeRule<UiTestActivity>()
    private val old = VaultItem(id = "old", type = ItemType.LOGIN, title = "Synthetic login",
        username = "user", password = " old secret ", urls = listOf("https://example.invalid"), notes = "private note")

    @Test fun conflictRequiresChoiceAndDoesNotRevealSecretsByDefault() {
        val plan = ImportMerge.prepare(listOf(old), VaultBundle("new.csv", FormatId.VIA_CSV,
            listOf(old.copy(id = "new", password = " new secret "))))
        var choices by mutableStateOf<Map<Int, MergeChoice>>(emptyMap())
        var confirmed = false
        compose.setContent { RosettaPassTheme {
            ImportMergeReview(plan, choices, { i, choice -> choices = choices + (i to choice) },
                { confirmed = true }, {})
        } }
        compose.onNodeWithTag("merge_confirm").assertIsNotEnabled()
        compose.onNodeWithText(" new secret ", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("merge_0_REPLACE").performScrollTo().performClick()
        compose.onNodeWithTag("merge_confirm").assertIsEnabled().performClick()
        compose.runOnIdle { assertTrue(confirmed) }
    }

    @Test fun keepBothAndConfirmUsesIndependentIds() {
        val plan = ImportMerge.prepare(listOf(old), VaultBundle("same.csv", FormatId.VIA_CSV, listOf(old)))
        var choices by mutableStateOf<Map<Int, MergeChoice>>(emptyMap())
        var merged: List<VaultItem>? = null
        compose.setContent { RosettaPassTheme {
            ImportMergeReview(plan, choices, { i, choice -> choices = choices + (i to choice) },
                { merged = ImportMerge.resolve(plan, choices) }, {})
        } }
        compose.onNodeWithTag("merge_0_KEEP_BOTH").performScrollTo().performClick()
        compose.onNodeWithTag("merge_confirm").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(2, merged!!.map { it.id }.distinct().size) }
    }

    @Test fun auditExpandsActualFieldChangesWithoutPasswords() {
        compose.setContent { RosettaPassTheme { ConversionReview(listOf(old), FormatId.FIREFOX_CSV, {}) } }
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("audit_summary").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Synthetic login").performScrollTo().performClick()
        compose.onNodeWithText("密码 · 回读一致").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("备注 · 未回读").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(" old secret ", substring = true).assertDoesNotExist()
    }
}
