package takagi.ru.rosettapass

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import takagi.ru.rosettapass.state.ConverterViewModel
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.ui.components.EncryptExportDialog
import takagi.ru.rosettapass.ui.components.ImportMergeReview
import takagi.ru.rosettapass.ui.components.ItemInspectorSheet
import takagi.ru.rosettapass.ui.components.OperationProgressDialog
import takagi.ru.rosettapass.ui.components.RosettaNavigation
import takagi.ru.rosettapass.ui.components.RosettaTopBar
import takagi.ru.rosettapass.ui.components.UnlockFileDialog
import takagi.ru.rosettapass.ui.screens.ConverterScreen
import takagi.ru.rosettapass.ui.screens.FormatsGuideScreen
import takagi.ru.rosettapass.ui.screens.OtpQrImportScreen
import takagi.ru.rosettapass.ui.screens.SettingsScreen
import takagi.ru.rosettapass.ui.screens.ToolsScreen
import takagi.ru.rosettapass.ui.theme.RosettaPassTheme

class MainActivity : SessionActivity() {
    private val viewModel: ConverterViewModel by viewModels()
    override val handingOff: Boolean get() = viewModel.externalHandoff
    override fun clearSession(): Boolean {
        if (viewModel.ui.value.isBusy) return false
        return viewModel.wipeAll(this, "任务已清空 / Session cleared")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if ((application as RosettaPassApp).workflow.state.value.screenshotProtection) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= 31) window.setHideOverlayWindows(true)
        viewModel.initialize(this)

        if (savedInstanceState == null) handleIncomingIntent(intent)

        setContent {
            RosettaPassTheme {
                GuardSession {
                    RosettaPassMainShell(
                        activity = this,
                        viewModel = viewModel
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        if (uri != null) {
            val mime = runCatching { contentResolver.getType(uri) }.getOrNull() ?: intent.type
            if (mime?.startsWith("image/") == true) viewModel.readQrImages(this, listOf(uri))
            else viewModel.requestIncoming(this, listOf(uri), external = true)
        } else {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf {
                it.trim().startsWith("otpauth://", true) || it.trim().startsWith("otpauth-migration://", true)
            }?.let(viewModel::readQrText)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RosettaPassMainShell(
    activity: FragmentActivity,
    viewModel: ConverterViewModel
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val isZh = locale?.language?.startsWith("zh") == true

    val staging by viewModel.staging.collectAsState()
    val ui by viewModel.ui.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(selectedTab != 0) { selectedTab = 0 }
    val app = context.applicationContext as RosettaPassApp
    val appearanceSettings = app.appearance
    val appearance by appearanceSettings.state.collectAsState()
    val workflowConfig by app.workflow.state.collectAsState()
    LaunchedEffect(workflowConfig.screenshotProtection) {
        if (workflowConfig.screenshotProtection) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
    var showInspector by remember { mutableStateOf(false) }
    var pendingAppendMode by rememberSaveable { mutableStateOf(false) }
    var launchedExportId by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    var exportBarHeightPx by remember { mutableIntStateOf(0) }
    val exportBarInset = with(androidx.compose.ui.platform.LocalDensity.current) {
        if (selectedTab == 0 && staging.items.isNotEmpty() && ui.targetFormat != takagi.ru.rosettapass.model.FormatId.CXF_SYSTEM)
            exportBarHeightPx.toDp() else 0.dp
    }

    LaunchedEffect(Unit) {
        viewModel.refreshCxfRegistration(context)
    }

    LaunchedEffect(ui.snackbarMessage) {
        val msg = ui.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        viewModel.externalHandoff = false
        if (uris.isNotEmpty()) viewModel.requestIncoming(context, uris, append = pendingAppendMode)
        else viewModel.cancelFilePicker()
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        viewModel.externalHandoff = false
        val payload = ui.pendingSavePayload
        if (uri != null && payload != null) {
            viewModel.writeExportToUri(context, uri, payload)
        } else {
            payload?.bytes?.fill(0)
            viewModel.consumePendingSave()
        }
    }

    val customCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        viewModel.externalHandoff = false
        if (uri != null) viewModel.handleCustomCsv(context, uri)
    }

    LaunchedEffect(ui.pendingSavePayload) {
        val payload = ui.pendingSavePayload ?: return@LaunchedEffect
        if (launchedExportId == payload.id) return@LaunchedEffect
        if (ui.exportToShareAfterEncrypt) {
            try {
                val file = viewModel.createTempShareFile(context, payload)
                val shareUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = payload.format.mimeType
                    putExtra(Intent.EXTRA_STREAM, shareUri)
                    clipData = ClipData.newRawUri(payload.suggestedName, shareUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(sendIntent, payload.suggestedName))
                launchedExportId = payload.id
                viewModel.completeShare(context, payload)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                viewModel.reportShareFailure(error)
            }
        } else if (ui.saveToDownloads) {
            launchedExportId = payload.id
            viewModel.writeExportToDownloads(context, payload)
        } else {
            launchedExportId = payload.id
            viewModel.externalHandoff = true
            createDocumentLauncher.launch(payload.suggestedName)
        }
    }

    val wipeMessage = stringResource(R.string.wipe_success)
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val scaleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

    AnimatedContent(
        targetState = ui.qrImportOpen,
        transitionSpec = {
            if (targetState) {
                (slideInVertically(spatialSpec) { it / 8 } + fadeIn(effectsSpec)) togetherWith
                    (scaleOut(scaleSpec, targetScale = 0.96f) + fadeOut(effectsSpec))
            } else {
                (scaleIn(scaleSpec, initialScale = 0.96f) + fadeIn(effectsSpec)) togetherWith
                    (slideOutVertically(spatialSpec) { it / 8 } + fadeOut(effectsSpec))
            }
        },
        label = "qrScreenTransition"
    ) { qrOpen ->
        if (qrOpen) {
            OtpQrImportScreen(
                ui,
                viewModel::closeQrImport,
                viewModel::readQrText,
                { viewModel.readQrImages(context, it) },
                viewModel::clearQrImport,
                { viewModel.confirmQrImport(context); selectedTab = 0 }
            )
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.surface,
                snackbarHost = {
                    // Keep status messages above the measured action dock, including at large DPI/font sizes.
                    SnackbarHost(snackbarHostState, Modifier.padding(bottom = exportBarInset))
                },
                topBar = {
                    if (selectedTab != 3) {
                        RosettaTopBar(
                            onOpenSettings = { selectedTab = 3 },
                            stagedCount = staging.items.size,
                            isDirty = staging.dirty
                        )
                    }
                },
                bottomBar = {
                    RosettaNavigation(
                        selectedTab = selectedTab,
                        onSelectTab = { selectedTab = it },
                        stagedCount = staging.items.size
                    )
                }
            ) { padding ->
                AnimatedContent(
                    targetState = selectedTab,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    transitionSpec = {
                        val direction = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(spatialSpec) { direction * (it / 10) } +
                            scaleIn(scaleSpec, initialScale = 0.97f) +
                            fadeIn(effectsSpec)) togetherWith
                            (slideOutHorizontally(spatialSpec) { -direction * (it / 12) } +
                                scaleOut(scaleSpec, targetScale = 0.98f) +
                                fadeOut(effectsSpec))
                    },
                    label = "mainTabTransition"
                ) { tab ->
                    when (tab) {
                        0 -> ConverterScreen(
                            staging = staging,
                            ui = ui,
                            onImportCxf = { append -> viewModel.importViaCxf(activity, append) },
                            onPickFile = { append ->
                                pendingAppendMode = append
                                viewModel.externalHandoff = true
                                openDocumentLauncher.launch(arrayOf("*/*"))
                            },
                            onSelectImportOverride = viewModel::setImportFormatOverride,
                            onSelectTargetFormat = viewModel::setTargetFormat,
                            onOpenInspector = { showInspector = true },
                            onExportFile = { viewModel.beginPickerExport(false) },
                            onShareFile = { viewModel.beginPickerExport(true) },
                            onSaveDownloads = viewModel::beginDownloadsExport,
                            onRefreshCxf = { viewModel.refreshCxfRegistration(context) },
                            onWipeAll = { viewModel.requestWipe(context, wipeMessage) },
                            onRetryQueued = viewModel::retryQueued,
                            onResumeQueue = viewModel::resumeQueue,
                            onCustomCsv = {
                                viewModel.externalHandoff = true
                                customCsvLauncher.launch(arrayOf("*/*"))
                            },
                            onExportReport = viewModel::prepareReport,
                            onImportQr = { selectedTab = 0; viewModel.openQrImport() },
                            onExportBarHeight = { exportBarHeightPx = it }
                        )

                        1 -> ToolsScreen(
                            staging = staging,
                            onPickIntoWorkbench = {
                                pendingAppendMode = false
                                viewModel.externalHandoff = true
                                openDocumentLauncher.launch(arrayOf("*/*"))
                            },
                            onOpenWorkbench = { selectedTab = 0 }
                        )

                        2 -> FormatsGuideScreen()

                        else -> SettingsScreen(
                            appearance = appearance,
                            onMode = appearanceSettings::setMode,
                            onPalette = appearanceSettings::setPalette,
                            onPureBlack = appearanceSettings::setPureBlack,
                            onReset = appearanceSettings::reset,
                            onTuning = appearanceSettings::setPaletteTuning,
                            onCustomColors = appearanceSettings::setCustomColors,
                            onScale = appearanceSettings::setInterfaceScale,
                            onBack = { selectedTab = 0 }
                        )
                    }
                }
            }
        }
    }

    if (ui.incomingFiles.isNotEmpty()) AlertDialog(
        onDismissRequest = { viewModel.resolveIncoming(null) },
        shape = RoundedCornerShape(32.dp),
        title = { Text(if (isZh) "如何导入新文件？" else "Import new files") },
        text = {
            Text(
                if (isZh) "追加会合并现有记录；替换会移除当前暂存，导入成功后可撤销。"
                else "Add merges with staged records. Replace removes current staging after a successful import; you can undo it."
            )
        },
        confirmButton = {
            Button(
                onClick = { viewModel.resolveIncoming(true) },
                shapes = ButtonDefaults.shapes()
            ) { Text(if (isZh) "追加" else "Add") }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { viewModel.resolveIncoming(false) }) { Text(if (isZh) "替换" else "Replace") }
                TextButton(onClick = { viewModel.resolveIncoming(null) }) { Text(if (isZh) "取消" else "Cancel") }
            }
        }
    )

    if (ui.confirmWipe) AlertDialog(
        onDismissRequest = viewModel::dismissWipe,
        shape = RoundedCornerShape(32.dp),
        title = { Text(if (isZh) "清空尚未保存的数据？" else "Clear unsaved data?") },
        text = {
            Text(
                if (isZh) "将清除暂存、撤销记录和分享缓存。此操作无法撤销。"
                else "This clears staging, undo history and shared files. It cannot be undone."
            )
        },
        confirmButton = {
            Button(
                onClick = { viewModel.wipeAll(context, wipeMessage) },
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) { Text(if (isZh) "确认清空" else "Clear data") }
        },
        dismissButton = {
            TextButton(onClick = viewModel::dismissWipe) { Text(if (isZh) "取消" else "Cancel") }
        }
    )

    if (showInspector && staging.items.isNotEmpty()) {
        ItemInspectorSheet(
            items = staging.items,
            selectedIds = staging.selectedIds,
            activeTypeFilter = ui.activeTypeFilter,
            searchQuery = ui.searchQuery,
            onSearchChange = viewModel::setSearchQuery,
            onTypeFilterChange = viewModel::setTypeFilter,
            onToggleItem = { StagingRepository.toggleItem(it) },
            onSelectAll = { StagingRepository.selectAll() },
            onDeselectAll = { StagingRepository.deselectAll() },
            onDismiss = { showInspector = false }
        )
    }

    ui.pendingCsv?.let { pending ->
        takagi.ru.rosettapass.ui.components.CsvMappingEditor(
            pending,
            ui.isBusy,
            { viewModel.confirmCsv(context, it) },
            viewModel::dismissCsv
        )
    }

    ui.pendingExportReview?.let { reports ->
        val losses = reports.count { row ->
            row.failed || row.outputCount == 0 || row.fields.any {
                it.outcome in setOf(
                    takagi.ru.rosettapass.codec.FieldOutcome.LOST,
                    takagi.ru.rosettapass.codec.FieldOutcome.CHANGED
                )
            }
        }
        AlertDialog(
            onDismissRequest = viewModel::dismissExportReview,
            shape = RoundedCornerShape(32.dp),
            title = { Text(if (isZh) "确认转换检查" else "Confirm conversion review") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (isZh) "${reports.size} 条来源记录，预计输出 ${reports.sumOf { it.outputCount }} 条；$losses 条存在字段变化或丢失。"
                        else "${reports.size} source records, ${reports.sumOf { it.outputCount }} projected outputs; $losses records with changed or missing fields.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        if (isZh) "查看逐项转换检查可了解具体字段。目标应用恢复仍需单独确认。"
                        else "Use the field review for details. Verify restoration in the destination app separately.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = viewModel::confirmExportReview,
                    enabled = reports.none { it.failed },
                    shapes = ButtonDefaults.shapes()
                ) {
                    Text(if (isZh) "确认并继续" else "Confirm and continue")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissExportReview) { Text(if (isZh) "返回检查" else "Back to review") }
            }
        )
    }

    ui.pendingMerge?.let { plan ->
        ImportMergeReview(
            plan,
            ui.mergeChoices,
            viewModel::chooseMerge,
            { viewModel.confirmMerge(context) },
            viewModel::cancelMerge,
            viewModel::chooseAllMerges,
            ui.mergeFields,
            viewModel::chooseMergeField
        )
    }

    ui.pendingUnlock?.let { pending ->
        UnlockFileDialog(
            fileName = pending.fileName,
            format = pending.detectedFormat,
            errorMessage = ui.unlockError,
            isBusy = ui.isBusy,
            onDismiss = viewModel::dismissUnlockDialog,
            onUnlock = { pwd, keyUri -> viewModel.unlockAndImportPendingFile(context, pwd, keyUri) }
        )
    }

    if (ui.showEncryptDialog) {
        EncryptExportDialog(
            formatName = ui.targetFormat.displayName(isZh),
            onDismiss = viewModel::dismissEncryptDialog,
            onConfirm = viewModel::confirmEncryptedExport
        )
    }
    OperationProgressDialog(ui, viewModel::cancelOperation)
}
