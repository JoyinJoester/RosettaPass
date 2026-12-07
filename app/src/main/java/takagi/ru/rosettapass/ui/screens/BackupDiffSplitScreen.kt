// Dual-pane layout & interaction pattern adapted from Monica Android DatabaseManagerScreen; GPL-3.0-or-later.
package takagi.ru.rosettapass.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.model.VaultBundle
import takagi.ru.rosettapass.model.VaultItem
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.state.VaultDiffResult
import takagi.ru.rosettapass.state.VaultToolsEngine
import takagi.ru.rosettapass.ui.icons.filled.ContentCopy
import takagi.ru.rosettapass.ui.icons.rounded.Checklist
import takagi.ru.rosettapass.ui.icons.rounded.Description
import takagi.ru.rosettapass.ui.icons.rounded.FolderOpen
import takagi.ru.rosettapass.ui.icons.rounded.GridView
import takagi.ru.rosettapass.ui.icons.rounded.SaveAlt
import takagi.ru.rosettapass.ui.icons.rounded.SwapHoriz
import takagi.ru.rosettapass.ui.icons.rounded.TableRows
import takagi.ru.rosettapass.ui.icons.rounded.Visibility
import takagi.ru.rosettapass.ui.icons.rounded.VisibilityOff
import java.util.Locale

private enum class DiffStatus { ADDED, REMOVED, CHANGED, SAME }

private data class PaneItemRow(
    val item: VaultItem,
    val status: DiffStatus,
    val counterpart: VaultItem? = null,
    val changedFields: List<String> = emptyList()
)

private data class PendingDiffDecode(
    val bytes: ByteArray,
    val fileName: String,
    val targetSlot: Int
)

private data class DiffDetailTarget(
    val paneIndex: Int,
    val row: PaneItemRow
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun BackupDiffToolPage(
    staging: StagingRepository.StagingState,
    isZh: Boolean,
    onBack: () -> Unit,
    onOpenWorkbench: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var leftBundle by remember { mutableStateOf<VaultBundle?>(null) }
    var rightBundle by remember { mutableStateOf<VaultBundle?>(null) }

    var twoPanes by rememberSaveable { mutableStateOf(true) }
    var activePane by rememberSaveable { mutableIntStateOf(0) }
    var onlyDiffs by rememberSaveable { mutableStateOf(true) }

    var leftQuery by rememberSaveable { mutableStateOf("") }
    var rightQuery by rememberSaveable { mutableStateOf("") }
    var leftSearchOpen by rememberSaveable { mutableStateOf(false) }
    var rightSearchOpen by rememberSaveable { mutableStateOf(false) }
    var leftDesc by rememberSaveable { mutableStateOf(false) }
    var rightDesc by rememberSaveable { mutableStateOf(false) }
    var leftSelected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var rightSelected by remember { mutableStateOf<Set<String>>(emptySet()) }

    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingPassword by remember { mutableStateOf<PendingDiffDecode?>(null) }
    var passwordInput by remember { mutableStateOf("") }
    var detailTarget by remember { mutableStateOf<DiffDetailTarget?>(null) }
    var transferNotice by remember { mutableStateOf<String?>(null) }

    fun decode(bytes: ByteArray, fileName: String, slot: Int, password: String?) {
        scope.launch {
            loading = true
            error = null
            try {
                val bundle = withContext(Dispatchers.Default) {
                    FormatRegistry.importBytes(bytes, fileName, password = password)
                }
                bytes.fill(0)
                if (slot == 0) {
                    leftBundle = bundle
                    leftSelected = emptySet()
                } else {
                    rightBundle = bundle
                    rightSelected = emptySet()
                }
                activePane = slot
            } catch (e: Exception) {
                error = e.message ?: if (isZh) "读取失败，请确认文件格式或密码" else "Failed to read backup"
            } finally {
                loading = false
            }
        }
    }

    fun pickUri(uri: Uri, slot: Int) {
        scope.launch {
            loading = true
            error = null
            try {
                val (bytes, name) = withContext(Dispatchers.IO) { readDiffUriBytes(context, uri) }
                val needsPassword = withContext(Dispatchers.Default) {
                    FormatRegistry.requiresPasswordToImport(bytes, FormatRegistry.detectFormat(bytes, name))
                }
                loading = false
                if (needsPassword) {
                    passwordInput = ""
                    pendingPassword = PendingDiffDecode(bytes, name, slot)
                } else {
                    decode(bytes, name, slot, null)
                }
            } catch (e: Exception) {
                loading = false
                error = e.message ?: if (isZh) "无法读取该文件" else "Could not open file"
            }
        }
    }

    val leftPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pickUri(uri, 0)
    }
    val rightPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pickUri(uri, 1)
    }

    fun loadStagingInto(slot: Int) {
        if (staging.items.isEmpty()) return
        val label = staging.sources.firstOrNull()?.label ?: if (isZh) "当前工作台" else "Workbench"
        val fmt = staging.sources.firstOrNull()?.format ?: FormatId.MONICA_ZIP
        val bundle = VaultBundle(label, fmt, staging.items)
        if (slot == 0) {
            leftBundle = bundle
            leftSelected = emptySet()
        } else {
            rightBundle = bundle
            rightSelected = emptySet()
        }
        activePane = slot
    }

    val diff = remember(leftBundle, rightBundle) {
        val a = leftBundle
        val b = rightBundle
        if (a != null && b != null) VaultToolsEngine.diff(a.items, b.items) else null
    }

    val leftRows = remember(leftBundle, diff) {
        val items = leftBundle?.items.orEmpty()
        if (diff == null) {
            items.map { PaneItemRow(it, DiffStatus.SAME) }
        } else {
            val removedIds = diff.removed.map { it.id }.toSet()
            val changedByOlderId = diff.changed.associateBy { it.older.id }
            items.map { item ->
                val ch = changedByOlderId[item.id]
                when {
                    item.id in removedIds -> PaneItemRow(item, DiffStatus.REMOVED)
                    ch != null -> PaneItemRow(item, DiffStatus.CHANGED, counterpart = ch.newer, changedFields = ch.changedFields)
                    else -> PaneItemRow(item, DiffStatus.SAME)
                }
            }
        }
    }

    val rightRows = remember(rightBundle, diff) {
        val items = rightBundle?.items.orEmpty()
        if (diff == null) {
            items.map { PaneItemRow(it, DiffStatus.SAME) }
        } else {
            val addedIds = diff.added.map { it.id }.toSet()
            val changedByNewerId = diff.changed.associateBy { it.newer.id }
            items.map { item ->
                val ch = changedByNewerId[item.id]
                when {
                    item.id in addedIds -> PaneItemRow(item, DiffStatus.ADDED)
                    ch != null -> PaneItemRow(item, DiffStatus.CHANGED, counterpart = ch.older, changedFields = ch.changedFields)
                    else -> PaneItemRow(item, DiffStatus.SAME)
                }
            }
        }
    }

    val activeSelected = if (activePane == 0) leftSelected else rightSelected
    val activeBundle = if (activePane == 0) leftBundle else rightBundle
    val activeRows = if (activePane == 0) leftRows else rightRows

    fun stageItems(items: List<VaultItem>, label: String, format: FormatId) {
        if (items.isEmpty()) return
        StagingRepository.replaceWith(VaultBundle(label, format, items))
        onOpenWorkbench()
    }

    fun copySelectedToOtherPane() {
        val src = if (activePane == 0) leftBundle else rightBundle
        val dst = if (activePane == 0) rightBundle else leftBundle
        if (src == null || dst == null || activeSelected.isEmpty()) return
        val picked = src.items.filter { it.id in activeSelected }
        val merged = VaultToolsEngine.mergeCopyInto(dst.items, picked)
        val updatedDst = dst.copy(items = merged)
        if (activePane == 0) {
            rightBundle = updatedDst
            leftSelected = emptySet()
            transferNotice = if (isZh) "已复制 ${picked.size} 项到右栏" else "Copied ${picked.size} item(s) to right pane"
        } else {
            leftBundle = updatedDst
            rightSelected = emptySet()
            transferNotice = if (isZh) "已复制 ${picked.size} 项到左栏" else "Copied ${picked.size} item(s) to left pane"
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Header mirroring Monica DatabaseManagerScreen TopAppBar (dual-pane toggle + swap)
        ToolSubpageHeader(
            title = if (isZh) "备份差异对比" else "Backup diff",
            onBack = onBack,
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (leftBundle != null || rightBundle != null) {
                        IconButton(
                            onClick = {
                                val tmpB = leftBundle; leftBundle = rightBundle; rightBundle = tmpB
                                val tmpS = leftSelected; leftSelected = rightSelected; rightSelected = tmpS
                            },
                            enabled = !loading,
                            shapes = IconButtonDefaults.shapes()
                        ) {
                            Icon(
                                Icons.Rounded.SwapHoriz,
                                contentDescription = if (isZh) "交换左右备份" else "Swap panes"
                            )
                        }
                    }
                    IconButton(
                        onClick = { twoPanes = !twoPanes },
                        enabled = !loading,
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.testTag("diff-toggle-dual")
                    ) {
                        Icon(
                            if (twoPanes) Icons.Rounded.TableRows else Icons.Rounded.GridView,
                            contentDescription = if (isZh) "切换分屏/单栏" else "Toggle split view"
                        )
                    }
                }
            }
        )

        if (loading) LinearWavyProgressIndicator(Modifier.fillMaxWidth())

        error?.let { msg ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.weight(1f))
                    IconButton(onClick = { error = null }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }
        }

        // Monica-style Dual-Pane / Single-Pane Content Area
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val paneIndices = if (twoPanes) listOf(0, 1) else listOf(activePane)
            paneIndices.forEach { paneIdx ->
                val isLeft = paneIdx == 0
                val bundle = if (isLeft) leftBundle else rightBundle
                val rows = if (isLeft) leftRows else rightRows
                val query = if (isLeft) leftQuery else rightQuery
                val searchOpen = if (isLeft) leftSearchOpen else rightSearchOpen
                val desc = if (isLeft) leftDesc else rightDesc
                val selected = if (isLeft) leftSelected else rightSelected

                BackupDiffPane(
                    paneIndex = paneIdx,
                    bundle = bundle,
                    allRows = rows,
                    hasBoth = diff != null,
                    onlyDiffs = onlyDiffs,
                    compact = twoPanes,
                    active = activePane == paneIdx,
                    enabled = !loading,
                    query = query,
                    searchOpen = searchOpen,
                    descending = desc,
                    selectedIds = selected,
                    canLoadStaging = staging.items.isNotEmpty(),
                    isZh = isZh,
                    onActivate = { activePane = paneIdx },
                    onPickFile = { if (isLeft) leftPicker.launch(arrayOf("*/*")) else rightPicker.launch(arrayOf("*/*")) },
                    onUseStaging = { loadStagingInto(paneIdx) },
                    onQueryChange = { if (isLeft) leftQuery = it else rightQuery = it },
                    onToggleSearch = {
                        if (isLeft) {
                            leftSearchOpen = !leftSearchOpen
                            if (!leftSearchOpen) leftQuery = ""
                        } else {
                            rightSearchOpen = !rightSearchOpen
                            if (!rightSearchOpen) rightQuery = ""
                        }
                    },
                    onToggleSort = { if (isLeft) leftDesc = !leftDesc else rightDesc = !rightDesc },
                    onToggleSelect = { id ->
                        if (isLeft) leftSelected = if (id in leftSelected) leftSelected - id else leftSelected + id
                        else rightSelected = if (id in rightSelected) rightSelected - id else rightSelected + id
                    },
                    onSelectIds = { ids ->
                        if (isLeft) leftSelected = ids else rightSelected = ids
                    },
                    onOpenDetail = { row -> detailTarget = DiffDetailTarget(paneIdx, row) },
                    onStageWholePane = {
                        bundle?.let { b -> stageItems(b.items, b.sourceLabel, b.sourceFormat) }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Monica-style Bottom Action Bar
        BackupDiffActionBar(
            activePane = activePane,
            dual = twoPanes,
            diff = diff,
            onlyDiffs = onlyDiffs,
            selectedCount = activeSelected.size,
            canCopyAcross = leftBundle != null && rightBundle != null,
            transferNotice = transferNotice,
            busy = loading,
            isZh = isZh,
            onToggleOnlyDiffs = { onlyDiffs = !onlyDiffs; transferNotice = null },
            onSwitchPane = { activePane = 1 - activePane; transferNotice = null },
            onPickActive = {
                transferNotice = null
                if (activePane == 0) leftPicker.launch(arrayOf("*/*"))
                else rightPicker.launch(arrayOf("*/*"))
            },
            onCopyAcross = ::copySelectedToOtherPane,
            onStageLosslessMerge = {
                val a = leftBundle ?: return@BackupDiffActionBar
                val b = rightBundle ?: return@BackupDiffActionBar
                val merged = VaultToolsEngine.mergeLossless(a.items, b.items)
                stageItems(
                    merged,
                    if (isZh) "双库无损合并 (${merged.size})" else "Merged backup (${merged.size})",
                    b.sourceFormat
                )
            },
            onStageSelected = {
                val bundle = activeBundle ?: return@BackupDiffActionBar
                val picked = bundle.items.filter { it.id in activeSelected }
                stageItems(
                    picked,
                    if (isZh) "对比已选 (${picked.size})" else "Diff selected (${picked.size})",
                    bundle.sourceFormat
                )
            },
            onSelectAllDiffs = {
                val ids = activeRows.filter { it.status != DiffStatus.SAME }.map { it.item.id }.toSet()
                if (activePane == 0) leftSelected = ids else rightSelected = ids
            },
            onClearSelection = {
                if (activePane == 0) leftSelected = emptySet() else rightSelected = emptySet()
            }
        )
    }

    detailTarget?.let { target ->
        val isSelected = target.row.item.id in (if (target.paneIndex == 0) leftSelected else rightSelected)
        DiffDetailSheet(
            target = target,
            selected = isSelected,
            isZh = isZh,
            onToggleSelect = {
                val id = target.row.item.id
                if (target.paneIndex == 0) leftSelected = if (id in leftSelected) leftSelected - id else leftSelected + id
                else rightSelected = if (id in rightSelected) rightSelected - id else rightSelected + id
            },
            onStageSingle = { item ->
                val fmt = (if (target.paneIndex == 0) leftBundle else rightBundle)?.sourceFormat ?: FormatId.MONICA_ZIP
                detailTarget = null
                stageItems(listOf(item), item.title.ifBlank { "1 item" }, fmt)
            },
            onDismiss = { detailTarget = null }
        )
    }

    pendingPassword?.let { pending ->
        DiffPasswordDialog(
            title = pending.fileName,
            password = passwordInput,
            isZh = isZh,
            onPasswordChange = { passwordInput = it },
            onConfirm = {
                val pwd = passwordInput
                pendingPassword = null
                decode(pending.bytes, pending.fileName, pending.targetSlot, pwd)
            },
            onDismiss = {
                pending.bytes.fill(0)
                pendingPassword = null
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BackupDiffPane(
    paneIndex: Int,
    bundle: VaultBundle?,
    allRows: List<PaneItemRow>,
    hasBoth: Boolean,
    onlyDiffs: Boolean,
    compact: Boolean,
    active: Boolean,
    enabled: Boolean,
    query: String,
    searchOpen: Boolean,
    descending: Boolean,
    selectedIds: Set<String>,
    canLoadStaging: Boolean,
    isZh: Boolean,
    onActivate: () -> Unit,
    onPickFile: () -> Unit,
    onUseStaging: () -> Unit,
    onQueryChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onToggleSort: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectIds: (Set<String>) -> Unit,
    onOpenDetail: (PaneItemRow) -> Unit,
    onStageWholePane: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activate by rememberUpdatedState(onActivate)
    val isLeft = paneIndex == 0
    val placeholderTitle = if (isLeft) {
        if (isZh) "左 · 旧备份" else "Left · Older"
    } else {
        if (isZh) "右 · 新备份" else "Right · Newer"
    }

    val visible = remember(allRows, hasBoth, onlyDiffs, query, descending) {
        val q = query.trim()
        allRows
            .filter { row ->
                (!hasBoth || !onlyDiffs || row.status != DiffStatus.SAME) &&
                    (q.isEmpty() ||
                        row.item.title.contains(q, true) ||
                        row.item.username.contains(q, true) ||
                        row.item.folder.contains(q, true) ||
                        row.item.tags.any { it.contains(q, true) } ||
                        row.item.urls.any { it.contains(q, true) })
            }
            .sortedWith(
                compareBy<PaneItemRow> {
                    when (it.status) {
                        DiffStatus.ADDED, DiffStatus.REMOVED -> 0
                        DiffStatus.CHANGED -> 1
                        DiffStatus.SAME -> 2
                    }
                }.thenComparator { a, b ->
                    val cmp = a.item.title.lowercase(Locale.ROOT).compareTo(b.item.title.lowercase(Locale.ROOT))
                    if (descending) -cmp else cmp
                }
            )
    }

    val diffCount = remember(allRows) { allRows.count { it.status != DiffStatus.SAME } }
    val listState = rememberLazyListState()
    val selecting = selectedIds.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxHeight()
            .testTag("diff-pane-$paneIndex")
            .pointerInput(enabled) {
                if (enabled) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        activate()
                    }
                }
            },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Monica DatabaseManagerPaneContent-style header card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (active && compact) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth().testTag("diff-header-$paneIndex"),
            enabled = enabled,
            onClick = {
                onActivate()
                if (bundle == null) onPickFile()
            }
        ) {
            Row(
                Modifier.heightIn(min = if (compact) 42.dp else 48.dp).padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                    Text(
                        text = bundle?.sourceLabel ?: placeholderTitle,
                        fontSize = if (compact) 13.sp else 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (active && compact) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onSurface
                    )
                    bundle?.let {
                        Text(
                            text = "${it.items.size} · ${it.sourceFormat.shortBadge}",
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Box {
                    var menu by remember { mutableStateOf(false) }
                    IconButton(onClick = { onActivate(); menu = true }, enabled = enabled, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(if (isZh) "打开 / 更换备份" else "Open / change backup") },
                            onClick = { menu = false; onPickFile() }
                        )
                        if (canLoadStaging) {
                            DropdownMenuItem(
                                text = { Text(if (isZh) "载入工作台当前备份" else "Use workbench backup") },
                                onClick = { menu = false; onUseStaging() }
                            )
                        }
                        if (bundle != null) {
                            DropdownMenuItem(
                                text = { Text(if (isZh) "搜索" else "Search") },
                                onClick = { menu = false; onToggleSearch() }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isZh) "全选可见项" else "Select visible") },
                                onClick = { menu = false; onSelectIds(visible.map { it.item.id }.toSet()) }
                            )
                            DropdownMenuItem(
                                text = { Text(if (descending) (if (isZh) "按名称正序" else "Sort A-Z") else (if (isZh) "按名称倒序" else "Sort Z-A")) },
                                onClick = { menu = false; onToggleSort() }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isZh) "将本栏导入工作台导出" else "Stage this pane for export") },
                                onClick = { menu = false; onStageWholePane() }
                            )
                            if (selecting) {
                                DropdownMenuItem(
                                    text = { Text(if (isZh) "取消选择" else "Clear selection") },
                                    onClick = { menu = false; onSelectIds(emptySet()) }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (bundle == null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier.padding(if (compact) 12.dp else 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(if (compact) 28.dp else 36.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (isLeft) (if (isZh) "打开旧备份" else "Open older")
                            else (if (isZh) "打开新备份" else "Open newer"),
                            style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        FilledTonalButton(
                            onClick = { onActivate(); onPickFile() },
                            enabled = enabled,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isZh) "选文件" else "Pick", maxLines = 1, fontSize = if (compact) 12.sp else 14.sp)
                        }
                        if (canLoadStaging) {
                            TextButton(
                                onClick = { onActivate(); onUseStaging() },
                                enabled = enabled,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    if (isZh) "用工作台" else "Use staged",
                                    fontSize = if (compact) 11.sp else 13.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
            return
        }

        // Compact stats + quick search / select-all bar (Monica DatabaseManagerPaneContent rhythm)
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val summary = when {
                selecting -> if (isZh) "已选 ${selectedIds.size} / ${visible.size}" else "✓ ${selectedIds.size} / ${visible.size}"
                hasBoth -> if (isZh) "显示 ${visible.size} · 差异 $diffCount" else "${visible.size} · Δ $diffCount"
                else -> if (isZh) "共 ${visible.size} 条" else "${visible.size} items"
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { onActivate(); onToggleSearch() }, enabled = enabled, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            IconButton(
                onClick = {
                    onActivate()
                    val visibleIds = visible.map { it.item.id }.toSet()
                    onSelectIds(if (selectedIds == visibleIds) emptySet() else visibleIds)
                },
                enabled = enabled && visible.isNotEmpty(),
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }

        if (searchOpen) {
            OutlinedTextField(
                value = query,
                onValueChange = { onActivate(); onQueryChange(it) },
                singleLine = true,
                enabled = enabled,
                shape = RoundedCornerShape(16.dp),
                placeholder = { Text(if (isZh) "筛选..." else "Filter...", fontSize = 12.sp) },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Monica segmented LazyColumn
        LazyColumn(
            state = listState,
            userScrollEnabled = enabled,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .testTag("diff-list-$paneIndex"),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            if (visible.isEmpty()) {
                item("empty") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (hasBoth && onlyDiffs && query.isBlank()) {
                                if (isZh) "此栏无差异项" else "No differences"
                            } else {
                                if (isZh) "无匹配条目" else "No matches"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(visible, key = { _, r -> "${paneIndex}_${r.item.id}" }) { position, row ->
                    val isSelected = row.item.id in selectedIds
                    val shape = settingsSectionItemShape(position, visible.size)
                    val rowBg = when {
                        isSelected -> MaterialTheme.colorScheme.secondaryContainer
                        row.status == DiffStatus.ADDED -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
                        row.status == DiffStatus.REMOVED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.32f)
                        row.status == DiffStatus.CHANGED -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.28f)
                        else -> MaterialTheme.colorScheme.surfaceContainerLow
                    }
                    val badgeText = when (row.status) {
                        DiffStatus.ADDED -> if (isZh) "+ 新增" else "+ New"
                        DiffStatus.REMOVED -> if (isZh) "- 仅旧有" else "- Old"
                        DiffStatus.CHANGED -> {
                            val fields = row.changedFields.take(2).map { VaultToolsEngine.friendlyFieldName(it, isZh) }
                            "~ " + fields.joinToString("、")
                        }
                        DiffStatus.SAME -> ""
                    }
                    val accentColor = when (row.status) {
                        DiffStatus.ADDED, DiffStatus.CHANGED -> MaterialTheme.colorScheme.primary
                        DiffStatus.REMOVED -> MaterialTheme.colorScheme.error
                        DiffStatus.SAME -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Surface(
                        shape = shape,
                        color = rowBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .combinedClickable(
                                enabled = enabled,
                                onLongClick = { onActivate(); onToggleSelect(row.item.id) },
                                onClick = {
                                    onActivate()
                                    if (selecting) onToggleSelect(row.item.id) else onOpenDetail(row)
                                }
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = if (compact) 54.dp else 62.dp)
                                .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp)
                        ) {
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.Description,
                                contentDescription = null,
                                modifier = Modifier.size(if (compact) 18.dp else 22.dp),
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else accentColor
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = row.item.title.ifBlank { row.item.username.ifBlank { if (isZh) "无标题" else "Untitled" } },
                                    fontSize = if (compact) 12.sp else 15.sp,
                                    lineHeight = if (compact) 16.sp else 20.sp,
                                    fontWeight = if (row.status != DiffStatus.SAME) FontWeight.Medium else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sub = badgeText.ifBlank {
                                    row.item.username.ifBlank {
                                        row.item.urls.firstOrNull()?.let(VaultToolsEngine::normalizeHost).orEmpty()
                                    }
                                }
                                if (sub.isNotBlank()) {
                                    Text(
                                        text = sub,
                                        fontSize = if (compact) 10.sp else 12.sp,
                                        lineHeight = if (compact) 14.sp else 16.sp,
                                        color = if (badgeText.isNotBlank()) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupDiffActionBar(
    activePane: Int,
    dual: Boolean,
    diff: VaultDiffResult?,
    onlyDiffs: Boolean,
    selectedCount: Int,
    canCopyAcross: Boolean,
    transferNotice: String?,
    busy: Boolean,
    isZh: Boolean,
    onToggleOnlyDiffs: () -> Unit,
    onSwitchPane: () -> Unit,
    onPickActive: () -> Unit,
    onCopyAcross: () -> Unit,
    onStageLosslessMerge: () -> Unit,
    onStageSelected: () -> Unit,
    onSelectAllDiffs: () -> Unit,
    onClearSelection: () -> Unit
) {
    val side = if (activePane == 0) (if (isZh) "左栏（旧）" else "Left (old)") else (if (isZh) "右栏（新）" else "Right (new)")
    val copyLabel = if (activePane == 0) (if (isZh) "复制到右栏" else "Copy →") else (if (isZh) "复制到左栏" else "← Copy")

    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth().testTag("diff-action-bar")) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            val statusText = when {
                selectedCount > 0 -> if (isZh) "$side · 已选 $selectedCount 项（可跨栏复制或导入导出）" else "$side · $selectedCount selected"
                transferNotice != null -> transferNotice
                diff != null -> if (isZh) {
                    "新增 +${diff.added.size} · 修改 ~${diff.changed.size} · 仅旧有 -${diff.removed.size} · 一致 ${diff.unchangedCount}"
                } else {
                    "+${diff.added.size} added · ~${diff.changed.size} changed · -${diff.removed.size} old · ${diff.unchangedCount} same"
                }
                else -> if (isZh) "$side · 打开左右两份备份即可自动分屏对比" else "$side · Open two backups to compare side by side"
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium,
                color = if (transferNotice != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                @Composable
                fun barAction(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
                    TextButton(
                        onClick = onClick,
                        enabled = enabled && !busy,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                        contentPadding = PaddingValues(2.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(icon, label, Modifier.size(19.dp))
                            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                if (selectedCount > 0) {
                    if (canCopyAcross) {
                        barAction(Icons.Filled.ContentCopy, copyLabel, true, onCopyAcross)
                    }
                    barAction(
                        Icons.Rounded.SaveAlt,
                        if (isZh) "导入($selectedCount)" else "Stage ($selectedCount)",
                        true,
                        onStageSelected
                    )
                    barAction(
                        Icons.Rounded.Checklist,
                        if (isZh) "全选差异" else "All diffs",
                        diff != null,
                        onSelectAllDiffs
                    )
                    barAction(
                        Icons.Rounded.Close,
                        if (isZh) "取消" else "Clear",
                        true,
                        onClearSelection
                    )
                } else {
                    barAction(
                        if (onlyDiffs) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        if (onlyDiffs) (if (isZh) "仅看差异" else "Diffs only") else (if (isZh) "显示全部" else "Show all"),
                        diff != null,
                        onToggleOnlyDiffs
                    )
                    barAction(
                        Icons.Rounded.SwapHoriz,
                        if (dual) (if (isZh) "切焦点" else "Focus") else (if (activePane == 0) (if (isZh) "看右栏" else "Right") else (if (isZh) "看左栏" else "Left")),
                        true,
                        onSwitchPane
                    )
                    barAction(
                        Icons.Rounded.FolderOpen,
                        if (isZh) "选文件" else "Open",
                        true,
                        onPickActive
                    )
                    barAction(
                        Icons.Rounded.Add,
                        if (isZh) "合并双库" else "Merge both",
                        diff != null,
                        onStageLosslessMerge
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiffDetailSheet(
    target: DiffDetailTarget,
    selected: Boolean,
    isZh: Boolean,
    onToggleSelect: () -> Unit,
    onStageSingle: (VaultItem) -> Unit,
    onDismiss: () -> Unit
) {
    val row = target.row
    val leftItem = if (target.paneIndex == 0) row.item else row.counterpart
    val rightItem = if (target.paneIndex == 1) row.item else row.counterpart
    var showPasswords by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = row.item.title.ifBlank { if (isZh) "条目详情对比" else "Item diff detail" },
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { showPasswords = !showPasswords }) {
                    Icon(if (showPasswords) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = null)
                }
            }

            if (row.status == DiffStatus.CHANGED && leftItem != null && rightItem != null) {
                DiffFieldCompareRow(if (isZh) "账号" else "Username", leftItem.username, rightItem.username, isZh)
                DiffFieldCompareRow(
                    if (isZh) "密码" else "Password",
                    if (showPasswords) leftItem.password else maskSecret(leftItem.password),
                    if (showPasswords) rightItem.password else maskSecret(rightItem.password),
                    isZh,
                    mono = true,
                    changed = leftItem.password != rightItem.password
                )
                DiffFieldCompareRow(if (isZh) "网址" else "URL", leftItem.urls.joinToString("\n"), rightItem.urls.joinToString("\n"), isZh)
                DiffFieldCompareRow(if (isZh) "分组" else "Folder", leftItem.folder, rightItem.folder, isZh)
                DiffFieldCompareRow(if (isZh) "标签" else "Tags", leftItem.tags.joinToString(", "), rightItem.tags.joinToString(", "), isZh)
                DiffFieldCompareRow(if (isZh) "备注" else "Notes", leftItem.notes, rightItem.notes, isZh)
            } else {
                val item = row.item
                val tag = when (row.status) {
                    DiffStatus.ADDED -> if (isZh) "仅存在于新备份（右侧）" else "Added in newer backup"
                    DiffStatus.REMOVED -> if (isZh) "仅存在于旧备份（左侧）" else "Only in older backup"
                    else -> if (isZh) "两份备份一致" else "Unchanged across backups"
                }
                Text(tag, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                if (item.username.isNotBlank()) SingleFieldRow(if (isZh) "账号" else "Username", item.username)
                if (item.password.isNotBlank()) SingleFieldRow(if (isZh) "密码" else "Password", if (showPasswords) item.password else maskSecret(item.password), mono = true)
                if (item.urls.isNotEmpty()) SingleFieldRow(if (isZh) "网址" else "URL", item.urls.joinToString("\n"))
                if (item.folder.isNotBlank()) SingleFieldRow(if (isZh) "分组" else "Folder", item.folder)
                if (item.totp != null) SingleFieldRow("2FA", item.totp.issuer.ifBlank { "TOTP" })
            }

            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    onClick = { onToggleSelect(); onDismiss() },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (selected) (if (isZh) "取消勾选" else "Unselect") else (if (isZh) "勾选此项" else "Select"))
                }
                Button(
                    onClick = { onStageSingle(row.item) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isZh) "单独导入工作台" else "Stage item")
                }
            }
        }
    }
}

@Composable
private fun DiffFieldCompareRow(
    label: String,
    oldVal: String,
    newVal: String,
    isZh: Boolean,
    mono: Boolean = false,
    changed: Boolean = oldVal != newVal
) {
    if (oldVal.isBlank() && newVal.isBlank()) return
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (changed) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)
        else MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = if (changed) "$label · ${if (isZh) "已变更" else "Changed"}" else label,
                style = MaterialTheme.typography.labelMedium,
                color = if (changed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            val style = if (mono) MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
            else MaterialTheme.typography.bodySmall
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(if (isZh) "旧" else "Old", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    Text(oldVal.ifBlank { "—" }, style = style)
                }
                Column(Modifier.weight(1f)) {
                    Text(if (isZh) "新" else "New", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(newVal.ifBlank { "—" }, style = style)
                }
            }
        }
    }
}

@Composable
private fun SingleFieldRow(label: String, value: String, mono: Boolean = false) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = if (mono) MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
            else MaterialTheme.typography.bodyMedium
        )
        HorizontalDivider(Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    }
}

private fun maskSecret(s: String): String = if (s.isEmpty()) "" else "•".repeat(s.length.coerceIn(6, 14))

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiffPasswordDialog(
    title: String,
    password: String,
    isZh: Boolean,
    onPasswordChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(if (isZh) "输入备份密码" else "Backup password", style = MaterialTheme.typography.titleLargeEmphasized) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                OutlinedTextField(
                    value = password,
                    onValueChange = onPasswordChange,
                    label = { Text(if (isZh) "密码" else "Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, shapes = ButtonDefaults.shapes()) {
                Text(if (isZh) "继续" else "Continue")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (isZh) "取消" else "Cancel") }
        }
    )
}

private fun readDiffUriBytes(context: Context, uri: Uri): Pair<ByteArray, String> {
    var name = "backup"
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) name = c.getString(0)?.takeIf(String::isNotBlank) ?: name
    }
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: error("Unable to open file")
    return bytes to name
}
