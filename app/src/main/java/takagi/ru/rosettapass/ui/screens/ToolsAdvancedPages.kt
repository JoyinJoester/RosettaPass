package takagi.ru.rosettapass.ui.screens

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.PersistableBundle
import android.provider.MediaStore
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import takagi.ru.rosettapass.codec.otp.OtpQrImageDecoder
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.model.VaultBundle
import takagi.ru.rosettapass.model.VaultItem
import takagi.ru.rosettapass.state.EmergencyKitPdfGenerator
import takagi.ru.rosettapass.state.EncryptedShareSnippet
import takagi.ru.rosettapass.state.ShamirSecretSharing
import takagi.ru.rosettapass.state.ShamirShare
import takagi.ru.rosettapass.state.ShareExportCache
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.state.VaultToolsEngine
import takagi.ru.rosettapass.ui.components.MonicaSlider
import takagi.ru.rosettapass.ui.icons.filled.ContentCopy
import takagi.ru.rosettapass.ui.icons.rounded.FolderOpen
import takagi.ru.rosettapass.ui.icons.rounded.QrCode2
import takagi.ru.rosettapass.ui.icons.rounded.SaveAlt
import takagi.ru.rosettapass.ui.icons.rounded.Visibility
import takagi.ru.rosettapass.ui.icons.rounded.VisibilityOff
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun BatchOrganizeSplitPage(
    staging: StagingRepository.StagingState,
    isZh: Boolean,
    onBack: () -> Unit,
    onPickIntoWorkbench: () -> Unit,
    onOpenWorkbench: () -> Unit
) {
    val canUndo by StagingRepository.canUndo.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) } // 0 = split, 1 = organize
    var simplifyUrls by rememberSaveable { mutableStateOf(true) }
    var beautifyTitles by rememberSaveable { mutableStateOf(true) }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var newTagName by rememberSaveable { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }

    val folders = remember(staging.items) { VaultToolsEngine.folderCounts(staging.items) }
    val tags = remember(staging.items) { VaultToolsEngine.tagCounts(staging.items) }
    val unfolderedCount = remember(staging.items) { VaultToolsEngine.filterUnfoldered(staging.items).size }
    val preview = remember(staging.items, simplifyUrls, beautifyTitles) {
        VaultToolsEngine.organizeBatch(staging.items, simplifyUrls, beautifyTitles)
    }

    Column(Modifier.fillMaxSize()) {
        ToolSubpageHeader(
            title = if (isZh) "分组拆分与批量整理" else "Split & batch organize",
            onBack = onBack,
            trailing = if (canUndo) {
                {
                    IconButton(onClick = { StagingRepository.undo(); feedback = null }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Refresh, contentDescription = if (isZh) "撤销" else "Undo")
                    }
                }
            } else null
        )

        if (staging.items.isEmpty()) {
            EmptyStagingPrompt(
                hint = if (isZh) "先打开一份备份文件，即可按分组/标签拆分子库或批量整理网址与标题。"
                else "Open a backup first to split subsets by folder/tag or batch-clean URLs and titles.",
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
                item(key = "mode_switch") {
                    val labels = listOf(
                        if (isZh) "拆分导出" else "Split vault",
                        if (isZh) "批量整理" else "Batch clean"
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
                                shapes = if (idx == 0) ButtonGroupDefaults.connectedLeadingButtonShapes()
                                else ButtonGroupDefaults.connectedTrailingButtonShapes()
                            ) {
                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                feedback?.let { msg ->
                    item(key = "fb") {
                        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.weight(1f))
                                TextButton(onClick = onOpenWorkbench) { Text(if (isZh) "去导出" else "Export") }
                            }
                        }
                    }
                }

                if (tab == 0) {
                    if (folders.isEmpty() && tags.isEmpty() && unfolderedCount == 0) {
                        item(key = "no_groups") {
                            Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Text(
                                    text = if (isZh) "当前备份中没有分组或标签，可先在「查看并勾选」里批量分组或打标签。"
                                    else "No folders or tags found in this backup yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.fillMaxWidth().padding(18.dp)
                                )
                            }
                        }
                    }
                    if (unfolderedCount > 0 && folders.isNotEmpty()) {
                        item(key = "unfoldered_bucket") {
                            SplitBucketRow(
                                name = if (isZh) "未分组条目" else "Unfoldered items",
                                count = unfolderedCount,
                                isZh = isZh,
                                onSplit = {
                                    val subset = VaultToolsEngine.filterUnfoldered(staging.items)
                                    val fmt = staging.sources.firstOrNull()?.format ?: FormatId.MONICA_ZIP
                                    StagingRepository.replaceWith(VaultBundle(if (isZh) "未分组 ($unfolderedCount)" else "Unfoldered ($unfolderedCount)", fmt, subset))
                                    onOpenWorkbench()
                                }
                            )
                        }
                    }
                    if (folders.isNotEmpty()) {
                        item(key = "hdr_folders") {
                            Text(
                                text = if (isZh) "按分组拆出子库" else "Split by folder",
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                            )
                        }
                        items(folders, key = { "folder_${it.first}" }) { (folder, count) ->
                            SplitBucketRow(
                                name = folder,
                                count = count,
                                isZh = isZh,
                                onSplit = {
                                    val subset = VaultToolsEngine.filterByFolder(staging.items, folder)
                                    val fmt = staging.sources.firstOrNull()?.format ?: FormatId.MONICA_ZIP
                                    StagingRepository.replaceWith(VaultBundle("$folder ($count)", fmt, subset))
                                    onOpenWorkbench()
                                }
                            )
                        }
                    }
                    if (tags.isNotEmpty()) {
                        item(key = "hdr_tags") {
                            Text(
                                text = if (isZh) "按标签拆出子库" else "Split by tag",
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                            )
                        }
                        items(tags, key = { "tag_${it.first}" }) { (tag, count) ->
                            SplitBucketRow(
                                name = "#$tag",
                                count = count,
                                isZh = isZh,
                                onSplit = {
                                    val subset = VaultToolsEngine.filterByTag(staging.items, tag)
                                    val fmt = staging.sources.firstOrNull()?.format ?: FormatId.MONICA_ZIP
                                    StagingRepository.replaceWith(VaultBundle("#$tag ($count)", fmt, subset))
                                    onOpenWorkbench()
                                }
                            )
                        }
                    }
                } else {
                    item(key = "url_title_card") {
                        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (isZh) "网址与标题整理" else "URL & title cleanup",
                                    style = MaterialTheme.typography.titleSmallEmphasized
                                )
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = simplifyUrls, onCheckedChange = { simplifyUrls = it })
                                    Text(
                                        text = if (isZh) "精简网址（去除 /login 与跟踪参数，影响 ${preview.simplifiedUrls} 条）"
                                        else "Strip /login & query params (${preview.simplifiedUrls})",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = beautifyTitles, onCheckedChange = { beautifyTitles = it })
                                    Text(
                                        text = if (isZh) "用主域名美化空标题/纯网址标题（影响 ${preview.beautifiedTitles} 条）"
                                        else "Beautify raw-URL / blank titles (${preview.beautifiedTitles})",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = {
                                        StagingRepository.replaceItems(preview.items)
                                        feedback = if (isZh) "已精简 ${preview.simplifiedUrls} 条网址、美化 ${preview.beautifiedTitles} 条标题。"
                                        else "Simplified ${preview.simplifiedUrls} URLs and beautified ${preview.beautifiedTitles} titles."
                                    },
                                    enabled = preview.simplifiedUrls > 0 || preview.beautifiedTitles > 0,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Text(if (isZh) "执行批量整理" else "Apply cleanup")
                                }
                            }
                        }
                    }

                    if (tags.isNotEmpty()) {
                        item(key = "tag_editor_card") {
                            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = if (isZh) "批量重命名 / 删除标签" else "Rename or delete a tag",
                                        style = MaterialTheme.typography.titleSmallEmphasized
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        tags.take(16).forEach { (tag, count) ->
                                            FilterChip(
                                                selected = selectedTag == tag,
                                                onClick = {
                                                    selectedTag = if (selectedTag == tag) null else tag
                                                    newTagName = if (selectedTag != null) tag else ""
                                                },
                                                label = { Text("#$tag ($count)") },
                                                shape = CircleShape
                                            )
                                        }
                                    }
                                    selectedTag?.let { active ->
                                        OutlinedTextField(
                                            value = newTagName,
                                            onValueChange = { newTagName = it },
                                            label = { Text(if (isZh) "新标签名（留空表示删除该标签）" else "New tag name (leave blank to delete)") },
                                            singleLine = true,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        FilledTonalButton(
                                            onClick = {
                                                val next = VaultToolsEngine.renameOrDeleteTag(staging.items, active, newTagName)
                                                StagingRepository.replaceItems(next)
                                                feedback = if (newTagName.isBlank()) {
                                                    if (isZh) "已从所有条目删除标签 #$active" else "Deleted tag #$active"
                                                } else {
                                                    if (isZh) "已将 #$active 重命名为 #${newTagName.trim()}" else "Renamed #$active to #${newTagName.trim()}"
                                                }
                                                selectedTag = null
                                                newTagName = ""
                                            },
                                            shapes = ButtonDefaults.shapes(),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                if (newTagName.isBlank()) (if (isZh) "删除此标签" else "Delete tag")
                                                else (if (isZh) "批量更新标签" else "Rename tag")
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
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SplitBucketRow(name: String, count: Int, isZh: Boolean, onSplit: () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = if (isZh) "$count 条记录" else "$count items",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(
                onClick = onSplit,
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(if (isZh) "拆出导出" else "Split", style = MaterialTheme.typography.labelMediumEmphasized)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShamirSplitToolPage(
    isZh: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by rememberSaveable { mutableIntStateOf(0) } // 0 = split, 1 = combine
    var secretInput by remember { mutableStateOf("") }
    var shareLabel by rememberSaveable { mutableStateOf("") }
    var showSecret by remember { mutableStateOf(false) }
    var totalShares by rememberSaveable { mutableIntStateOf(3) }
    var threshold by rememberSaveable { mutableIntStateOf(2) }
    var generated by remember { mutableStateOf<List<ShamirShare>>(emptyList()) }
    var expandedQr by remember { mutableStateOf<Int?>(null) }
    var combineInput by remember { mutableStateOf("") }
    var recovered by remember { mutableStateOf<String?>(null) }
    var showRecovered by remember { mutableStateOf(false) }
    var scanningQr by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var copiedNotice by remember { mutableStateOf<String?>(null) }

    fun appendShareTokens(rawTokens: List<String>) {
        val valid = rawTokens.map(String::trim).filter { it.startsWith("rp-sss-v1:") }
        if (valid.isEmpty()) {
            error = if (isZh) "未在二维码中检测到 rp-sss-v1 分片" else "No rp-sss-v1 share found in QR"
            return
        }
        val existing = combineInput.lines().map(String::trim).filter(String::isNotEmpty)
        val merged = (existing + valid).distinct()
        combineInput = merged.joinToString("\n")
        val added = merged.size - existing.size
        error = null
        copiedNotice = if (isZh) "已录入 $added 份分片（当前共 ${merged.size} 份）" else "Added $added share(s) (${merged.size} total)"
    }

    val qrImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true; error = null
            try {
                val decoded = withContext(Dispatchers.Default) {
                    uris.flatMap { uri -> runCatching { OtpQrImageDecoder.decode(context, uri) }.getOrDefault(emptyList()) }
                }
                appendShareTokens(decoded)
            } catch (e: Exception) {
                error = e.message
            } finally {
                busy = false
            }
        }
    }

    if (scanningQr) {
        OtpCameraScanner(
            onClose = { scanningQr = false },
            onResult = { raw ->
                scanningQr = false
                appendShareTokens(listOf(raw))
            }
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        ToolSubpageHeader(title = if (isZh) "门限分片与还原" else "Secret sharing (M-of-N)", onBack = onBack)

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val labels = listOf(if (isZh) "拆分秘密" else "Split", if (isZh) "还原秘密" else "Combine")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                ) {
                    labels.forEachIndexed { idx, label ->
                        ToggleButton(
                            checked = mode == idx,
                            onCheckedChange = { mode = idx; error = null; copiedNotice = null },
                            modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                            shapes = if (idx == 0) ButtonGroupDefaults.connectedLeadingButtonShapes()
                            else ButtonGroupDefaults.connectedTrailingButtonShapes()
                        ) {
                            Text(label)
                        }
                    }
                }

                if (mode == 0) {
                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = secretInput,
                                onValueChange = { secretInput = it; error = null },
                                label = { Text(if (isZh) "主密码、恢复密钥或助记词" else "Master password, recovery key, or seed") },
                                visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showSecret = !showSecret }) {
                                        Icon(
                                            if (showSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = null
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = shareLabel,
                                onValueChange = { shareLabel = it },
                                label = { Text(if (isZh) "分片卡名称（可选，如 MonicaPass 主密码）" else "Card label (optional, e.g. MonicaPass Master)") },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            // Reuse Monica's M3E Slider for N (total) and M (threshold)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(if (isZh) "总分片数 (N)" else "Total shares (N)", style = MaterialTheme.typography.labelLarge)
                                    Text("$totalShares", style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary)
                                }
                                MonicaSlider(
                                    value = totalShares.toFloat(),
                                    onValueChange = {
                                        val n = it.roundToInt().coerceIn(2, 8)
                                        totalShares = n
                                        if (threshold > n) threshold = n
                                    },
                                    valueRange = 2f..8f,
                                    steps = 5,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(if (isZh) "还原门槛 (M)" else "Required to restore (M)", style = MaterialTheme.typography.labelLarge)
                                    Text("$threshold", style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary)
                                }
                                MonicaSlider(
                                    value = threshold.toFloat(),
                                    onValueChange = { threshold = it.roundToInt().coerceIn(2, totalShares) },
                                    valueRange = 2f..totalShares.coerceAtLeast(3).toFloat(),
                                    steps = (totalShares - 3).coerceAtLeast(0),
                                    enabled = totalShares > 2,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Button(
                                onClick = {
                                    error = null
                                    val bytes = secretInput.toByteArray(Charsets.UTF_8)
                                    try {
                                        generated = ShamirSecretSharing.split(bytes, totalShares, threshold)
                                        expandedQr = null
                                    } catch (e: Exception) {
                                        error = e.message
                                    } finally {
                                        bytes.fill(0)
                                    }
                                },
                                enabled = secretInput.isNotEmpty(),
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Text(if (isZh) "生成 $threshold/$totalShares 门限分片" else "Split into $threshold-of-$totalShares shares")
                            }
                        }
                    }

                    copiedNotice?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }

                    if (generated.isNotEmpty()) {
                        val dateTag = remember { SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) }
                        val pdfName = "rosettapass-shamir-cards-$dateTag.pdf"
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    scope.launch {
                                        busy = true; error = null
                                        try {
                                            val pdf = withContext(Dispatchers.Default) {
                                                EmergencyKitPdfGenerator.generateShamirCardsPdf(generated, shareLabel, isZh)
                                            }
                                            if (Build.VERSION.SDK_INT >= 29) {
                                                withContext(Dispatchers.IO) { savePdfToDownloads(context, pdfName, pdf) }
                                            }
                                            pdf.fill(0)
                                            copiedNotice = if (isZh) "已保存可裁剪 A4 分片卡到 Download/RosettaPass/$pdfName" else "Saved printable A4 share cards to Download/RosettaPass/$pdfName"
                                        } catch (e: Exception) {
                                            error = e.message
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                enabled = !busy && Build.VERSION.SDK_INT >= 29,
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.SaveAlt, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isZh) "保存分片卡 PDF" else "Save cards PDF", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        busy = true; error = null
                                        try {
                                            val pdf = withContext(Dispatchers.Default) {
                                                EmergencyKitPdfGenerator.generateShamirCardsPdf(generated, shareLabel, isZh)
                                            }
                                            val file = withContext(Dispatchers.IO) {
                                                ShareExportCache(context.cacheDir).create(pdfName, pdf)
                                            }
                                            pdf.fill(0)
                                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                            val send = Intent(Intent.ACTION_SEND).apply {
                                                type = "application/pdf"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                clipData = ClipData.newRawUri(pdfName, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(send, pdfName))
                                        } catch (e: Exception) {
                                            error = e.message
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                enabled = !busy,
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Share, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isZh) "分享 / 打印" else "Share / Print", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    generated.forEach { share ->
                        val qrOpen = expandedQr == share.index
                        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        text = if (isZh) "分片 ${share.index} / ${share.total}（任凑 ${share.threshold} 份还原）"
                                        else "Share ${share.index} / ${share.total} (need ${share.threshold})",
                                        style = MaterialTheme.typography.titleSmallEmphasized
                                    )
                                    Row {
                                        IconButton(onClick = { expandedQr = if (qrOpen) null else share.index }) {
                                            Icon(Icons.Rounded.QrCode2, contentDescription = "QR")
                                        }
                                        IconButton(onClick = {
                                            copySensitive(context, "RosettaPass Share ${share.index}", share.token)
                                            copiedNotice = if (isZh) "已复制分片 ${share.index}" else "Copied share ${share.index}"
                                        }) {
                                            Icon(Icons.Filled.ContentCopy, contentDescription = if (isZh) "复制" else "Copy")
                                        }
                                    }
                                }
                                Text(
                                    text = share.token,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                AnimatedVisibility(visible = qrOpen) {
                                    QrPreviewBox(share.token)
                                }
                            }
                        }
                    }
                } else {
                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = { scanningQr = true },
                                    enabled = !busy,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.QrCode2, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isZh) "相机扫码" else "Scan QR", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { qrImagePicker.launch(arrayOf("image/*")) },
                                    enabled = !busy,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isZh) "识别图片" else "From image", maxLines = 1)
                                }
                            }
                            val parsedCount = remember(combineInput) {
                                combineInput.lines().map(String::trim).filter { it.startsWith("rp-sss-v1:") }.distinct().size
                            }
                            if (parsedCount > 0) {
                                Text(
                                    text = if (isZh) "已录入 $parsedCount 份不同分片" else "$parsedCount distinct share(s) loaded",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            OutlinedTextField(
                                value = combineInput,
                                onValueChange = { combineInput = it; error = null },
                                label = { Text(if (isZh) "粘贴分片（每行一份 rp-sss-v1:...）" else "Paste shares (one rp-sss-v1:... per line)") },
                                minLines = 4,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    error = null
                                    try {
                                        val bytes = ShamirSecretSharing.combine(combineInput.lines())
                                        recovered = bytes.toString(Charsets.UTF_8)
                                        showRecovered = false
                                        bytes.fill(0)
                                    } catch (e: Exception) {
                                        recovered = null
                                        error = e.message
                                    }
                                },
                                enabled = combineInput.isNotBlank(),
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Text(if (isZh) "离线还原秘密" else "Reconstruct secret")
                            }
                        }
                    }

                    recovered?.let { plain ->
                        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                        Text(if (isZh) "还原成功（CRC32 校验通过）" else "Reconstructed (CRC32 verified)", style = MaterialTheme.typography.titleSmallEmphasized)
                                    }
                                    Row {
                                        IconButton(onClick = { showRecovered = !showRecovered }) {
                                            Icon(if (showRecovered) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = null)
                                        }
                                        IconButton(onClick = {
                                            copySensitive(context, "RosettaPass Secret", plain)
                                            copiedNotice = if (isZh) "已安全复制到剪贴板" else "Copied securely"
                                        }) {
                                            Icon(Icons.Filled.ContentCopy, contentDescription = if (isZh) "复制" else "Copy")
                                        }
                                    }
                                }
                                Text(
                                    text = if (showRecovered) plain else "••••••••••••••••",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                                )
                            }
                        }
                    }
                }

                error?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EmergencyAndShareToolPage(
    staging: StagingRepository.StagingState,
    isZh: Boolean,
    onBack: () -> Unit,
    onPickIntoWorkbench: () -> Unit,
    onOpenWorkbench: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by rememberSaveable { mutableIntStateOf(0) } // 0 = PDF kit, 1 = encrypted share
    var includePasswords by rememberSaveable { mutableStateOf(false) }
    var includeTotpQr by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    // Encrypted share state
    var shareSubMode by rememberSaveable { mutableIntStateOf(0) } // 0 = encrypt, 1 = decrypt
    var passphrase by remember { mutableStateOf("") }
    var encryptedToken by remember { mutableStateOf<String?>(null) }
    var showTokenQr by remember { mutableStateOf(false) }
    var incomingToken by remember { mutableStateOf("") }
    var decryptedItems by remember { mutableStateOf<List<VaultItem>>(emptyList()) }
    var scanningShareQr by remember { mutableStateOf(false) }

    val shareQrImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true; error = null
            try {
                val found = withContext(Dispatchers.Default) {
                    OtpQrImageDecoder.decode(context, uri).firstOrNull { it.trim().startsWith("rp-share-v1:") }
                }
                if (found != null) {
                    incomingToken = found.trim()
                    status = if (isZh) "已从图片识别加密密文，请输入临时口令解密" else "Loaded encrypted snippet from QR image"
                } else {
                    error = if (isZh) "图片中未找到 rp-share-v1 加密密文二维码" else "No rp-share-v1 QR found in image"
                }
            } catch (e: Exception) {
                error = e.message
            } finally {
                busy = false
            }
        }
    }

    if (scanningShareQr) {
        OtpCameraScanner(
            onClose = { scanningShareQr = false },
            onResult = { raw ->
                scanningShareQr = false
                if (raw.trim().startsWith("rp-share-v1:")) {
                    incomingToken = raw.trim()
                    error = null
                    status = if (isZh) "已扫码填入加密密文" else "Scanned encrypted snippet"
                } else {
                    error = if (isZh) "扫描到的不是 rp-share-v1 加密分享码" else "Not a rp-share-v1 share QR"
                }
            }
        )
        return
    }

    val selected = staging.selectedItems

    Column(Modifier.fillMaxSize()) {
        ToolSubpageHeader(title = if (isZh) "应急恢复卡与加密分享" else "Emergency kit & share", onBack = onBack)
        if (busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth())

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val labels = listOf(if (isZh) "应急 PDF 卡" else "Emergency PDF", if (isZh) "加密密文分享" else "Encrypted share")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                ) {
                    labels.forEachIndexed { idx, label ->
                        ToggleButton(
                            checked = mode == idx,
                            onCheckedChange = { mode = idx; error = null; status = null },
                            modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                            shapes = if (idx == 0) ButtonGroupDefaults.connectedLeadingButtonShapes()
                            else ButtonGroupDefaults.connectedTrailingButtonShapes()
                        ) {
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                if (mode == 0) {
                    if (selected.isEmpty()) {
                        EmptyStagingPrompt(
                            hint = if (isZh) "先打开备份并勾选关键账号，即可离线生成可打印的 A4 应急恢复卡 PDF。"
                            else "Open a backup and select key accounts to generate a printable A4 Emergency Kit PDF.",
                            onPick = onPickIntoWorkbench
                        )
                    } else {
                        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = if (isZh) "已选 ${selected.size} 条记录（含 ${selected.count { it.totp != null }} 个 2FA）"
                                    else "${selected.size} selected (${selected.count { it.totp != null }} with 2FA)",
                                    style = MaterialTheme.typography.titleSmallEmphasized
                                )
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(Modifier.weight(1f)) {
                                        Text(if (isZh) "包含明文密码" else "Include plaintext passwords", style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            if (isZh) "默认关闭，仅打印账号、网址与手写主密码区" else "Off by default for safer printing",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(checked = includePasswords, onCheckedChange = { includePasswords = it })
                                }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(if (isZh) "附带 2FA 恢复二维码网格" else "Include 2FA recovery QR grid", style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = includeTotpQr, onCheckedChange = { includeTotpQr = it })
                                }

                                val dateTag = remember { SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) }
                                val fileName = "rosettapass-emergency-kit-$dateTag.pdf"

                                Button(
                                    onClick = {
                                        scope.launch {
                                            busy = true; error = null; status = null
                                            try {
                                                val pdf = withContext(Dispatchers.Default) {
                                                    EmergencyKitPdfGenerator.generatePdf(selected, includePasswords, includeTotpQr, isZh)
                                                }
                                                if (Build.VERSION.SDK_INT >= 29) withContext(Dispatchers.IO) { savePdfToDownloads(context, fileName, pdf) }
                                                pdf.fill(0)
                                                status = if (isZh) "已保存到 Download/RosettaPass/$fileName" else "Saved to Download/RosettaPass/$fileName"
                                            } catch (e: Exception) {
                                                error = e.message
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    },
                                    enabled = !busy && Build.VERSION.SDK_INT >= 29,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Rounded.SaveAlt, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (isZh) "保存 A4 PDF 到下载目录" else "Save A4 PDF to Downloads")
                                }

                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            busy = true; error = null; status = null
                                            try {
                                                val pdf = withContext(Dispatchers.Default) {
                                                    EmergencyKitPdfGenerator.generatePdf(selected, includePasswords, includeTotpQr, isZh)
                                                }
                                                val file = withContext(Dispatchers.IO) {
                                                    ShareExportCache(context.cacheDir).create(fileName, pdf)
                                                }
                                                pdf.fill(0)
                                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                                val send = Intent(Intent.ACTION_SEND).apply {
                                                    type = "application/pdf"
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    clipData = ClipData.newRawUri(fileName, uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(Intent.createChooser(send, fileName))
                                            } catch (e: Exception) {
                                                error = e.message
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    },
                                    enabled = !busy,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                                ) {
                                    Icon(Icons.Rounded.Share, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (isZh) "分享或打印 PDF" else "Share or print PDF")
                                }
                            }
                        }
                    }
                } else {
                    // Encrypted subset share / decrypt
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = shareSubMode == 0,
                            onClick = { shareSubMode = 0; error = null; status = null },
                            label = { Text(if (isZh) "生成加密密文" else "Encrypt selected") },
                            shape = CircleShape
                        )
                        FilterChip(
                            selected = shareSubMode == 1,
                            onClick = { shareSubMode = 1; error = null; status = null },
                            label = { Text(if (isZh) "解密密文导入" else "Decrypt & import") },
                            shape = CircleShape
                        )
                    }

                    if (shareSubMode == 0) {
                        if (selected.isEmpty()) {
                            EmptyStagingPrompt(
                                hint = if (isZh) "先打开备份并勾选 1~10 条需要临时发给家人或另一台设备的账号。"
                                else "Open a backup and select 1–10 records to package into an encrypted share snippet.",
                                onPick = onPickIntoWorkbench
                            )
                        } else {
                            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = if (isZh) "将加密已选的 ${selected.size} 条记录（AES-256-GCM）"
                                        else "Encrypts ${selected.size} selected item(s) with AES-256-GCM",
                                        style = MaterialTheme.typography.titleSmallEmphasized
                                    )
                                    OutlinedTextField(
                                        value = passphrase,
                                        onValueChange = { passphrase = it; error = null },
                                        label = { Text(if (isZh) "临时口令（至少 4 位，另行告知接收方）" else "Temporary passphrase (min 4 chars)") },
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                busy = true; error = null; status = null
                                                try {
                                                    encryptedToken = withContext(Dispatchers.Default) {
                                                        EncryptedShareSnippet.encrypt(selected, passphrase)
                                                    }
                                                    showTokenQr = false
                                                } catch (e: Exception) {
                                                    error = e.message
                                                } finally {
                                                    busy = false
                                                }
                                            }
                                        },
                                        enabled = !busy && passphrase.length >= 4,
                                        shapes = ButtonDefaults.shapes(),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Text(if (isZh) "生成加密分享密文" else "Generate encrypted snippet")
                                    }
                                }
                            }

                            encryptedToken?.let { token ->
                                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(if (isZh) "加密密文（可安全发聊天）" else "Encrypted snippet", style = MaterialTheme.typography.titleSmallEmphasized)
                                            Row {
                                                if (token.length <= 1600) {
                                                    IconButton(onClick = { showTokenQr = !showTokenQr }) {
                                                        Icon(Icons.Rounded.QrCode2, contentDescription = "QR")
                                                    }
                                                }
                                                IconButton(onClick = {
                                                    copySensitive(context, "RosettaPass Encrypted Share", token)
                                                    status = if (isZh) "已复制加密密文" else "Copied encrypted snippet"
                                                }) {
                                                    Icon(Icons.Filled.ContentCopy, contentDescription = if (isZh) "复制" else "Copy")
                                                }
                                            }
                                        }
                                        Text(
                                            text = token,
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        AnimatedVisibility(visible = showTokenQr) {
                                            QrPreviewBox(token)
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = { scanningShareQr = true },
                                        enabled = !busy,
                                        shapes = ButtonDefaults.shapes(),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.QrCode2, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isZh) "相机扫码" else "Scan QR", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = { shareQrImagePicker.launch(arrayOf("image/*")) },
                                        enabled = !busy,
                                        shapes = ButtonDefaults.shapes(),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isZh) "识别图片" else "From image", maxLines = 1)
                                    }
                                }
                                OutlinedTextField(
                                    value = incomingToken,
                                    onValueChange = { incomingToken = it; error = null },
                                    label = { Text(if (isZh) "粘贴 rp-share-v1:... 密文" else "Paste rp-share-v1:... token") },
                                    minLines = 3,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = passphrase,
                                    onValueChange = { passphrase = it; error = null },
                                    label = { Text(if (isZh) "输入临时口令" else "Passphrase") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        scope.launch {
                                            busy = true; error = null; status = null
                                            try {
                                                decryptedItems = withContext(Dispatchers.Default) {
                                                    EncryptedShareSnippet.decrypt(incomingToken, passphrase)
                                                }
                                            } catch (e: Exception) {
                                                decryptedItems = emptyList()
                                                error = e.message
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    },
                                    enabled = !busy && incomingToken.isNotBlank() && passphrase.isNotEmpty(),
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Text(if (isZh) "离线解密预览" else "Decrypt offline")
                                }
                            }
                        }

                        if (decryptedItems.isNotEmpty()) {
                            Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)) {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = if (isZh) "已解密 ${decryptedItems.size} 条记录" else "Decrypted ${decryptedItems.size} record(s)",
                                        style = MaterialTheme.typography.titleSmallEmphasized
                                    )
                                    decryptedItems.take(6).forEach { item ->
                                        Text(
                                            text = "• ${item.title.ifBlank { item.username.ifBlank { "Untitled" } }}",
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            StagingRepository.replaceWith(
                                                VaultBundle(
                                                    sourceLabel = if (isZh) "加密分享 (${decryptedItems.size})" else "Encrypted share (${decryptedItems.size})",
                                                    sourceFormat = FormatId.MONICA_ZIP,
                                                    items = decryptedItems
                                                )
                                            )
                                            onOpenWorkbench()
                                        },
                                        shapes = ButtonDefaults.shapes(),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(if (isZh) "导入工作台（可导出回 MonicaPass）" else "Load into workbench")
                                    }
                                }
                            }
                        }
                    }
                }

                status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
private fun QrPreviewBox(content: String) {
    val bmp: Bitmap? = remember(content) { EmergencyKitPdfGenerator.generateQrBitmap(content, 480) }
    if (bmp != null) {
        Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .background(Color.White, RoundedCornerShape(16.dp))
                    .padding(12.dp)
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "QR",
                    modifier = Modifier.size(210.dp)
                )
            }
        }
    }
}

private fun copySensitive(context: Context, label: String, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText(label, text)
    if (Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    cm.setPrimaryClip(clip)
}

@RequiresApi(29)
private fun savePdfToDownloads(context: Context, fileName: String, bytes: ByteArray) {
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
        put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
        put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/RosettaPass")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: error("Cannot create download entry")
    try {
        context.contentResolver.openOutputStream(uri, "w")?.use { it.write(bytes); it.flush() }
            ?: error("Cannot write PDF")
        context.contentResolver.update(uri, ContentValues().apply {
            put(MediaStore.MediaColumns.IS_PENDING, 0)
        }, null, null)
    } catch (e: Exception) {
        context.contentResolver.delete(uri, null, null)
        throw e
    }
}
