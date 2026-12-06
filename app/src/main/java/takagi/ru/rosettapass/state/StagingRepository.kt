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
        _state.value = StagingState(
            sources = listOf(SourceMeta(bundle.sourceLabel, bundle.sourceFormat, bundle.items.size)),
            items = bundle.items,
            selectedIds = bundle.items.mapTo(linkedSetOf()) { it.id },
            importWarnings = bundle.warnings
        )
    }

    fun append(bundle: VaultBundle) {
        val current = _state.value
        val newIds = bundle.items.map { it.id }
        _state.value = StagingState(
            sources = current.sources + SourceMeta(bundle.sourceLabel, bundle.sourceFormat, bundle.items.size),
            items = current.items + bundle.items,
            selectedIds = current.selectedIds + newIds,
            importWarnings = current.importWarnings + bundle.warnings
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
