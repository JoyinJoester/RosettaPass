package takagi.ru.rosettapass

import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.codec.MigrationReport
import takagi.ru.rosettapass.codec.csv.*
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.state.*

class WorkbenchTest {
    @Test fun csvMappingPreservesExactSecretsAndRejectsAmbiguousColumns() {
        val bytes = "标题;账号;秘密;附加\r\n测试; user ;\"  a,\"\"b\"\"\r\nc  \";extra\r\n".toByteArray(Charsets.UTF_16LE)
        val mapping = CsvMapping("UTF-16LE", ';', true, mapOf(0 to CsvColumn.TITLE, 1 to CsvColumn.USERNAME, 2 to CsvColumn.PASSWORD, 3 to CsvColumn.CUSTOM))
        val item = CustomCsv.import(bytes, "fixture", mapping).items.single()
        assertEquals("  a,\"b\"\r\nc  ", item.password)
        assertEquals(" user ", item.username)
        assertEquals("extra", item.customFields.single().value)
        assertThrows(IllegalArgumentException::class.java) { CustomCsv.import(bytes, "fixture", mapping.copy(columns = mapping.columns + (3 to CsvColumn.PASSWORD))) }
    }

    @Test fun filteredSelectionUndoAndClearHaveDistinctSemantics() {
        StagingRepository.clear()
        val a = VaultItem(type = ItemType.LOGIN, title = "A", password = "old")
        val b = a.copy(id = "second", title = "B")
        StagingRepository.replaceWith(VaultBundle("synthetic", FormatId.CHROME_CSV, listOf(a, b)))
        StagingRepository.setSelection(setOf(a.id, "unknown"))
        assertEquals(setOf(a.id), StagingRepository.state.value.selectedIds)
        StagingRepository.edit(a.copy(password = "new"))
        assertTrue(StagingRepository.state.value.dirty)
        StagingRepository.undo()
        assertEquals("old", StagingRepository.state.value.items.first().password)
        StagingRepository.clear(); StagingRepository.undo()
        assertTrue(StagingRepository.state.value.items.isEmpty())
    }

    @Test fun anonymousReportContainsNoCredentialOrFileLabels() {
        val item = VaultItem(type = ItemType.LOGIN, title = "sensitive-title", username = "sensitive-user", password = "sensitive-password",
            customFields = listOf(CustomField("sensitive-field-name", "sensitive-value", true)))
        val state = StagingRepository.StagingState(items = listOf(item), selectedIds = setOf(item.id),
            sources = listOf(StagingRepository.SourceMeta("sensitive-filename", FormatId.BITWARDEN_JSON, 1)))
        val report = MigrationReport.bytes(state, FormatId.CHROME_CSV).toString(Charsets.UTF_8)
        assertFalse(report.contains("sensitive-"))
        assertTrue(report.contains("LOST"))
    }

    @Test fun fieldMergeKeepsOriginalPasswordUnlessExplicitlySelected() {
        val old = VaultItem(type = ItemType.LOGIN, title = "Old", username = "user", password = "old password", urls = listOf("https://example.invalid"))
        val incoming = old.copy(title = "New", password = "new password")
        val plan = ImportMerge.prepare(listOf(old), VaultBundle("synthetic", FormatId.CHROME_CSV, listOf(incoming)))
        val merged = ImportMerge.resolve(plan, mapOf(0 to MergeChoice.MERGE), mapOf(0 to setOf("title"))).single()
        assertEquals("New", merged.title); assertEquals(old.password, merged.password)
    }
}
