package takagi.ru.rosettapass

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.model.VaultItem
import takagi.ru.rosettapass.ui.components.ItemEditor
import takagi.ru.rosettapass.ui.theme.RosettaPassTheme

@RunWith(AndroidJUnit4::class)
class ItemEditorDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<UiTestActivity>()

    @Test fun tagsCanBeTypedOnSeparateLinesAndPersistOnlyOnSave() {
        val original = VaultItem(type = ItemType.LOGIN, title = "Synthetic tags", password = " unchanged ")
        var saved: VaultItem? = null
        compose.setContent { RosettaPassTheme { ItemEditor(original, { saved = it }, {}) } }
        val tags = compose.onNode(hasSetTextAction() and (hasText("标签，每行一个") or hasText("Tags, one per line")))
        tags.performScrollTo().performTextInput("work")
        tags.performTextInput("\n")
        assertEquals("work\n", tags.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        tags.performTextInput("home")
        compose.runOnIdle { assertEquals(null, saved) }
        compose.onNode(hasClickAction() and (hasText("保存修改") or hasText("Save changes"))).performClick()
        compose.runOnIdle {
            assertEquals(listOf("work", "home"), saved!!.tags)
            assertEquals(original.password, saved!!.password)
        }
    }
}
