package takagi.ru.rosettapass.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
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
    staging: StagingRepository.StagingState, ui: ConverterUiState,
    onImportCxf: (Boolean) -> Unit, onPickFile: (Boolean) -> Unit,
    onSelectImportOverride: (FormatId?) -> Unit, onSelectTargetFormat: (FormatId) -> Unit,
    onOpenInspector: () -> Unit, onExportFile: () -> Unit, onShareFile: () -> Unit,
    onRefreshCxf: () -> Unit, onWipeAll: () -> Unit, modifier: Modifier = Modifier,
    onRetryQueued: (String) -> Unit = {}, onResumeQueue: () -> Unit = {},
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
    val forecast = remember(selected, ui.targetFormat, isZh) { FormatRegistry.forecastCompatibility(selected, ui.targetFormat, isZh) }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.padding(top = 12.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(if (hasData) R.string.conversion_title else R.string.home_title), style = MaterialTheme.typography.headlineLarge)
                    Text(stringResource(if (hasData) R.string.conversion_subtitle else R.string.home_subtitle),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = { showWizard = true }, enabled = !ui.isBusy, modifier = Modifier.fillMaxWidth()) { Text(if(isZh) "迁移向导" else "Migration guide") }
                OutlinedButton(onClick = onCustomCsv, enabled = !ui.isBusy, modifier = Modifier.fillMaxWidth()) { Text(if(isZh) "自定义 CSV 映射导入" else "Import with CSV mapping") }
                if (ui.importQueue.isNotEmpty()) {
                    Text(if (isZh) "文件队列" else "File queue", style = MaterialTheme.typography.titleMedium)
                    ui.importQueue.forEach { file ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("${file.label} · ${when(file.status) {
                                takagi.ru.rosettapass.state.QueueStatus.WAITING -> if(isZh) "等待" else "Waiting"
                                takagi.ru.rosettapass.state.QueueStatus.ACTIVE -> if(isZh) "处理中" else "Processing"
                                takagi.ru.rosettapass.state.QueueStatus.DONE -> if(isZh) "完成" else "Done"
                                takagi.ru.rosettapass.state.QueueStatus.FAILED -> if(isZh) "失败" else "Failed"
                                takagi.ru.rosettapass.state.QueueStatus.SKIPPED -> if(isZh) "已跳过" else "Skipped"
                            }}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            if(file.status == takagi.ru.rosettapass.state.QueueStatus.FAILED)
                                TextButton(onClick = { onRetryQueued(file.id) }, enabled = !ui.isBusy) { Text(if(isZh) "重试" else "Retry") }
                        }
                    }
                    if(ui.queuePaused) TextButton(onClick = onResumeQueue) { Text(if(isZh) "继续队列" else "Resume queue") }
                }
                if (!hasData) {
                    ImportPanel(ui.isBusy, isZh, ui.selectedImportOverride, onSelectImportOverride,
                        { onImportCxf(false) }, { onPickFile(false) })
                    OutlinedButton(onClick = onImportQr, enabled = !ui.isBusy, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.QrCode2, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.qr_import))
                    }
                    SectionLabel(stringResource(R.string.quick_import))
                    val shortcuts = listOf(FormatId.MONICA_ZIP, FormatId.KEEPASS_KDBX, FormatId.BITWARDEN_JSON, FormatId.CHROME_CSV)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        shortcuts.chunked(2).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { format ->
                                    Surface(onClick = {
                                        // Monica has several envelope types; retain content detection for that family.
                                        if (format == FormatId.CHROME_CSV) showBrowserFormats = true
                                        else {
                                            onSelectImportOverride(if (format == FormatId.MONICA_ZIP) null else format)
                                            onPickFile(false)
                                        }
                                    }, enabled = !ui.isBusy,
                                        shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier.weight(1f)) {
                                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Icon(format.icon(), null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
                                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Text(when (format) { FormatId.MONICA_ZIP -> "Monica"; FormatId.KEEPASS_KDBX -> "KeePass"
                                                    FormatId.BITWARDEN_JSON -> "Bitwarden"; else -> if (isZh) "浏览器密码" else "Browser passwords" }, style = MaterialTheme.typography.titleSmall)
                                                Text(when (format) { FormatId.MONICA_ZIP -> "ZIP · JSON · CSV"; FormatId.KEEPASS_KDBX -> "KDBX"
                                                    FormatId.BITWARDEN_JSON -> "JSON"; else -> "Via · Chrome · Firefox · Safari" }, style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Shield, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(stringResource(R.string.local_processing_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    SectionLabel(stringResource(R.string.step_source))
                    LoadedSourceCard(staging.sources, ui.isBusy, isZh, { onImportCxf(true) }, { onPickFile(true) }, onWipeAll)
                    TextButton(onClick = onImportQr, enabled = !ui.isBusy) { Text(stringResource(R.string.qr_import)) }
                    if(selected.any { it.totp != null }) OutlinedButton(onClick = { showOtpWorkspace = true }, enabled = !ui.isBusy) { Text(if(isZh) "验证器迁移与核验" else "Authenticator migration and verification") }
                    SectionLabel(stringResource(R.string.step_inspect))
                    InspectSummaryCard(staging, onOpenInspector)
                    SectionLabel(stringResource(R.string.step_target))
                    TargetSelectorSection(ui.targetFormat, isZh, onSelectTargetFormat, enabled = !ui.isBusy)
                    Text(ui.targetFormat.notes(isZh), Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (forecast.warnings.isNotEmpty()) NoticePanel(stringResource(R.string.compat_warnings_title), forecast.warnings)
                    OutlinedButton(onClick = { showConversionReview = true }, enabled = !ui.isBusy && selected.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()) {
                        Text(if (isZh) "逐项转换检查" else "Review each converted field")
                    }
                    Row {
                        TextButton(onClick = { onExportReport(false) }, enabled = !ui.isBusy) { Text(if(isZh) "导出匿名报告" else "Export anonymous report") }
                        TextButton(onClick = { onExportReport(true) }, enabled = !ui.isBusy) { Text(if(isZh) "报告包含标题" else "Report with titles") }
                    }
                    if (ui.targetFormat == FormatId.CXF_SYSTEM) {
                        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(stringResource(if (ui.cxfRegistered) R.string.action_cxf_ready_title else R.string.cxf_not_ready), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.action_cxf_ready_desc, selected.size), style = MaterialTheme.typography.bodyMedium)
                                ui.cxfStatusError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                                TextButton(onClick = onRefreshCxf, enabled = !ui.isBusy) { Text(stringResource(R.string.action_cxf_reregister)) }
                            }
                        }
                    }
                    ui.lastExportResult?.let { result ->
                        ToolRow(if (result.shared) { if (isZh) "已发起分享" else "Share started" } else stringResource(R.string.export_success_title),
                            if (result.shared) { if (isZh) "已生成 ${result.count} 条记录；请在接收应用中确认。" else "Generated ${result.count} records; confirm receipt in the destination app." }
                            else stringResource(R.string.export_success_message, result.count, result.format.displayName(isZh)),
                            Icons.Rounded.Check, {}, enabled = false, trailing = {})
                        if (result.warnings.isNotEmpty()) NoticePanel(stringResource(R.string.export_notes), result.warnings)
                    }
                }
            }
            if (ui.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (hasData && ui.targetFormat != FormatId.CXF_SYSTEM) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.compat_will_export, forecast.exportableCount), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = onExportFile, enabled = !ui.isBusy && forecast.exportableCount > 0,
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp), shape = RoundedCornerShape(18.dp)) {
                                Icon(Icons.Rounded.SaveAlt, null, Modifier.size(20.dp)); Spacer(Modifier.width(10.dp))
                                Text(stringResource(R.string.action_export_file))
                            }
                            FilledTonalIconButton(onClick = onShareFile, enabled = !ui.isBusy && forecast.exportableCount > 0,
                                modifier = Modifier.size(52.dp), shape = RoundedCornerShape(18.dp)) {
                                Icon(Icons.Rounded.Share, stringResource(R.string.action_share_file))
                            }
                        }
                        if(android.os.Build.VERSION.SDK_INT >= 29) TextButton(onClick = onSaveDownloads,
                            enabled = !ui.isBusy && forecast.exportableCount > 0, modifier = Modifier.fillMaxWidth()) {
                            Text(if(isZh) "保存到下载目录" else "Save to Downloads")
                        }
                    }
                }
            }
        }
    }
    if(showWizard) MigrationWizard(staging.items, { source, target ->
        onSelectImportOverride(source); onSelectTargetFormat(target)
        if(!hasData) onPickFile(false)
    }, { showWizard = false })
    if(showOtpWorkspace) OtpWorkspace(selected, { showOtpWorkspace = false })
    if (showBrowserFormats) FormatPickerSheet(ui.selectedImportOverride, isZh, importing = true,
        onSelect = { format -> onSelectImportOverride(format); showBrowserFormats = false; onPickFile(false) },
        onDismiss = { showBrowserFormats = false }, allowedFormats = BrowserCsvAdapter.formats)
    if (showConversionReview) ConversionReview(selected, ui.targetFormat, { showConversionReview = false })
}
