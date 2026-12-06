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
    data class StagingState(
        val sources: List<SourceMeta> = emptyList(),
        val items: List<VaultItem> = emptyList(),
        val selectedIds: Set<String> = emptySet(),
        val importWarnings: List<String> = emptyList()
    ) {
        val selectedItems: List<VaultItem>
            get() = items.filter { it.id in selectedIds }
    }

    data class SourceMeta(
        val label: String,
        val format: FormatId,
        val count: Int
    )

    private val _state = MutableStateFlow(StagingState())
    val state: StateFlow<StagingState> = _state.asStateFlow()

    fun replaceWith(bundle: VaultBundle) {
        val usedIds = hashSetOf<String>()
        val uniqueItems = bundle.items.map { item ->
            var candidate = item
            while (!usedIds.add(candidate.id)) candidate = candidate.copy(id = java.util.UUID.randomUUID().toString())
            candidate
        }
        _state.value = StagingState(
            sources = listOf(SourceMeta(bundle.sourceLabel, bundle.sourceFormat, bundle.items.size)),
            items = uniqueItems,
            selectedIds = uniqueItems.mapTo(linkedSetOf()) { it.id },
            importWarnings = bundle.warnings
        )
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
        _state.value = StagingState(
            sources = (if (plan.replaceAll) emptyList() else current.sources) + SourceMeta(plan.bundle.sourceLabel, plan.bundle.sourceFormat,
                plan.bundle.items.size - choices.values.count { it == MergeChoice.SKIP }),
            items = merged,
            selectedIds = (if (plan.replaceAll) emptySet() else current.selectedIds) + changedIds,
            importWarnings = ((if (plan.replaceAll) emptyList() else current.importWarnings) + plan.bundle.warnings).distinct()
        )
    }

    fun toggleItem(id: String) {
        val current = _state.value
        val next = if (id in current.selectedIds) current.selectedIds - id else current.selectedIds + id
        _state.value = current.copy(selectedIds = next)
    }

    fun setSelection(ids: Set<String>) {
        _state.value = _state.value.copy(selectedIds = ids)
    }

    fun selectAll() {
        val current = _state.value
        _state.value = current.copy(selectedIds = current.items.mapTo(linkedSetOf()) { it.id })
    }

    fun deselectAll() {
        _state.value = _state.value.copy(selectedIds = emptySet())
    }

    fun clear() {
        _state.value = StagingState()
    }
}
