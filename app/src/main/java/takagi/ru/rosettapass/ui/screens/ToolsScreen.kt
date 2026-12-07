package takagi.ru.rosettapass.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.model.VaultBundle
import takagi.ru.rosettapass.model.VaultItem
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.state.VaultToolsEngine
import takagi.ru.rosettapass.ui.components.ExpressiveShapeIcon
import takagi.ru.rosettapass.ui.components.ItemEditor
import takagi.ru.rosettapass.ui.components.MetricTile
import takagi.ru.rosettapass.ui.components.ToolRow
import takagi.ru.rosettapass.ui.icons.rounded.DeleteSweep
import takagi.ru.rosettapass.ui.icons.rounded.EnhancedEncryption
import takagi.ru.rosettapass.ui.icons.rounded.FolderOpen
import takagi.ru.rosettapass.ui.icons.rounded.Layers
import takagi.ru.rosettapass.ui.icons.rounded.Description
import takagi.ru.rosettapass.ui.icons.rounded.GridView
import takagi.ru.rosettapass.ui.icons.rounded.Key
import takagi.ru.rosettapass.ui.icons.rounded.VerifiedUser

private enum class ToolPage { HUB, DEDUP, ORGANIZE, DIFF, VERIFY, HEALTH, SHAMIR, EMERGENCY }

private data class PendingBackupDecode(
    val bytes: ByteArray,
    val fileName: String,
    val targetSlot: Int
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ToolsScreen(
    staging: StagingRepository.StagingState,
    onPickIntoWorkbench: () -> Unit,
    onOpenWorkbench: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isZh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var page by rememberSaveable { mutableStateOf(ToolPage.HUB) }
    BackHandler(page != ToolPage.HUB) { page = ToolPage.HUB }

    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val scaleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    AnimatedContent(
        targetState = page,
        modifier = modifier.fillMaxSize(),
        transitionSpec = {
            val forward = targetState != ToolPage.HUB
            val dir = if (forward) 1 else -1
            (slideInHorizontally(spatialSpec) { dir * (it / 6) } +
                scaleIn(scaleSpec, initialScale = 0.97f) +
                fadeIn(effectsSpec)) togetherWith
                (slideOutHorizontally(spatialSpec) { -dir * (it / 8) } +
                    scaleOut(scaleSpec, targetScale = 0.98f) +
                    fadeOut(effectsSpec))
        },
        label = "toolsSubpageTransition"
    ) { current ->
        when (current) {
            ToolPage.HUB -> ToolsHub(
                staging = staging,
                isZh = isZh,
                onOpen = { page = it }
            )
            ToolPage.DEDUP -> DeduplicateToolPage(
                staging = staging,
                isZh = isZh,
                onBack = { page = ToolPage.HUB },
                onPickIntoWorkbench = onPickIntoWorkbench,
                onOpenWorkbench = onOpenWorkbench
            )
            ToolPage.DIFF -> BackupDiffToolPage(
                isZh = isZh,
                onBack = { page = ToolPage.HUB },
                onOpenWorkbench = onOpenWorkbench
            )
            ToolPage.VERIFY -> BackupVerifyToolPage(
                isZh = isZh,
                onBack = { page = ToolPage.HUB },
                onOpenWorkbench = onOpenWorkbench
            )
            ToolPage.ORGANIZE -> BatchOrganizeSplitPage(
                staging = staging,
                isZh = isZh,
                onBack = { page = ToolPage.HUB },
                onPickIntoWorkbench = onPickIntoWorkbench,
                onOpenWorkbench = onOpenWorkbench
            )
            ToolPage.HEALTH -> VaultHealthToolPage(
                staging = staging,
                isZh = isZh,
                onBack = { page = ToolPage.HUB },
                onPickIntoWorkbench = onPickIntoWorkbench
            )
            ToolPage.SHAMIR -> ShamirSplitToolPage(
                isZh = isZh,
                onBack = { page = ToolPage.HUB }
            )
            ToolPage.EMERGENCY -> EmergencyAndShareToolPage(
                staging = staging,
                isZh = isZh,
                onBack = { page = ToolPage.HUB },
                onPickIntoWorkbench = onPickIntoWorkbench,
                onOpenWorkbench = onOpenWorkbench
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ToolsHub(
    staging: StagingRepository.StagingState,
    isZh: Boolean,
    onOpen: (ToolPage) -> Unit
) {
    val dupCount = remember(staging.items) { VaultToolsEngine.findDuplicateGroups(staging.items).size }
    val healthReport = remember(staging.items) {
        if (staging.items.isEmpty()) null else VaultToolsEngine.scanHealth(staging.items)
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = 28.dp)
        ) {
            Text(
                text = stringResource(R.string.nav_tools),
                style = MaterialTheme.typography.headlineLargeEmphasized,
                modifier = Modifier.padding(horizontal = 20.dp)
            )

            SettingsSection(title = if (isZh) "数据清洗与整理" else "Clean & organize") {
                ToolRow(
                    title = if (isZh) "重复项清理" else "Deduplicate & clean",
                    subtitle = if (isZh) "合并重复账号、清理空项与网址" else "Merge duplicates, empty logins & URLs",
                    icon = Icons.Rounded.DeleteSweep,
                    polygon = MaterialShapes.Cookie6Sided,
                    activePolygon = MaterialShapes.SoftBurst,
                    badge = if (dupCount > 0) "$dupCount" else null,
                    onClick = { onOpen(ToolPage.DEDUP) },
                    index = 0,
                    count = 3
                )
                ToolRow(
                    title = if (isZh) "分组拆分与批量整理" else "Split & batch organize",
                    subtitle = if (isZh) "按分组/标签拆分子库、精简网址与改标签" else "Split subsets, clean URLs & rename tags",
                    icon = Icons.Rounded.GridView,
                    polygon = MaterialShapes.Clover4Leaf,
                    activePolygon = MaterialShapes.Cookie9Sided,
                    onClick = { onOpen(ToolPage.ORGANIZE) },
                    index = 1,
                    count = 3
                )
                ToolRow(
                    title = if (isZh) "导入前体检" else "Vault hygiene check",
                    subtitle = if (isZh) "筛查复用密码、弱密码与缺网址" else "Spot reused, weak or incomplete logins",
                    icon = Icons.Rounded.VerifiedUser,
                    polygon = MaterialShapes.Sunny,
                    activePolygon = MaterialShapes.Flower,
                    badge = healthReport?.let {
                        val issues = it.reusedGroups.size + it.weakItems.size
                        if (issues > 0) "$issues" else null
                    },
                    onClick = { onOpen(ToolPage.HEALTH) },
                    index = 2,
                    count = 3
                )
            }

            SettingsSection(title = if (isZh) "备份与灾备" else "Backup & recovery") {
                ToolRow(
                    title = if (isZh) "备份差异对比" else "Backup diff",
                    subtitle = if (isZh) "对比两份备份的新增与修改" else "Compare two backups side by side",
                    icon = Icons.Rounded.Layers,
                    polygon = MaterialShapes.Cookie4Sided,
                    activePolygon = MaterialShapes.Cookie9Sided,
                    onClick = { onOpen(ToolPage.DIFF) },
                    index = 0,
                    count = 4
                )
                ToolRow(
                    title = if (isZh) "备份校验与重加密" else "Verify & re-encrypt",
                    subtitle = if (isZh) "离线验证解密并一键换密导出" else "Test decryption and re-export safely",
                    icon = Icons.Rounded.EnhancedEncryption,
                    polygon = MaterialShapes.Gem,
                    activePolygon = MaterialShapes.SoftBurst,
                    onClick = { onOpen(ToolPage.VERIFY) },
                    index = 1,
                    count = 4
                )
                ToolRow(
                    title = if (isZh) "门限分片与还原" else "Secret sharing (M-of-N)",
                    subtitle = if (isZh) "将主密码拆为 N 份，任凑 M 份离线还原" else "Split master key into N shares (any M restore)",
                    icon = Icons.Rounded.Key,
                    polygon = MaterialShapes.Cookie9Sided,
                    activePolygon = MaterialShapes.SoftBurst,
                    onClick = { onOpen(ToolPage.SHAMIR) },
                    index = 2,
                    count = 4
                )
                ToolRow(
                    title = if (isZh) "应急恢复卡与加密分享" else "Emergency kit & share",
                    subtitle = if (isZh) "生成可打印 A4 PDF 恢复卡与临时加密密文" else "Printable A4 recovery PDF & encrypted snippets",
                    icon = Icons.Rounded.Description,
                    polygon = MaterialShapes.Flower,
                    activePolygon = MaterialShapes.Sunny,
                    onClick = { onOpen(ToolPage.EMERGENCY) },
                    index = 3,
                    count = 4
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ToolSubpageHeader(
    title: String,
    onBack: () -> Unit,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLargeEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EmptyStagingPrompt(
    hint: String,
    onPick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()
        ) {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ExpressiveShapeIcon(
                    icon = Icons.Rounded.FolderOpen,
                    restingShape = MaterialShapes.Cookie9Sided,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    size = 54.dp
                )
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onPick,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.action_pick_file))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DeduplicateToolPage(
    staging: StagingRepository.StagingState,
    isZh: Boolean,
    onBack: () -> Unit,
    onPickIntoWorkbench: () -> Unit,
    onOpenWorkbench: () -> Unit
) {
    val canUndo by StagingRepository.canUndo.collectAsState()
    var removeEmpty by rememberSaveable { mutableStateOf(false) }
    var cleanUrls by rememberSaveable { mutableStateOf(true) }
    var lastSummary by remember { mutableStateOf<String?>(null) }

    val duplicates = remember(staging.items) { VaultToolsEngine.findDuplicateGroups(staging.items) }
    val emptyLogins = remember(staging.items) { VaultToolsEngine.findEmptyLogins(staging.items) }
    val preview = remember(staging.items, removeEmpty, cleanUrls) {
        VaultToolsEngine.deduplicate(staging.items, removeEmptyLogins = removeEmpty, cleanUrls = cleanUrls)
    }
    val hasActionable = preview.removedDuplicates > 0 || preview.removedEmpty > 0 || preview.normalizedUrlItems > 0

    Column(Modifier.fillMaxSize()) {
        ToolSubpageHeader(
            title = if (isZh) "重复项清理" else "Deduplicate & clean",
            onBack = onBack,
            trailing = if (canUndo) {
                {
                    IconButton(onClick = { StagingRepository.undo(); lastSummary = null }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Refresh, contentDescription = if (isZh) "撤销" else "Undo")
                    }
                }
            } else null
        )

        if (staging.items.isEmpty()) {
            EmptyStagingPrompt(
                hint = if (isZh) "先打开一份备份文件，即可在内存中一键去重清理。"
                else "Open a backup file first to clean duplicates in RAM.",
                onPick = onPickIntoWorkbench
            )
            return
        }

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 20.dp),
                contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "metrics") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricTile(
                            value = "${preview.removedDuplicates}",
                            label = if (isZh) "可去重条目" else "Duplicates",
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            value = "${emptyLogins.size}",
                            label = if (isZh) "空壳登录" else "Empty logins",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                item(key = "options") {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(checked = cleanUrls, onCheckedChange = { cleanUrls = it })
                                Text(
                                    text = if (isZh) "规范化网址（清理重复和多余斜杠）" else "Normalize URLs",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(checked = removeEmpty, onCheckedChange = { removeEmpty = it })
                                Text(
                                    text = if (isZh) "同时移除无密码空壳登录（${emptyLogins.size}）" else "Remove empty logins (${emptyLogins.size})",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Button(
                                onClick = {
                                    StagingRepository.replaceItems(preview.items)
                                    lastSummary = if (isZh) {
                                        "已合并去重 ${preview.removedDuplicates} 条，移除空项 ${preview.removedEmpty} 条，规范网址 ${preview.normalizedUrlItems} 条。"
                                    } else {
                                        "Merged ${preview.removedDuplicates} duplicates, removed ${preview.removedEmpty} empty, normalized ${preview.normalizedUrlItems} URLs."
                                    }
                                },
                                enabled = hasActionable,
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Text(if (isZh) "一键合并去重" else "Clean & deduplicate")
                            }
                            lastSummary?.let { msg ->
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = onOpenWorkbench) {
                                        Text(if (isZh) "去导出" else "Export")
                                    }
                                }
                            }
                        }
                    }
                }

                if (duplicates.isEmpty()) {
                    item(key = "clean") {
                        CleanNotice(if (isZh) "当前没有检测到重复账号" else "No duplicate accounts found")
                    }
                } else {
                    items(duplicates, key = { it.key }) { group ->
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = group.label,
                                        style = MaterialTheme.typography.titleSmallEmphasized,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (group.subtitle.isNotBlank()) {
                                        Text(
                                            text = group.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = "×${group.items.size}",
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BackupDiffToolPage(
    isZh: Boolean,
    onBack: () -> Unit,
    onOpenWorkbench: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var olderBundle by remember { mutableStateOf<VaultBundle?>(null) }
    var newerBundle by remember { mutableStateOf<VaultBundle?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingPassword by remember { mutableStateOf<PendingBackupDecode?>(null) }
    var passwordInput by remember { mutableStateOf("") }
    var tab by rememberSaveable { mutableIntStateOf(0) }

    fun decode(bytes: ByteArray, fileName: String, slot: Int, password: String?) {
        scope.launch {
            loading = true
            error = null
            try {
                val bundle = withContext(Dispatchers.Default) {
                    FormatRegistry.importBytes(bytes, fileName, password = password)
                }
                bytes.fill(0)
                if (slot == 0) olderBundle = bundle else newerBundle = bundle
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
                val (bytes, name) = withContext(Dispatchers.IO) { readUriBytes(context, uri) }
                val needsPassword = withContext(Dispatchers.Default) {
                    FormatRegistry.requiresPasswordToImport(bytes, FormatRegistry.detectFormat(bytes, name))
                }
                loading = false
                if (needsPassword) {
                    passwordInput = ""
                    pendingPassword = PendingBackupDecode(bytes, name, slot)
                } else {
                    decode(bytes, name, slot, null)
                }
            } catch (e: Exception) {
                loading = false
                error = e.message ?: if (isZh) "无法读取该文件" else "Could not open file"
            }
        }
    }

    val olderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pickUri(uri, 0)
    }
    val newerPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pickUri(uri, 1)
    }

    val diff = remember(olderBundle, newerBundle) {
        val a = olderBundle
        val b = newerBundle
        if (a != null && b != null) VaultToolsEngine.diff(a.items, b.items) else null
    }

    Column(Modifier.fillMaxSize()) {
        ToolSubpageHeader(title = if (isZh) "备份差异对比" else "Backup diff", onBack = onBack)
        if (loading) LinearWavyProgressIndicator(Modifier.fillMaxWidth())

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 20.dp),
                contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "pickers") {
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        ToolRow(
                            title = olderBundle?.sourceLabel ?: if (isZh) "选择旧备份" else "Choose older backup",
                            subtitle = olderBundle?.let { "${it.items.size} · ${it.sourceFormat.shortBadge}" }.orEmpty(),
                            icon = Icons.Rounded.FolderOpen,
                            polygon = MaterialShapes.Cookie4Sided,
                            onClick = { olderPicker.launch(arrayOf("*/*")) },
                            index = 0,
                            count = 2
                        )
                        ToolRow(
                            title = newerBundle?.sourceLabel ?: if (isZh) "选择新备份" else "Choose newer backup",
                            subtitle = newerBundle?.let { "${it.items.size} · ${it.sourceFormat.shortBadge}" }.orEmpty(),
                            icon = Icons.Rounded.FolderOpen,
                            polygon = MaterialShapes.Cookie9Sided,
                            onClick = { newerPicker.launch(arrayOf("*/*")) },
                            index = 1,
                            count = 2
                        )
                    }
                }

                error?.let { msg ->
                    item(key = "err") {
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }

                if (diff != null) {
                    item(key = "diff_controls") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val labels = listOf(
                                if (isZh) "新增 ${diff.added.size}" else "Added ${diff.added.size}",
                                if (isZh) "修改 ${diff.changed.size}" else "Changed ${diff.changed.size}",
                                if (isZh) "仅旧有 ${diff.removed.size}" else "Removed ${diff.removed.size}"
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                            ) {
                                labels.forEachIndexed { idx, label ->
                                    ToggleButton(
                                        checked = tab == idx,
                                        onCheckedChange = { tab = idx },
                                        modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                                        shapes = when (idx) {
                                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                            labels.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                        }
                                    ) {
                                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            val deltaItems = diff.added + diff.changed.map { it.newer }
                            if (deltaItems.isNotEmpty()) {
                                FilledTonalButton(
                                    onClick = {
                                        val src = newerBundle!!
                                        StagingRepository.replaceWith(
                                            VaultBundle(
                                                sourceLabel = if (isZh) "差异增量 (${deltaItems.size})" else "Diff delta (${deltaItems.size})",
                                                sourceFormat = src.sourceFormat,
                                                items = deltaItems
                                            )
                                        )
                                        onOpenWorkbench()
                                    },
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (isZh) "将新增与修改导入工作台（${deltaItems.size}）" else "Stage added & changed (${deltaItems.size})")
                                }
                            }
                        }
                    }

                    when (tab) {
                        0 -> items(diff.added, key = { "add_${it.id}" }) { item ->
                            CompactDiffRow(
                                title = item.title.ifBlank { if (isZh) "无标题" else "Untitled" },
                                subtitle = item.username.ifBlank { item.urls.firstOrNull()?.let(VaultToolsEngine::normalizeHost).orEmpty() }
                            )
                        }
                        1 -> items(diff.changed, key = { "chg_${it.newer.id}" }) { entry ->
                            val fieldsText = entry.changedFields.map { VaultToolsEngine.friendlyFieldName(it, isZh) }.joinToString("、")
                            CompactDiffRow(
                                title = entry.newer.title.ifBlank { if (isZh) "无标题" else "Untitled" },
                                subtitle = (if (isZh) "变化：" else "Changed: ") + fieldsText
                            )
                        }
                        else -> items(diff.removed, key = { "rem_${it.id}" }) { item ->
                            CompactDiffRow(
                                title = item.title.ifBlank { if (isZh) "无标题" else "Untitled" },
                                subtitle = item.username.ifBlank { item.urls.firstOrNull()?.let(VaultToolsEngine::normalizeHost).orEmpty() }
                            )
                        }
                    }
                }
            }
        }
    }

    pendingPassword?.let { pending ->
        SimplePasswordDialog(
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BackupVerifyToolPage(
    isZh: Boolean,
    onBack: () -> Unit,
    onOpenWorkbench: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var verified by remember { mutableStateOf<VaultBundle?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingPassword by remember { mutableStateOf<PendingBackupDecode?>(null) }
    var passwordInput by remember { mutableStateOf("") }

    fun decode(bytes: ByteArray, name: String, password: String?) {
        scope.launch {
            loading = true
            error = null
            try {
                val bundle = withContext(Dispatchers.Default) {
                    FormatRegistry.importBytes(bytes, name, password = password)
                }
                bytes.fill(0)
                verified = bundle
            } catch (e: Exception) {
                verified = null
                error = e.message ?: if (isZh) "校验失败：密码错误或文件损坏" else "Verification failed: wrong password or corrupted file"
            } finally {
                loading = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            loading = true
            error = null
            try {
                val (bytes, name) = withContext(Dispatchers.IO) { readUriBytes(context, uri) }
                val needsPassword = withContext(Dispatchers.Default) {
                    FormatRegistry.requiresPasswordToImport(bytes, FormatRegistry.detectFormat(bytes, name))
                }
                loading = false
                if (needsPassword) {
                    passwordInput = ""
                    pendingPassword = PendingBackupDecode(bytes, name, 0)
                } else {
                    decode(bytes, name, null)
                }
            } catch (e: Exception) {
                loading = false
                error = e.message ?: if (isZh) "无法读取该文件" else "Could not open file"
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ToolSubpageHeader(title = if (isZh) "备份校验与重加密" else "Verify & re-encrypt", onBack = onBack)
        if (loading) LinearWavyProgressIndicator(Modifier.fillMaxWidth())

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Button(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) {
                    Icon(Icons.Rounded.EnhancedEncryption, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isZh) "选择备份文件离线校验" else "Pick backup to verify")
                }

                error?.let { msg ->
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.errorContainer) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.fillMaxWidth().padding(16.dp)
                        )
                    }
                }

                verified?.let { bundle ->
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = if (isZh) "解密与结构校验通过" else "Decryption & structure verified",
                                        style = MaterialTheme.typography.titleMediumEmphasized
                                    )
                                    Text(
                                        text = "${bundle.sourceLabel} · ${bundle.sourceFormat.displayName(isZh)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MetricTile("${bundle.items.size}", if (isZh) "总条目" else "Total", Modifier.weight(1f))
                                MetricTile("${bundle.passkeyCount}", "Passkey", Modifier.weight(1f))
                                MetricTile("${bundle.totpCount}", "2FA", Modifier.weight(1f))
                            }
                            FilledTonalButton(
                                onClick = {
                                    StagingRepository.replaceWith(bundle)
                                    onOpenWorkbench()
                                },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (isZh) "带入工作台换密 / 重导出" else "Load into workbench to re-encrypt")
                            }
                        }
                    }
                }
            }
        }
    }

    pendingPassword?.let { pending ->
        SimplePasswordDialog(
            title = pending.fileName,
            password = passwordInput,
            isZh = isZh,
            onPasswordChange = { passwordInput = it },
            onConfirm = {
                val pwd = passwordInput
                pendingPassword = null
                decode(pending.bytes, pending.fileName, pwd)
            },
            onDismiss = {
                pending.bytes.fill(0)
                pendingPassword = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VaultHealthToolPage(
    staging: StagingRepository.StagingState,
    isZh: Boolean,
    onBack: () -> Unit,
    onPickIntoWorkbench: () -> Unit
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<VaultItem?>(null) }
    val report = remember(staging.items) { VaultToolsEngine.scanHealth(staging.items) }

    Column(Modifier.fillMaxSize()) {
        ToolSubpageHeader(title = if (isZh) "导入前体检" else "Vault hygiene check", onBack = onBack)

        if (staging.items.isEmpty()) {
            EmptyStagingPrompt(
                hint = if (isZh) "先打开一份备份文件，即可离线排查复用密码与弱密码。"
                else "Open a backup file first to scan reused or weak passwords offline.",
                onPick = onPickIntoWorkbench
            )
            return
        }

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 20.dp),
                contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "tabs") {
                    val labels = listOf(
                        if (isZh) "复用 ${report.reusedGroups.size}" else "Reused ${report.reusedGroups.size}",
                        if (isZh) "弱密码 ${report.weakItems.size}" else "Weak ${report.weakItems.size}",
                        if (isZh) "缺网址 ${report.missingUrlItems.size}" else "No URL ${report.missingUrlItems.size}"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                    ) {
                        labels.forEachIndexed { idx, label ->
                            ToggleButton(
                                checked = tab == idx,
                                onCheckedChange = { tab = idx },
                                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                                shapes = when (idx) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    labels.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                }
                            ) {
                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                when (tab) {
                    0 -> {
                        if (report.reusedGroups.isEmpty()) {
                            item { CleanNotice(if (isZh) "未发现复用密码" else "No reused passwords") }
                        } else {
                            report.reusedGroups.forEachIndexed { idx, group ->
                                item(key = "reused_hdr_$idx") {
                                    Text(
                                        text = if (isZh) "共用同一密码（${group.items.size} 个账号）" else "Shared password (${group.items.size} accounts)",
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                                    )
                                }
                                items(group.items, key = { "reused_${idx}_${it.id}" }) { item ->
                                    EditableIssueRow(item, isZh) { editing = item }
                                }
                            }
                        }
                    }
                    1 -> {
                        if (report.weakItems.isEmpty()) {
                            item { CleanNotice(if (isZh) "未发现弱密码" else "No weak passwords") }
                        } else {
                            items(report.weakItems, key = { "weak_${it.id}" }) { item ->
                                EditableIssueRow(item, isZh) { editing = item }
                            }
                        }
                    }
                    else -> {
                        if (report.missingUrlItems.isEmpty()) {
                            item { CleanNotice(if (isZh) "所有登录条目都包含网址" else "All logins have URLs") }
                        } else {
                            items(report.missingUrlItems, key = { "nourl_${it.id}" }) { item ->
                                EditableIssueRow(item, isZh) { editing = item }
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let {
        ItemEditor(it, StagingRepository::edit, { editing = null })
    }
}

@Composable
private fun CleanNotice(text: String) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CompactDiffRow(title: String, subtitle: String) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EditableIssueRow(item: VaultItem, isZh: Boolean, onEdit: () -> Unit) {
    Surface(
        onClick = onEdit,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.title.ifBlank { if (isZh) "无标题" else "Untitled" },
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = item.username.ifBlank { item.urls.firstOrNull()?.let(VaultToolsEngine::normalizeHost).orEmpty() }
                if (sub.isNotBlank()) {
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(Icons.Rounded.Edit, contentDescription = if (isZh) "编辑" else "Edit", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SimplePasswordDialog(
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

private fun readUriBytes(context: Context, uri: Uri): Pair<ByteArray, String> {
    var name = "backup"
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) name = c.getString(0)?.takeIf(String::isNotBlank) ?: name
    }
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: error("Unable to open file")
    return bytes to name
}
