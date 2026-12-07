package takagi.ru.rosettapass.ui.screens

import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.codec.csv.BrowserCsvAdapter
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.state.ConverterUiState
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.ui.components.*
import takagi.ru.rosettapass.ui.icons.rounded.*

@Composable
fun ConverterScreen(
    staging: StagingRepository.StagingState,
    ui: ConverterUiState,
    onImportCxf: (Boolean) -> Unit,
    onPickFile: (Boolean) -> Unit,
    onSelectImportOverride: (FormatId?) -> Unit,
    onSelectTargetFormat: (FormatId) -> Unit,
    onOpenInspector: () -> Unit,
    onExportFile: () -> Unit,
    onShareFile: () -> Unit,
    onRefreshCxf: () -> Unit,
    onWipeAll: () -> Unit,
    modifier: Modifier = Modifier,
    onRetryQueued: (String) -> Unit = {},
    onResumeQueue: () -> Unit = {},
    onCustomCsv: () -> Unit = {},
    onExportReport: (Boolean) -> Unit = {},
    onSaveDownloads: () -> Unit = {},
    onImportQr: () -> Unit = {}
) {
    val isZh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    val hasData = staging.items.isNotEmpty()
    var showWizard by rememberSaveable { mutableStateOf(false) }
    var showOtpWorkspace by remember { mutableStateOf(false) }
    var showBrowserFormats by rememberSaveable { mutableStateOf(false) }
    var showConversionReview by rememberSaveable { mutableStateOf(false) }
    val selected = staging.selectedItems
    val forecast = remember(selected, ui.targetFormat, isZh) {
        FormatRegistry.forecastCompatibility(selected, ui.targetFormat, isZh)
    }

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (!hasData) {
                    // --- EMPTY WORKBENCH STATE ---
                    Column(
                        Modifier.padding(top = 8.dp, bottom = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill(
                            text = if (isZh) "完全离线 · 凭证仅暂存内存" else "Offline · Staged in RAM only",
                            icon = Icons.Rounded.Shield
                        )
                        Text(
                            text = stringResource(R.string.home_title),
                            style = MaterialTheme.typography.headlineLarge
                        )
                        Text(
                            text = stringResource(R.string.home_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (ui.importQueue.isNotEmpty()) {
                        ImportQueueCard(
                            queue = ui.importQueue,
                            queuePaused = ui.queuePaused,
                            isBusy = ui.isBusy,
                            isZh = isZh,
                            onRetryQueued = onRetryQueued,
                            onResumeQueue = onResumeQueue
                        )
                    }

                    // Primary import deck (File + Format override)
                    ImportPanel(
                        isBusy = ui.isBusy,
                        isZh = isZh,
                        selectedOverride = ui.selectedImportOverride,
                        onSelectOverride = onSelectImportOverride,
                        onImportCxf = { onImportCxf(false) },
                        onPickFile = { onPickFile(false) },
                        includeCxfRow = false
                    )

                    // Alternative import methods grouped cleanly
                    SectionLabel(if (isZh) "其他导入方式" else "Other import methods")
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        ToolRow(
                            title = stringResource(R.string.qr_import),
                            subtitle = if (isZh) "扫码、选图或粘贴 Google / otpauth 链接" else "Scan, choose images, or paste otpauth links",
                            icon = Icons.Rounded.QrCode2,
                            onClick = onImportQr,
                            enabled = !ui.isBusy,
                            shape = groupedItemShape(0, 3)
                        )
                        ToolRow(
                            title = if (isZh) "自定义 CSV 映射导入" else "Import with CSV mapping",
                            subtitle = if (isZh) "指定任意列与编码，可保存无凭证模板" else "Map unknown columns & save credential-free templates",
                            icon = Icons.Rounded.TableChart,
                            onClick = onCustomCsv,
                            enabled = !ui.isBusy,
                            shape = groupedItemShape(1, 3)
                        )
                        ToolRow(
                            title = stringResource(R.string.action_cxf_import),
                            subtitle = stringResource(R.string.action_cxf_import_sub),
                            icon = Icons.Rounded.SwapHoriz,
                            onClick = { onImportCxf(false) },
                            enabled = !ui.isBusy,
                            badge = "CXF",
                            shape = groupedItemShape(2, 3)
                        )
                    }

                    // Quick familiar backup shortcuts
                    SectionLabel(stringResource(R.string.quick_import))
                    QuickImportGrid(
                        isBusy = ui.isBusy,
                        isZh = isZh,
                        onPickShortcut = { format ->
                            if (format == FormatId.CHROME_CSV) {
                                showBrowserFormats = true
                            } else {
                                onSelectImportOverride(if (format == FormatId.MONICA_ZIP) null else format)
                                onPickFile(false)
                            }
                        }
                    )

                    // Quiet migration guide entry at the bottom
                    Surface(
                        onClick = { showWizard = true },
                        enabled = !ui.isBusy,
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { role = Role.Button }
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Info,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (isZh) "迁移向导" else "Migration guide",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (isZh) "三步选择来源导出方式与推荐目标格式" else "3-step export walkthrough and destination recommendation",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.local_processing_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                } else {
                    // --- LOADED MIGRATION WORKSPACE ---
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.conversion_title),
                                style = MaterialTheme.typography.headlineMedium
                            )
                            Text(
                                text = stringResource(R.string.conversion_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AssistChip(
                            onClick = { showWizard = true },
                            enabled = !ui.isBusy,
                            label = { Text(if (isZh) "迁移向导" else "Migration guide") },
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    if (ui.importQueue.isNotEmpty()) {
                        ImportQueueCard(
                            queue = ui.importQueue,
                            queuePaused = ui.queuePaused,
                            isBusy = ui.isBusy,
                            isZh = isZh,
                            onRetryQueued = onRetryQueued,
                            onResumeQueue = onResumeQueue
                        )
                    }

                    // STEP 01: SOURCE
                    PipelineStepHeader(
                        stepNumber = "01",
                        title = stringResource(R.string.step_source),
                        trailing = if (staging.dirty) {
                            {
                                MetaPill(
                                    text = if (isZh) "未保存" else "Unsaved",
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        } else null
                    )
                    LoadedSourceCard(
                        sources = staging.sources,
                        isBusy = ui.isBusy,
                        isZh = isZh,
                        onAppendCxf = { onImportCxf(true) },
                        onAppendFile = { onPickFile(true) },
                        onWipeAll = onWipeAll,
                        onAppendQr = onImportQr,
                        onAppendCsv = onCustomCsv
                    )

                    // STEP 02: INSPECT & ORGANIZE
                    PipelineStepHeader(
                        stepNumber = "02",
                        title = stringResource(R.string.step_inspect)
                    )
                    InspectSummaryCard(staging, onOpenInspector)

                    if (selected.any { it.totp != null }) {
                        ToolRow(
                            title = if (isZh) "验证器迁移与核验" else "Authenticator migration and verification",
                            subtitle = if (isZh) "逐个展示标准 OTP 二维码并对照实时验证码" else "Show standard OTP QR codes & verify live codes one by one",
                            icon = Icons.Rounded.QrCode2,
                            onClick = { showOtpWorkspace = true },
                            enabled = !ui.isBusy,
                            badge = "${selected.count { it.totp != null }}"
                        )
                    }

                    // STEP 03: DESTINATION & VERIFICATION
                    PipelineStepHeader(
                        stepNumber = "03",
                        title = stringResource(R.string.step_target)
                    )
                    TargetSelectorSection(
                        selectedTarget = ui.targetFormat,
                        isZh = isZh,
                        onSelectTarget = onSelectTargetFormat,
                        enabled = !ui.isBusy
                    )
                    Text(
                        text = ui.targetFormat.notes(isZh),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    if (forecast.warnings.isNotEmpty()) {
                        NoticePanel(
                            title = stringResource(R.string.compat_warnings_title),
                            messages = forecast.warnings
                        )
                    }

                    // Grouped Pre-export Audit & Reports (secondary, organized, non-competing)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        ToolRow(
                            title = if (isZh) "逐项转换检查" else "Review each converted field",
                            subtitle = if (isZh) "导出前按字段预演保留、映射与丢失情况" else "Preview field retention, mapping, and loss per record",
                            icon = Icons.Rounded.Verified,
                            onClick = { showConversionReview = true },
                            enabled = !ui.isBusy && selected.isNotEmpty(),
                            shape = groupedItemShape(0, 2)
                        )
                        ReportExportRow(
                            enabled = !ui.isBusy,
                            isZh = isZh,
                            onExportReport = onExportReport,
                            shape = groupedItemShape(1, 2)
                        )
                    }

                    if (ui.targetFormat == FormatId.CXF_SYSTEM) {
                        CxfReadyCard(
                            registered = ui.cxfRegistered,
                            selectedCount = selected.size,
                            error = ui.cxfStatusError,
                            isBusy = ui.isBusy,
                            isZh = isZh,
                            onRefresh = onRefreshCxf
                        )
                    }

                    ui.lastExportResult?.let { result ->
                        ExportResultCard(result = result, isZh = isZh)
                    }
                }
            }

            if (ui.isBusy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            if (hasData && ui.targetFormat != FormatId.CXF_SYSTEM) {
                ExportActionDock(
                    exportableCount = forecast.exportableCount,
                    targetFormat = ui.targetFormat,
                    isBusy = ui.isBusy,
                    isZh = isZh,
                    onExportFile = onExportFile,
                    onShareFile = onShareFile,
                    onSaveDownloads = onSaveDownloads
                )
            }
        }
    }

    if (showWizard) {
        MigrationWizard(
            items = staging.items,
            choose = { source, target ->
                onSelectImportOverride(source)
                onSelectTargetFormat(target)
                if (!hasData) onPickFile(false)
            },
            close = { showWizard = false }
        )
    }
    if (showOtpWorkspace) {
        OtpWorkspace(selected, { showOtpWorkspace = false })
    }
    if (showBrowserFormats) {
        FormatPickerSheet(
            selected = ui.selectedImportOverride,
            isZh = isZh,
            importing = true,
            onSelect = { format ->
                onSelectImportOverride(format)
                showBrowserFormats = false
                onPickFile(false)
            },
            onDismiss = { showBrowserFormats = false },
            allowedFormats = BrowserCsvAdapter.formats
        )
    }
    if (showConversionReview) {
        ConversionReview(selected, ui.targetFormat, { showConversionReview = false })
    }
}

@Composable
private fun QuickImportGrid(
    isBusy: Boolean,
    isZh: Boolean,
    onPickShortcut: (FormatId) -> Unit
) {
    val shortcuts = listOf(
        FormatId.MONICA_ZIP,
        FormatId.KEEPASS_KDBX,
        FormatId.BITWARDEN_JSON,
        FormatId.CHROME_CSV
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shortcuts.chunked(2).forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { format ->
                    val title = when (format) {
                        FormatId.MONICA_ZIP -> "Monica"
                        FormatId.KEEPASS_KDBX -> "KeePass"
                        FormatId.BITWARDEN_JSON -> "Bitwarden"
                        else -> if (isZh) "浏览器密码" else "Browser passwords"
                    }
                    val badge = when (format) {
                        FormatId.MONICA_ZIP -> "ZIP · JSON · CSV"
                        FormatId.KEEPASS_KDBX -> "KDBX4"
                        FormatId.BITWARDEN_JSON -> "JSON"
                        else -> "Via · Chrome · Safari"
                    }
                    Surface(
                        onClick = { onPickShortcut(format) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics { role = Role.Button }
                    ) {
                        Column(
                            Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            WorkbenchIconBox(icon = format.icon(), sizeDp = 36)
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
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

@Composable
private fun ReportExportRow(
    enabled: Boolean,
    isZh: Boolean,
    onExportReport: (Boolean) -> Unit,
    shape: RoundedCornerShape
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Rounded.Description,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (isZh) "迁移核对报告 (JSON)" else "Migration report (JSON)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalButton(
                    onClick = { onExportReport(false) },
                    enabled = enabled,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (isZh) "导出匿名报告" else "Export anonymous report",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                OutlinedButton(
                    onClick = { onExportReport(true) },
                    enabled = enabled,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (isZh) "报告包含标题" else "Report with titles",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun CxfReadyCard(
    registered: Boolean,
    selectedCount: Int,
    error: String?,
    isBusy: Boolean,
    isZh: Boolean,
    onRefresh: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    if (registered) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = if (registered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                )
                Text(
                    text = stringResource(if (registered) R.string.action_cxf_ready_title else R.string.cxf_not_ready),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                MetaPill(
                    text = if (isZh) "实验性" else "Experimental",
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            Text(
                text = stringResource(R.string.action_cxf_ready_desc, selectedCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            error?.let {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            OutlinedButton(
                onClick = onRefresh,
                enabled = !isBusy,
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_cxf_reregister))
            }
        }
    }
}

@Composable
private fun ExportResultCard(
    result: takagi.ru.rosettapass.state.ExportResultBanner,
    isZh: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f))
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                WorkbenchIconBox(
                    icon = if (result.shared) Icons.Rounded.Share else Icons.Rounded.Check,
                    sizeDp = 38,
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (result.shared) {
                            if (isZh) "已发起分享" else "Share started"
                        } else {
                            stringResource(R.string.export_success_title)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = if (result.shared) {
                            if (isZh) "已生成 ${result.count} 条记录；请在接收应用中确认。"
                            else "Generated ${result.count} records; confirm receipt in the destination app."
                        } else {
                            stringResource(R.string.export_success_message, result.count, result.format.displayName(isZh))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                    )
                }
            }
        }
        if (result.warnings.isNotEmpty()) {
            NoticePanel(stringResource(R.string.export_notes), result.warnings)
        }
    }
}

@Composable
private fun ExportActionDock(
    exportableCount: Int,
    targetFormat: FormatId,
    isBusy: Boolean,
    isZh: Boolean,
    onExportFile: () -> Unit,
    onShareFile: () -> Unit,
    onSaveDownloads: () -> Unit
) {
    val canExport = !isBusy && exportableCount > 0
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 2.dp
    ) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.compat_will_export, exportableCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    MetaPill(
                        text = targetFormat.shortBadge,
                        mono = true,
                        icon = if (targetFormat.requiresPasswordOnExport) Icons.Rounded.Lock else null,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onExportFile,
                        enabled = canExport,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_export_file),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalIconButton(
                        onClick = onShareFile,
                        enabled = canExport,
                        modifier = Modifier.size(50.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.action_share_file)
                        )
                    }
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    FilledTonalButton(
                        onClick = onSaveDownloads,
                        enabled = canExport,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isZh) "保存到下载目录" else "Save to Downloads",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}
