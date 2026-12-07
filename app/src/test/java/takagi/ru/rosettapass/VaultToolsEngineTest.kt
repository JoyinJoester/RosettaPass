package takagi.ru.rosettapass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.model.OtpCredential
import takagi.ru.rosettapass.model.VaultItem
import takagi.ru.rosettapass.state.VaultToolsEngine

class VaultToolsEngineTest {
    @Test
    fun deduplicateMergesRichFieldsAndCleansUrls() {
        val a = VaultItem(
            id = "1",
            type = ItemType.LOGIN,
            title = "Steam",
            username = "joyin",
            password = "Strong!Password123",
            urls = listOf("https://store.steampowered.com/"),
            tags = listOf("games"),
            modifiedAt = 100L
        )
        val b = VaultItem(
            id = "2",
            type = ItemType.LOGIN,
            title = "store.steampowered.com",
            username = "joyin",
            password = "Strong!Password123",
            urls = listOf("https://store.steampowered.com", "https://steamcommunity.com/"),
            tags = listOf("pc"),
            totp = OtpCredential(secret = "JBSWY3DPEHPK3PXP"),
            folder = "Gaming",
            favorite = true,
            modifiedAt = 200L
        )
        val empty = VaultItem(
            id = "3",
            type = ItemType.LOGIN,
            title = "Broken",
            username = "nobody",
            password = ""
        )

        val result = VaultToolsEngine.deduplicate(listOf(a, b, empty), removeEmptyLogins = true, cleanUrls = true)
        assertEquals(1, result.removedDuplicates)
        assertEquals(1, result.removedEmpty)
        assertEquals(1, result.items.size)
        val kept = result.items.single()
        assertEquals("Gaming", kept.folder)
        assertTrue(kept.favorite)
        assertTrue(kept.totp != null)
        assertEquals(listOf("https://store.steampowered.com", "https://steamcommunity.com"), kept.urls)
        assertTrue(kept.tags.containsAll(listOf("games", "pc")))
    }

    @Test
    fun diffDetectsAddedChangedAndRemoved() {
        val old1 = VaultItem(id = "1", type = ItemType.LOGIN, title = "GitHub", username = "u", password = "old", urls = listOf("https://github.com"))
        val old2 = VaultItem(id = "2", type = ItemType.LOGIN, title = "OldSite", username = "u", password = "p", urls = listOf("https://old.example"))
        val new1 = old1.copy(id = "1b", password = "new")
        val new3 = VaultItem(id = "3", type = ItemType.LOGIN, title = "NewSite", username = "u", password = "p", urls = listOf("https://new.example"))

        val diff = VaultToolsEngine.diff(listOf(old1, old2), listOf(new1, new3))
        assertEquals(1, diff.added.size)
        assertEquals("NewSite", diff.added.single().title)
        assertEquals(1, diff.changed.size)
        assertEquals(listOf("password"), diff.changed.single().changedFields)
        assertEquals(1, diff.removed.size)
        assertEquals("OldSite", diff.removed.single().title)
        assertEquals(0, diff.unchangedCount)
    }

    @Test
    fun healthScanFindsReusedWeakAndMissingUrl() {
        val i1 = VaultItem(id = "1", type = ItemType.LOGIN, title = "A", username = "a", password = "123456", urls = listOf("https://a.example"))
        val i2 = VaultItem(id = "2", type = ItemType.LOGIN, title = "B", username = "b", password = "123456")
        val i3 = VaultItem(id = "3", type = ItemType.LOGIN, title = "C", username = "c", password = "VeryStrong#Password99!", urls = listOf("https://c.example"))

        val report = VaultToolsEngine.scanHealth(listOf(i1, i2, i3))
        assertEquals(1, report.reusedGroups.size)
        assertEquals(2, report.reusedGroups.single().items.size)
        assertEquals(2, report.weakItems.size)
        assertEquals(1, report.missingUrlItems.size)
        assertEquals("B", report.missingUrlItems.single().title)
    }
}
