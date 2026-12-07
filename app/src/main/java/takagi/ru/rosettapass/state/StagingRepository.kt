package takagi.ru.rosettapass.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.model.VaultBundle
import takagi.ru.rosettapass.model.VaultItem

/**
 * Pure volatile in-memory staging store shared across MainActivity and CredentialExportActivity.
 * Nothing is ever written to SQLite, DataStore, or SharedPreferences.
 */
object StagingRepository {
    /** Main-thread lease for a system CXF delivery that is still using staged credentials. */
    internal var activeTransfers = 0
    data class StagingState(
        val sources: List<SourceMeta> = emptyList(),
        val items: List<VaultItem> = emptyList(),
        val selectedIds: Set<String> = emptySet(),
        val importWarnings: List<String> = emptyList(),
        val dirty: Boolean = false
    ) {
        val selectedItems: List<VaultItem>
            get() = items.filter { it.id in selectedIds }
    }

    data class SourceMeta(
        val label: String,
        val format: FormatId,
        val count: Int,
        val accounting: takagi.ru.rosettapass.model.SourceAccounting = takagi.ru.rosettapass.model.SourceAccounting(count, count, complete = false)
    )

    private val _state = MutableStateFlow(StagingState())
    val state: StateFlow<StagingState> = _state.asStateFlow()
    private var previous: StagingState? = null
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private fun commit(next: StagingState) {
        previous = _state.value
        _canUndo.value = true
        _state.value = next
    }

    fun undo() { previous?.let { _state.value = it }; previous = null; _canUndo.value = false }

    fun edit(item: VaultItem) {
        val current = _state.value
        require(current.items.any { it.id == item.id }) { "Record no longer exists" }
        commit(current.copy(items = current.items.map { if (it.id == item.id) item else it }, dirty = true))
    }

    fun replaceItems(nextItems: List<VaultItem>) {
        val current = _state.value
        val survivingIds = nextItems.mapTo(linkedSetOf()) { it.id }
        val nextSelected = current.selectedIds.intersect(survivingIds).ifEmpty { survivingIds }
        commit(current.copy(items = nextItems, selectedIds = nextSelected, dirty = true))
    }

    fun group(ids: Set<String>, folder: String) {
        val current = _state.value
        commit(current.copy(items = current.items.map { if (it.id in ids) it.copy(folder = folder) else it }, dirty = true))
    }

    fun tag(ids: Set<String>, tags: List<String>) {
        val current = _state.value
        commit(current.copy(items = current.items.map { if(it.id in ids) it.copy(tags = (it.tags + tags).distinct()) else it }, dirty = true))
    }

    fun markSaved(items: List<VaultItem>) {
        val current = _state.value
        if (current.items == items) _state.value = current.copy(dirty = false)
    }

    fun replaceWith(bundle: VaultBundle) {
        val usedIds = hashSetOf<String>()
        val uniqueItems = bundle.items.map { item ->
            var candidate = item
            while (!usedIds.add(candidate.id)) candidate = candidate.copy(id = java.util.UUID.randomUUID().toString())
            candidate
        }
        commit(StagingState(
            sources = listOf(SourceMeta(bundle.sourceLabel, bundle.sourceFormat, bundle.items.size, bundle.accounting)),
            items = uniqueItems,
            selectedIds = uniqueItems.mapTo(linkedSetOf()) { it.id },
            importWarnings = bundle.warnings,
            dirty = uniqueItems.isNotEmpty()
        ))
    }

    fun append(bundle: VaultBundle) {
        val plan = ImportMerge.prepare(_state.value.items, bundle)
        require(plan.conflicts.isEmpty()) { "Review duplicate records before appending" }
        applyMerge(plan, emptyMap())
    }

    fun applyMerge(plan: ImportMergePlan, choices: Map<Int, MergeChoice>) {
        applyResolvedMerge(plan, choices, ImportMerge.resolve(plan, choices))
    }

    /** Resolution happens off the UI thread; commit still checks the exact baseline on the UI thread. */
    fun applyResolvedMerge(plan: ImportMergePlan, choices: Map<Int, MergeChoice>, merged: List<VaultItem>) {
        val current = _state.value
        require(current.items == plan.baseline) { "暂存数据已变化，请重新导入 / Staging changed" }
        val oldById = (if (plan.replaceAll) emptyList() else current.items).associateBy { it.id }
        val changedIds = merged.filter { oldById[it.id] != it }.map { it.id }
        commit(StagingState(
            sources = (if (plan.replaceAll) emptyList() else current.sources) + SourceMeta(plan.bundle.sourceLabel, plan.bundle.sourceFormat,
                plan.bundle.items.size - choices.values.count { it == MergeChoice.SKIP }, plan.bundle.accounting),
            items = merged,
            selectedIds = (if (plan.replaceAll) emptySet() else current.selectedIds) + changedIds,
            importWarnings = ((if (plan.replaceAll) emptyList() else current.importWarnings) + plan.bundle.warnings).distinct(),
            dirty = true
        ))
    }

    fun toggleItem(id: String) {
        val current = _state.value
        val next = if (id in current.selectedIds) current.selectedIds - id else current.selectedIds + id
        _state.value = current.copy(selectedIds = next)
    }

    fun setSelection(ids: Set<String>) {
        _state.value = _state.value.copy(selectedIds = ids.intersect(_state.value.items.map { it.id }.toSet()))
    }

    fun selectAll() {
        val current = _state.value
        _state.value = current.copy(selectedIds = current.items.mapTo(linkedSetOf()) { it.id })
    }

    fun deselectAll() {
        _state.value = _state.value.copy(selectedIds = emptySet())
    }

    fun clear() {
        previous = null
        _canUndo.value = false
        _state.value = StagingState()
    }
}
