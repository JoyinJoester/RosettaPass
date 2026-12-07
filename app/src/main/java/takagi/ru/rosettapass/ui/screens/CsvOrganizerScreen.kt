package takagi.ru.rosettapass.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import takagi.ru.rosettapass.codec.csv.CsvColumn
import takagi.ru.rosettapass.codec.csv.CsvMapping
import takagi.ru.rosettapass.codec.csv.CustomCsv
import takagi.ru.rosettapass.codec.cxf.CredentialExchangeRegistrar
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.model.VaultBundle
import takagi.ru.rosettapass.model.VaultItem
import takagi.ru.rosettapass.state.CsvOrganizerEngine
import takagi.ru.rosettapass.state.CsvVaultStore
import takagi.ru.rosettapass.state.SavedCsvVaultSummary
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.state.VaultToolsEngine
import takagi.ru.rosettapass.ui.components.ExpressiveShapeIcon
import takagi.ru.rosettapass.ui.components.ItemEditor
import takagi.ru.rosettapass.ui.icons.filled.ContentPaste
import takagi.ru.rosettapass.ui.icons.rounded.FolderOpen
import takagi.ru.rosettapass.ui.icons.rounded.SaveAlt
import takagi.ru.rosettapass.ui.icons.rounded.SwapHoriz
import takagi.ru.rosettapass.ui.icons.rounded.TableChart
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private data class PendingRawCsv(
    val fileName: String,
    val bytes: ByteArray,
    val mapping: CsvMapping
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun CsvOrganizerToolPage(
    staging: StagingRepository.StagingState,
    isZh: Boolean,
    onBack: () -> Unit,
    onOpenWorkbench: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { CsvVaultStore.forContext(context) }

    var summaries by remember { mutableStateOf<List<SavedCsvVaultSummary>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    // Active editor state (null => Library view)
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var activeVaultId by rememberSaveable { mutableStateOf<String?>(null) }
    var vaultName by rememberSaveable { mutableStateOf("") }
    var items by remember { mutableStateOf<List<VaultItem>>(emptyList()) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var editingItem by remember { mutableStateOf<VaultItem?>(null) }
    var showBatchFolderDialog by remember { mutableStateOf(false) }
    var batchFolderInput by remember { mutableStateOf("") }

    // Import dialogs
    var pendingRawCsv by remember { mutableStateOf<PendingRawCsv?>(null) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }

    // CXF Monica Handoff Dialog
    var cxfReadySummary by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var cxfRegError by remember { mutableStateOf<String?>(null) }
    var deleteConfirmId by remember { mutableStateOf<SavedCsvVaultSummary?>(null) }

    fun reloadSummaries() {
        scope.launch {
            summaries = withContext(Dispatchers.IO) { store.listSummaries() }
        }
    }

    LaunchedEffect(Unit) { reloadSummaries() }

    BackHandler(editorOpen || pendingRawCsv != null) {
        when {
            pendingRawCsv != null -> {
                pendingRawCsv?.bytes?.fill(0)
                pendingRawCsv = null
            }
            editorOpen -> {
                editorOpen = false
                notice = null
                error = null
            }
        }
    }

    fun startRawCsvMapping(name: String, bytes: ByteArray) {
        scope.launch {
            busy = true; error = null; notice = null
            try {
                val suggested = withContext(Dispatchers.Default) {
                    CsvOrganizerEngine.suggestedMapping(bytes)
                }
                pendingRawCsv = PendingRawCsv(name, bytes, suggested)
            } catch (e: Exception) {
                bytes.fill(0)
                error = e.message ?: if (isZh) "无法解析该 CSV 文件" else "Failed to read CSV"
            } finally {
                busy = false
            }
        }
    }

    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true; error = null
            try {
                val (bytes, name) = withContext(Dispatchers.IO) { readCsvUri(context, uri) }
                busy = false
                startRawCsvMapping(name, bytes)
            } catch (e: Exception) {
                busy = false
                error = e.message ?: if (isZh) "无法读取文件" else "Could not open file"
            }
        }
    }

    fun prepareCxfForMonica(targetName: String, targetItems: List<VaultItem>, saveId: String?) {
        if (targetItems.isEmpty()) return
        scope.launch {
            busy = true; error = null; cxfRegError = null
            try {
                val saved = withContext(Dispatchers.IO) {
                    store.saveVault(targetName, targetItems, existingId = saveId, markCxfReady = true)
                }
                activeVaultId = saved.id
                StagingRepository.replaceWith(
                    VaultBundle(
                        sourceLabel = saved.name,
                        sourceFormat = FormatId.CHROME_CSV,
                        items = targetItems
                    )
                )
                val reg = CredentialExchangeRegistrar.register(context, subtitleOverride = "${saved.name} (${targetItems.size})")
                if (reg.isFailure) {
                    cxfRegError = reg.exceptionOrNull()?.message
                }
                summaries = withContext(Dispatchers.IO) { store.listSummaries() }
                cxfReadySummary = saved.name to targetItems.size
            } catch (e: Exception) {
                error = e.message ?: if (isZh) "保存或准备 CXF 失败" else "Failed to prepare CXF export"
            } finally {
                busy = false
            }
        }
    }

    fun openSavedVault(summary: SavedCsvVaultSummary, launchCxfAfter: Boolean = false) {
        scope.launch {
            busy = true; error = null; notice = null
            try {
                val loaded = withContext(Dispatchers.IO) { store.loadVault(summary.id) }
                if (loaded == null) {
                    error = if (isZh) "读取已存 CSV 库失败" else "Could not load saved CSV vault"
                } else if (launchCxfAfter) {
                    busy = false
                    prepareCxfForMonica(loaded.name, loaded.items, loaded.id)
                    return@launch
                } else {
                    activeVaultId = loaded.id
                    vaultName = loaded.name
                    items = loaded.items
                    searchQuery = ""
                    editorOpen = true
                }
            } catch (e: Exception) {
                error = e.message
            } finally {
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ToolSubpageHeader(
            title = when {
                pendingRawCsv != null -> if (isZh) "CSV 列映射" else "CSV columns"
                editorOpen -> if (isZh) "CSV 整理工作台" else "CSV organizer"
                else -> if (isZh) "CSV 整理与 CXF 导入" else "CSV organizer & CXF"
            },
            onBack = {
                when {
                    pendingRawCsv != null -> {
                        pendingRawCsv?.bytes?.fill(0)
                        pendingRawCsv = null
                    }
                    editorOpen -> {
                        editorOpen = false
                        notice = null
                        error = null
                    }
                    else -> onBack()
                }
            }
        )

        if (busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth())

        error?.let { msg ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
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

        notice?.let { msg ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.weight(1f))
                }
            }
        }

        when {
            pendingRawCsv != null -> {
                val pending = pendingRawCsv!!
                CsvInlineMappingView(
                    pending = pending,
                    isZh = isZh,
                    onUpdateMapping = { next -> pendingRawCsv = pending.copy(mapping = next) },
                    onConfirm = {
                        scope.launch {
                            busy = true; error = null
                            try {
                                val bundle = withContext(Dispatchers.Default) {
                                    CustomCsv.import(pending.bytes, pending.fileName, pending.mapping)
                                }
                                pending.bytes.fill(0)
                                pendingRawCsv = null
                                activeVaultId = null
                                vaultName = pending.fileName.substringBeforeLast('.')
                                items = bundle.items
                                searchQuery = ""
                                editorOpen = true
                                notice = if (isZh) "已导入 ${bundle.items.size} 条记录，可继续清洗或加密保存" else "Imported ${bundle.items.size} items"
                            } catch (e: Exception) {
                                error = e.message
                            } finally {
                                busy = false
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            editorOpen -> {
                val filtered = remember(items, searchQuery) {
                    val q = searchQuery.trim()
                    if (q.isEmpty()) items else items.filter { item ->
                        item.title.contains(q, true) ||
                            item.username.contains(q, true) ||
                            item.folder.contains(q, true) ||
                            item.urls.any { it.contains(q, true) }
                    }
                }

                Column(Modifier.weight(1f).fillMaxWidth()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        LazyColumn(
                            modifier = Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 20.dp),
                            contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item(key = "name_and_tools") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = vaultName,
                                        onValueChange = { vaultName = it },
                                        label = { Text(if (isZh) "整理库名称（用于本地加密存储与 CXF 识别）" else "Vault name") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.fillMaxWidth().testTag("csv-vault-name")
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        AssistChip(
                                            onClick = {
                                                val res = VaultToolsEngine.deduplicate(items, removeEmptyLogins = true, cleanUrls = true)
                                                items = res.items
                                                notice = if (isZh) "去重 ${res.removedDuplicates} 条、清理空项 ${res.removedEmpty} 条" else "Removed ${res.removedDuplicates} dups & ${res.removedEmpty} empty"
                                            },
                                            label = { Text(if (isZh) "一键去重" else "Deduplicate") },
                                            shape = CircleShape
                                        )
                                        AssistChip(
                                            onClick = {
                                                val res = VaultToolsEngine.organizeBatch(items, simplifyUrls = true, beautifyTitles = true)
                                                items = res.items
                                                notice = if (isZh) "精简网址 ${res.simplifiedUrls} 条、美化标题 ${res.beautifiedTitles} 条" else "Cleaned ${res.simplifiedUrls} URLs & ${res.beautifiedTitles} titles"
                                            },
                                            label = { Text(if (isZh) "整理网址与标题" else "Clean URLs/titles") },
                                            shape = CircleShape
                                        )
                                        AssistChip(
                                            onClick = { batchFolderInput = ""; showBatchFolderDialog = true },
                                            label = { Text(if (isZh) "批量设分组" else "Set folder") },
                                            shape = CircleShape
                                        )
                                        AssistChip(
                                            onClick = {
                                                val fresh = VaultItem(
                                                    id = UUID.randomUUID().toString(),
                                                    type = ItemType.LOGIN,
                                                    title = ""
                                                )
                                                items = listOf(fresh) + items
                                                editingItem = fresh
                                            },
                                            leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(16.dp)) },
                                            label = { Text(if (isZh) "新增一条" else "Add row") },
                                            shape = CircleShape
                                        )
                                    }
                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        placeholder = { Text(if (isZh) "搜索 ${items.size} 条记录..." else "Search ${items.size} rows...", maxLines = 1) },
                                        leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(18.dp)) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            if (filtered.isEmpty()) {
                                item(key = "empty_rows") {
                                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                        Text(
                                            text = if (isZh) "暂无记录，点击上方「新增一条」或返回导入 CSV。" else "No records yet.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.fillMaxWidth().padding(18.dp)
                                        )
                                    }
                                }
                            } else {
                                itemsIndexed(filtered, key = { _, item -> item.id }) { idx, item ->
                                    val shape = settingsSectionItemShape(idx, filtered.size)
                                    Surface(
                                        onClick = { editingItem = item },
                                        shape = shape,
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier.fillMaxWidth().clip(shape)
                                    ) {
                                        Row(
                                            Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = item.title.ifBlank { if (isZh) "无标题" else "Untitled" },
                                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val sub = buildList {
                                                    if (item.username.isNotBlank()) add(item.username)
                                                    item.urls.firstOrNull()?.let(VaultToolsEngine::normalizeHost)?.takeIf(String::isNotBlank)?.let(::add)
                                                    if (item.folder.isNotBlank()) add(item.folder)
                                                    if (item.totp != null) add("2FA")
                                                }.joinToString(" · ")
                                                if (sub.isNotBlank()) {
                                                    Text(
                                                        text = sub,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            IconButton(onClick = { editingItem = item }, modifier = Modifier.size(36.dp)) {
                                                Icon(Icons.Rounded.Edit, contentDescription = if (isZh) "编辑" else "Edit", modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(
                                                onClick = { items = items.filterNot { it.id == item.id } },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(Icons.Rounded.Delete, contentDescription = if (isZh) "删除" else "Delete", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Bottom bar: Save Encrypted + Prepare CXF Import to Monica
                    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    scope.launch {
                                        busy = true; error = null
                                        try {
                                            val saved = withContext(Dispatchers.IO) {
                                                store.saveVault(vaultName.ifBlank { "CSV Vault" }, items, existingId = activeVaultId)
                                            }
                                            activeVaultId = saved.id
                                            summaries = withContext(Dispatchers.IO) { store.listSummaries() }
                                            notice = if (isZh) "已使用系统密钥加密保存「${saved.name}」（${saved.itemCount} 条）" else "Encrypted & saved '${saved.name}' (${saved.itemCount})"
                                        } catch (e: Exception) {
                                            error = e.message
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                enabled = !busy && items.isNotEmpty(),
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Rounded.SaveAlt, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isZh) "加密保存" else "Save", maxLines = 1)
                            }
                            Button(
                                onClick = { prepareCxfForMonica(vaultName.ifBlank { "CSV Vault" }, items, activeVaultId) },
                                enabled = !busy && items.isNotEmpty(),
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.weight(1.35f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Rounded.SwapHoriz, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isZh) "CXF 导入 Monica" else "CXF to Monica", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            else -> {
                // Library Home View
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 20.dp),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(key = "import_actions") {
                            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = if (isZh) "导入或新建 CSV 整理库" else "Import or create a CSV vault",
                                        style = MaterialTheme.typography.titleSmallEmphasized
                                    )
                                    Text(
                                        text = if (isZh) "自动识别编码、分隔符与列映射；支持系统硬件密钥加密存储，随时通过 CXF 直接导入 MonicaPass。"
                                        else "Auto-detects encoding, delimiter & columns; stores encrypted via Android Keystore for direct CXF import into MonicaPass.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { csvPicker.launch(arrayOf("text/*", "application/csv", "*/*")) },
                                            enabled = !busy,
                                            shapes = ButtonDefaults.shapes(),
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (isZh) "打开 CSV" else "Open CSV", maxLines = 1)
                                        }
                                        FilledTonalButton(
                                            onClick = { pasteText = ""; showPasteDialog = true },
                                            enabled = !busy,
                                            shapes = ButtonDefaults.shapes(),
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Filled.ContentPaste, null, Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (isZh) "粘贴表格" else "Paste CSV", maxLines = 1)
                                        }
                                    }
                                    if (staging.items.isNotEmpty()) {
                                        OutlinedButton(
                                            onClick = {
                                                activeVaultId = null
                                                vaultName = staging.sources.firstOrNull()?.label?.substringBeforeLast('.') ?: (if (isZh) "工作台整理" else "Workbench CSV")
                                                items = staging.items
                                                searchQuery = ""
                                                editorOpen = true
                                            },
                                            shapes = ButtonDefaults.shapes(),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(if (isZh) "从当前工作台载入 (${staging.items.size} 条)" else "Load from workbench (${staging.items.size})")
                                        }
                                    }
                                }
                            }
                        }

                        if (summaries.isEmpty()) {
                            item(key = "empty_store") {
                                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                    Column(
                                        Modifier.fillMaxWidth().padding(22.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        ExpressiveShapeIcon(
                                            icon = Icons.Rounded.TableChart,
                                            restingShape = MaterialShapes.Cookie6Sided,
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            size = 48.dp
                                        )
                                        Text(
                                            text = if (isZh) "暂无本地加密存储的 CSV 整理库" else "No saved CSV vaults yet",
                                            style = MaterialTheme.typography.titleSmallEmphasized
                                        )
                                        Text(
                                            text = if (isZh) "导入整理后点击「加密保存」或「CXF 导入 Monica」，即使切换应用被系统回收也能在 CXF 传输页直接读取。"
                                            else "Save organized CSV vaults encrypted on-device so MonicaPass can import them anytime via Android CXF.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            item(key = "saved_hdr") {
                                Text(
                                    text = if (isZh) "已加密存储的 CSV 库（${summaries.size}）" else "Saved encrypted CSV vaults (${summaries.size})",
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                                )
                            }
                            itemsIndexed(summaries, key = { _, s -> s.id }) { idx, summary ->
                                val shape = settingsSectionItemShape(idx, summaries.size)
                                val timeStr = remember(summary.updatedAt) {
                                    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(summary.updatedAt))
                                }
                                Surface(
                                    onClick = { openSavedVault(summary) },
                                    shape = shape,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth().clip(shape)
                                ) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Text(
                                                        text = summary.name,
                                                        style = MaterialTheme.typography.titleSmallEmphasized,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    if (summary.cxfReady) {
                                                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                                                            Text(
                                                                text = if (isZh) "CXF 就绪" else "CXF ready",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                Text(
                                                    text = buildString {
                                                        append(if (isZh) "${summary.itemCount} 条记录" else "${summary.itemCount} items")
                                                        if (summary.totpCount > 0) append(" · ${summary.totpCount} 2FA")
                                                        append(" · $timeStr")
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            IconButton(onClick = { deleteConfirmId = summary }, shapes = IconButtonDefaults.shapes()) {
                                                Icon(Icons.Rounded.Delete, contentDescription = if (isZh) "删除" else "Delete", tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = { openSavedVault(summary) },
                                                shapes = ButtonDefaults.shapes(),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(if (isZh) "继续整理" else "Edit", maxLines = 1)
                                            }
                                            FilledTonalButton(
                                                onClick = { openSavedVault(summary, launchCxfAfter = true) },
                                                shapes = ButtonDefaults.shapes(),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                modifier = Modifier.weight(1.3f)
                                            ) {
                                                Icon(Icons.Rounded.SwapHoriz, null, Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(if (isZh) "CXF 导入 Monica" else "CXF to Monica", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Item editor for individual CSV record
    editingItem?.let { current ->
        ItemEditor(
            item = current,
            save = { updated ->
                items = items.map { if (it.id == updated.id) updated else it }
                editingItem = null
            },
            close = { editingItem = null }
        )
    }

    // Paste raw CSV text dialog
    if (showPasteDialog) {
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text(if (isZh) "粘贴 CSV / 表格文本" else "Paste CSV / TSV text", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                OutlinedTextField(
                    value = pasteText,
                    onValueChange = { pasteText = it },
                    placeholder = { Text("title,username,password,url\nGitHub,me@example.com,***,https://github.com") },
                    minLines = 5,
                    maxLines = 10,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val bytes = pasteText.trim().toByteArray(Charsets.UTF_8)
                        showPasteDialog = false
                        startRawCsvMapping(if (isZh) "粘贴表格.csv" else "pasted.csv", bytes)
                    },
                    enabled = pasteText.isNotBlank(),
                    shapes = ButtonDefaults.shapes()
                ) { Text(if (isZh) "下一步映射列" else "Map columns") }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) { Text(if (isZh) "取消" else "Cancel") }
            }
        )
    }

    // Batch set folder dialog
    if (showBatchFolderDialog) {
        AlertDialog(
            onDismissRequest = { showBatchFolderDialog = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text(if (isZh) "批量设置分组" else "Set folder for all rows", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                OutlinedTextField(
                    value = batchFolderInput,
                    onValueChange = { batchFolderInput = it },
                    label = { Text(if (isZh) "分组名称（留空清空分组）" else "Folder name") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val folder = batchFolderInput.trim()
                        items = items.map { it.copy(folder = folder) }
                        showBatchFolderDialog = false
                        notice = if (isZh) "已为全部 ${items.size} 条记录设置分组" else "Updated folder for ${items.size} rows"
                    },
                    shapes = ButtonDefaults.shapes()
                ) { Text(if (isZh) "应用" else "Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showBatchFolderDialog = false }) { Text(if (isZh) "取消" else "Cancel") }
            }
        )
    }

    // Delete saved vault confirmation
    deleteConfirmId?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirmId = null },
            shape = RoundedCornerShape(28.dp),
            title = { Text(if (isZh) "删除加密 CSV 库？" else "Delete saved CSV vault?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Text(
                    if (isZh) "将永久删除本地加密存储的「${target.name}」（${target.itemCount} 条记录）。"
                    else "Permanently deletes '${target.name}' (${target.itemCount} items) from encrypted local storage."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { store.deleteVault(target.id) }
                            if (activeVaultId == target.id) activeVaultId = null
                            deleteConfirmId = null
                            reloadSummaries()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shapes = ButtonDefaults.shapes()
                ) { Text(if (isZh) "永久删除" else "Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmId = null }) { Text(if (isZh) "取消" else "Cancel") }
            }
        )
    }

    // CXF Import to Monica Ready Guide Dialog
    cxfReadySummary?.let { (name, count) ->
        AlertDialog(
            onDismissRequest = { cxfReadySummary = null },
            shape = RoundedCornerShape(28.dp),
            title = { Text(if (isZh) "CXF 已就绪，可导入 MonicaPass" else "CXF ready for MonicaPass", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isZh) "「$name」的 $count 条记录已加密暂存本地并载入系统 CXF 传输源（即使后台回收也能直接读取）。"
                        else "'$name' ($count items) is stored encrypted and staged as an Android CXF export source.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)) {
                        Text(
                            text = if (isZh) "操作步骤：\n1. 打开 MonicaPass → 设置 / 同步与备份 → 导入数据\n2. 选择「从其他应用导入 (CXF 凭证交换)」\n3. 选中 RosettaPass 并确认发送即可直达 Monica"
                            else "Steps:\n1. Open MonicaPass → Sync & Backup → Import\n2. Choose Import via Credential Exchange (CXF)\n3. Select RosettaPass and confirm transfer",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    cxfRegError?.let { err ->
                        Text(
                            text = if (isZh) "提示：当前设备 CXF 注册返回：$err（你仍可点击下方「去工作台导出」生成 Monica 备份包）"
                            else "Note: CXF registration reported: $err (you can still export a Monica backup from workbench).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { cxfReadySummary = null }, shapes = ButtonDefaults.shapes()) {
                    Text(if (isZh) "知道了" else "Done")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    cxfReadySummary = null
                    onOpenWorkbench()
                }) {
                    Text(if (isZh) "去工作台导出文件" else "Export file instead")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun CsvInlineMappingView(
    pending: PendingRawCsv,
    isZh: Boolean,
    onUpdateMapping: (CsvMapping) -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewResult = remember(pending.bytes, pending.mapping) {
        runCatching { CustomCsv.preview(pending.bytes, pending.mapping) }
    }
    val preview = previewResult.getOrNull()
    val delimiters = listOf(',' to ",", ';' to ";", '\t' to "Tab", '|' to "|")

    Column(modifier.fillMaxWidth()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 20.dp),
                contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "format_opts") {
                    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(pending.fileName, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (isZh) "分隔符" else "Delimiter", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                delimiters.forEach { (ch, label) ->
                                    FilterChip(
                                        selected = pending.mapping.delimiter == ch,
                                        onClick = {
                                            val base = pending.mapping.copy(delimiter = ch, columns = emptyMap())
                                            val autoCols = runCatching { CustomCsv.preview(pending.bytes, base).headings }
                                                .getOrNull()?.let(CsvOrganizerEngine::autoMapColumns).orEmpty()
                                            onUpdateMapping(base.copy(columns = autoCols))
                                        },
                                        label = { Text(label) },
                                        shape = CircleShape
                                    )
                                }
                            }
                            Text(if (isZh) "字符编码" else "Encoding", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                CustomCsv.encodings.forEach { enc ->
                                    FilterChip(
                                        selected = pending.mapping.encoding == enc,
                                        onClick = { onUpdateMapping(pending.mapping.copy(encoding = enc)) },
                                        label = { Text(enc) },
                                        shape = CircleShape
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = pending.mapping.header,
                                    onCheckedChange = { onUpdateMapping(pending.mapping.copy(header = it)) }
                                )
                                Text(if (isZh) "首行是列标题" else "First row is header", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

                previewResult.exceptionOrNull()?.let { err ->
                    item(key = "preview_err") {
                        Text(err.message ?: "CSV parse error", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }

                if (preview != null) {
                    item(key = "col_hdr") {
                        Text(
                            text = if (isZh) "列字段映射（已自动识别，点击可修改）" else "Column mapping (auto-detected)",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    itemsIndexed(preview.headings, key = { idx, _ -> "col_$idx" }) { colIdx, heading ->
                        val assigned = pending.mapping.columns[colIdx] ?: CsvColumn.IGNORE
                        val sample = preview.rows.firstOrNull()?.getOrNull(colIdx).orEmpty()
                        var menuOpen by remember { mutableStateOf(false) }

                        Surface(
                            shape = settingsSectionItemShape(colIdx, preview.headings.size),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(heading.ifBlank { "Column ${colIdx + 1}" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (sample.isNotBlank()) {
                                        Text(sample, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                Box {
                                    FilledTonalButton(
                                        onClick = { menuOpen = true },
                                        shapes = ButtonDefaults.shapes(),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Text(csvColumnLabel(assigned, isZh), style = MaterialTheme.typography.labelMedium)
                                    }
                                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                        CsvColumn.entries.forEach { target ->
                                            DropdownMenuItem(
                                                text = { Text(csvColumnLabel(target, isZh)) },
                                                onClick = {
                                                    menuOpen = false
                                                    val nextCols = pending.mapping.columns.toMutableMap()
                                                    if (target == CsvColumn.IGNORE) {
                                                        nextCols.remove(colIdx)
                                                    } else {
                                                        if (target != CsvColumn.URL && target != CsvColumn.CUSTOM) {
                                                            nextCols.entries.removeAll { it.value == target }
                                                        }
                                                        nextCols[colIdx] = target
                                                    }
                                                    onUpdateMapping(pending.mapping.copy(columns = nextCols))
                                                }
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

        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Button(
                    onClick = onConfirm,
                    enabled = preview != null && pending.mapping.columns.values.any { it != CsvColumn.IGNORE },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
                ) {
                    Text(if (isZh) "解析并进入 CSV 整理" else "Parse & open organizer")
                }
            }
        }
    }
}

private fun csvColumnLabel(col: CsvColumn, isZh: Boolean): String = when (col) {
    CsvColumn.IGNORE -> if (isZh) "忽略" else "Ignore"
    CsvColumn.TITLE -> if (isZh) "标题" else "Title"
    CsvColumn.USERNAME -> if (isZh) "账号" else "Username"
    CsvColumn.PASSWORD -> if (isZh) "密码" else "Password"
    CsvColumn.URL -> if (isZh) "网址" else "URL"
    CsvColumn.NOTES -> if (isZh) "备注" else "Notes"
    CsvColumn.FOLDER -> if (isZh) "分组" else "Folder"
    CsvColumn.OTP -> if (isZh) "2FA" else "OTP"
    CsvColumn.CUSTOM -> if (isZh) "自定义" else "Custom"
}

private fun readCsvUri(context: Context, uri: Uri): Pair<ByteArray, String> {
    var name = "table.csv"
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) name = c.getString(0)?.takeIf(String::isNotBlank) ?: name
    }
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: error("Unable to open CSV file")
    return bytes to name
}
