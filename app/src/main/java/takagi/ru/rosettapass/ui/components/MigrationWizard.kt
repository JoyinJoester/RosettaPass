package takagi.ru.rosettapass.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.ui.icons.rounded.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MigrationWizard(items: List<VaultItem>, choose: (FormatId?, FormatId) -> Unit, close: () -> Unit) {
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var step by remember { mutableIntStateOf(0) }
    var source by remember { mutableStateOf<FormatId?>(null) }
    var target by remember { mutableStateOf(FormatId.KEEPASS_KDBX) }
    var pickingSource by remember { mutableStateOf(false) }
    var pickingTarget by remember { mutableStateOf(false) }

    val stepTitles = listOf(
        if (zh) "来源" else "Source",
        if (zh) "目标" else "Target",
        if (zh) "方案" else "Plan"
    )

    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = { Text(if (zh) "迁移向导" else "Migration guide", style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = {
                        IconButton(onClick = close) {
                            Icon(Icons.Rounded.Close, contentDescription = if (zh) "取消" else "Cancel")
                        }
                    }
                )
            },
            bottomBar = {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, tonalElevation = 2.dp) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = close) {
                                Text(if (zh) "取消" else "Cancel")
                            }
                            if (step > 0) {
                                OutlinedButton(
                                    onClick = { step-- },
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text(if (zh) "上一步" else "Back")
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Button(
                                onClick = {
                                    if (step < 2) step++ else {
                                        choose(source, target)
                                        close()
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.heightIn(min = 46.dp)
                            ) {
                                Text(
                                    if (zh) {
                                        if (step < 2) "下一步" else "应用方案"
                                    } else {
                                        if (step < 2) "Next" else "Apply plan"
                                    }
                                )
                            }
                        }
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Segmented 3-step indicator
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        stepTitles.forEachIndexed { index, label ->
                            val active = index == step
                            val done = index < step
                            Surface(
                                onClick = { if (index <= step) step = index },
                                shape = RoundedCornerShape(12.dp),
                                color = when {
                                    active -> MaterialTheme.colorScheme.primaryContainer
                                    done -> MaterialTheme.colorScheme.secondaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "0${index + 1}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = when {
                                            active -> MaterialTheme.colorScheme.onPrimaryContainer
                                            done -> MaterialTheme.colorScheme.onSecondaryContainer
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    when (step) {
                        0 -> {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (zh) "从哪里迁出" else "Choose a source",
                                    style = MaterialTheme.typography.headlineSmall
                                )
                                Text(
                                    text = if (zh) "指定来源格式，或保持自动识别由工具判断。"
                                    else "Pick a source format, or leave auto-detect to inspect the file.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            ToolRow(
                                title = source?.displayName(zh) ?: if (zh) "自动识别文件" else "Detect automatically",
                                subtitle = source?.notes(zh) ?: if (zh) "适用于大多数密码管理器与浏览器备份" else "Works with most password manager & browser exports",
                                icon = source?.icon() ?: Icons.Rounded.Search,
                                onClick = { pickingSource = true },
                                prominent = true,
                                badge = source?.shortBadge,
                                trailing = { Icon(Icons.Rounded.ArrowDropDown, null) }
                            )

                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Column(
                                    Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = if (zh) "常见应用导出入口" else "Where to export in source apps",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    val hints = if (zh) listOf(
                                        "Monica" to "设置 → 备份（优先 ZIP 或加密 ZIP）",
                                        "KeePass" to "直接选择 .kdbx 数据库文件",
                                        "Bitwarden" to "工具 → 导出密码库（优先 JSON）",
                                        "1Password" to "桌面端导出 .1pux 备份",
                                        "浏览器" to "密码管理器 → 导出密码 CSV（非完整浏览器备份）",
                                        "验证器" to "使用原生备份文件或二维码导出"
                                    ) else listOf(
                                        "Monica" to "Settings → Backup (ZIP or encrypted ZIP)",
                                        "KeePass" to "Select your .kdbx database directly",
                                        "Bitwarden" to "Tools → Export vault (prefer JSON)",
                                        "1Password" to "Export .1pux from the desktop app",
                                        "Browsers" to "Password manager → Export passwords CSV",
                                        "Authenticators" to "Use a native backup file or QR export"
                                    )
                                    hints.forEach { (app, path) ->
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            MetaPill(
                                                text = app,
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                contentColor = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = path,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (zh) "菜单名称可能随版本变化。" else "Menu labels may vary by app version.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        1 -> {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (zh) "选择接收格式" else "Choose a destination",
                                    style = MaterialTheme.typography.headlineSmall
                                )
                                Text(
                                    text = if (zh) "优先选择可加密且能保留更多字段的格式，最终以接收应用支持为准。"
                                    else "Prefer encrypted formats that retain richer fields; confirm compatibility in the destination app.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            ToolRow(
                                title = target.displayName(zh),
                                subtitle = target.notes(zh),
                                icon = target.icon(),
                                onClick = { pickingTarget = true },
                                prominent = true,
                                badge = ".${target.defaultExtension}",
                                trailing = { Icon(Icons.Rounded.ArrowDropDown, null) }
                            )

                            val suggestion = when {
                                items.any { it.attachments.isNotEmpty() || it.history.isNotEmpty() || it.tags.isNotEmpty() || it.structuredFields.isNotEmpty() } -> FormatId.KEEPASS_KDBX
                                items.isNotEmpty() && items.all { it.type == ItemType.TOTP } -> FormatId.TWO_FAS_ENCRYPTED
                                else -> FormatId.BITWARDEN_JSON_ENCRYPTED
                            }
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f))
                            ) {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Verified,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        Text(
                                            text = if (zh) "保守推荐格式" else "Conservative recommendation",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                    Text(
                                        text = suggestion.notes(zh),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                    )
                                    FilledTonalButton(
                                        onClick = { target = suggestion },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text((if (zh) "使用建议：" else "Use suggestion: ") + suggestion.displayName(zh))
                                    }
                                }
                            }
                        }

                        else -> {
                            Text(
                                text = if (zh) "检查并开始" else "Review and start",
                                style = MaterialTheme.typography.headlineSmall
                            )

                            // Transfer Blueprint Card
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                            ) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = if (zh) "来源" else "Source",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                        )
                                        Text(
                                            text = source?.displayName(zh) ?: if (zh) "自动识别" else "Auto-detect",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = if (zh) "目标" else "Destination",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                        )
                                        Text(
                                            text = target.displayName(zh),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Column(
                                    Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (zh) "接下来将按顺序完成" else "Migration checklist",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    val steps = if (zh) listOf(
                                        "导入来源文件（支持一次多选与加密解密）",
                                        "处理重复记录并检查来源核算提示",
                                        "在预览中筛选、编辑或整理分组与标签",
                                        "查看逐项转换检查，确认字段保留范围",
                                        "保存或分享输出文件，并在目标应用完成核验"
                                    ) else listOf(
                                        "Import source files (multi-select and decryption supported)",
                                        "Resolve any duplicates and check source accounting",
                                        "Inspect, filter, edit, or organize folders and tags",
                                        "Review field-by-field conversion audit before export",
                                        "Save or share the output and verify restoration in the target app"
                                    )
                                    steps.forEachIndexed { idx, line ->
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Text(
                                                text = "0${idx + 1}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = line,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.75f)
                            ) {
                                Row(
                                    Modifier.padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        Icons.Rounded.Shield,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                    Text(
                                        text = if (zh) "请保留原备份，直到目标应用中账号、附件及验证码核验完成。应用方案后仍可随时修改。"
                                        else "Keep your original backup until accounts, attachments and OTP codes are verified in the destination app. You can adjust this plan anytime.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (pickingSource) {
        FormatPickerSheet(
            selected = source,
            isZh = zh,
            importing = true,
            onSelect = { source = it; pickingSource = false },
            onDismiss = { pickingSource = false }
        )
    }
    if (pickingTarget) {
        FormatPickerSheet(
            selected = target,
            isZh = zh,
            importing = false,
            onSelect = { it?.let { picked -> target = picked }; pickingTarget = false },
            onDismiss = { pickingTarget = false }
        )
    }
}
