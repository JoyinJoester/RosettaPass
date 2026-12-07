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

    @Test
    fun organizeBatchAndFolderTagSplit() {
        val items = listOf(
            VaultItem(
                id = "1",
                type = ItemType.LOGIN,
                title = "https://accounts.google.com/signin?utm_source=test",
                username = "a@gmail.com",
                password = "Strong!Password123",
                urls = listOf("https://accounts.google.com/signin?utm_source=test"),
                folder = "Work",
                tags = listOf("old", "mail")
            ),
            VaultItem(
                id = "2",
                type = ItemType.LOGIN,
                title = "",
                username = "b@github.com",
                password = "Strong!Password456",
                urls = listOf("https://github.com/login?return_to=%2F"),
                folder = "Work",
                tags = listOf("old")
            ),
            VaultItem(
                id = "3",
                type = ItemType.LOGIN,
                title = "Steam",
                username = "player",
                password = "Strong!Password789",
                urls = listOf("https://store.steampowered.com"),
                folder = "Games",
                tags = listOf("play")
            )
        )

        val organized = VaultToolsEngine.organizeBatch(items, simplifyUrls = true, beautifyTitles = true)
        assertEquals(2, organized.simplifiedUrls)
        assertEquals(2, organized.beautifiedTitles)
        assertEquals(listOf("https://accounts.google.com"), organized.items[0].urls)
        assertEquals("accounts.google.com", organized.items[0].title)
        assertEquals(listOf("https://github.com"), organized.items[1].urls)
        assertEquals("github.com", organized.items[1].title)

        val renamed = VaultToolsEngine.renameOrDeleteTag(items, "old", "migrated")
        assertTrue(renamed[0].tags.contains("migrated"))
        assertTrue("old" !in renamed[0].tags)

        val deleted = VaultToolsEngine.renameOrDeleteTag(items, "old", "")
        assertEquals(listOf("mail"), deleted[0].tags)
        assertTrue(deleted[1].tags.isEmpty())

        assertEquals(listOf("Work" to 2, "Games" to 1), VaultToolsEngine.folderCounts(items))
        assertEquals(2, VaultToolsEngine.filterByFolder(items, "Work").size)
        assertEquals(2, VaultToolsEngine.filterByTag(items, "old").size)
    }

    @Test
    fun mergeCopyIntoAndLosslessMergePreserveOldOnlyEntries() {
        val old1 = VaultItem(id = "o1", type = ItemType.LOGIN, title = "GitHub", username = "u", password = "old", urls = listOf("https://github.com"))
        val oldOnly = VaultItem(id = "o2", type = ItemType.LOGIN, title = "LegacyBank", username = "u", password = "p", urls = listOf("https://bank.invalid"), folder = "")
        val new1 = old1.copy(id = "n1", password = "updated")
        val newOnly = VaultItem(id = "n3", type = ItemType.LOGIN, title = "Monica", username = "u", password = "p", urls = listOf("https://monica.invalid"), folder = "Core")

        val merged = VaultToolsEngine.mergeLossless(listOf(old1, oldOnly), listOf(new1, newOnly))
        assertEquals(3, merged.size)
        assertEquals("updated", merged.first { it.title == "GitHub" }.password)
        assertTrue(merged.any { it.title == "LegacyBank" })
        assertTrue(merged.any { it.title == "Monica" })

        val copied = VaultToolsEngine.mergeCopyInto(listOf(new1), listOf(old1.copy(password = "restored"), oldOnly))
        assertEquals(2, copied.size)
        assertEquals("restored", copied.first { it.title == "GitHub" }.password)

        assertEquals(1, VaultToolsEngine.filterUnfoldered(listOf(oldOnly, newOnly)).size)
    }
}
