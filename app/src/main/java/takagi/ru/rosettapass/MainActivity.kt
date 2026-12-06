package takagi.ru.rosettapass

import android.content.Intent
import android.content.ClipData
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import takagi.ru.rosettapass.state.ConverterViewModel
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.ui.components.RosettaTopBar
import takagi.ru.rosettapass.ui.components.RosettaNavigation
import takagi.ru.rosettapass.ui.components.EncryptExportDialog
import takagi.ru.rosettapass.ui.components.ItemInspectorSheet
import takagi.ru.rosettapass.ui.components.UnlockFileDialog
import takagi.ru.rosettapass.ui.components.ImportMergeReview
import takagi.ru.rosettapass.ui.components.OperationProgressDialog
import takagi.ru.rosettapass.ui.screens.ConverterScreen
import takagi.ru.rosettapass.ui.screens.FormatsGuideScreen
import takagi.ru.rosettapass.ui.screens.SettingsScreen
import takagi.ru.rosettapass.ui.screens.OtpQrImportScreen
import takagi.ru.rosettapass.ui.theme.RosettaPassTheme

class MainActivity : FragmentActivity() {
    private val viewModel: ConverterViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= 31) window.setHideOverlayWindows(true)

        if (savedInstanceState == null) handleIncomingIntent(intent)

        setContent {
            RosettaPassTheme {
                RosettaPassMainShell(
                    activity = this,
                    viewModel = viewModel
                )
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
            else viewModel.handlePickedFile(this, uri, appendMode = false)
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
    val appearanceSettings = (context.applicationContext as RosettaPassApp).appearance
    val appearance by appearanceSettings.state.collectAsState()
    var showInspector by remember { mutableStateOf(false) }
    var pendingAppendMode by rememberSaveable { mutableStateOf(false) }
    var launchedExportId by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }


    LaunchedEffect(Unit) {
        viewModel.refreshCxfRegistration(context)
    }

    LaunchedEffect(ui.snackbarMessage) {
        val msg = ui.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.handlePickedFile(context, uri, appendMode = pendingAppendMode)
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val payload = ui.pendingSavePayload
        if (uri != null && payload != null) {
            viewModel.writeExportToUri(context, uri, payload)
        } else {
            payload?.bytes?.fill(0)
            viewModel.consumePendingSave()
        }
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
        } else {
            launchedExportId = payload.id
            createDocumentLauncher.launch(payload.suggestedName)
        }
    }

    val wipeMessage = stringResource(R.string.wipe_success)

    if (ui.qrImportOpen) {
        OtpQrImportScreen(ui, viewModel::closeQrImport, viewModel::readQrText,
            { viewModel.readQrImages(context, it) }, viewModel::clearQrImport,
            { viewModel.confirmQrImport(context); selectedTab = 0 })
        OperationProgressDialog(ui, viewModel::cancelOperation)
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { if (selectedTab != 2) RosettaTopBar(onOpenSettings = { selectedTab = 2 }) },
        bottomBar = { RosettaNavigation(selectedTab = selectedTab, onSelectTab = { selectedTab = it }) }
    ) { padding ->
        if (selectedTab == 0) {
            ConverterScreen(
                staging = staging,
                ui = ui,
                onImportCxf = { append -> viewModel.importViaCxf(activity, append) },
                onPickFile = { append ->
                    pendingAppendMode = append
                    openDocumentLauncher.launch(arrayOf("*/*"))
                },
                onSelectImportOverride = viewModel::setImportFormatOverride,
                onSelectTargetFormat = viewModel::setTargetFormat,
                onOpenInspector = { showInspector = true },
                onExportFile = { viewModel.beginFileExport(shareMode = false) },
                onShareFile = { viewModel.beginFileExport(shareMode = true) },
                onRefreshCxf = { viewModel.refreshCxfRegistration(context) },
                onWipeAll = { viewModel.wipeAll(context, wipeMessage) },
                onImportQr = { selectedTab = 0; viewModel.openQrImport() },
                modifier = Modifier.padding(padding)
            )
        } else if (selectedTab == 1) {
            FormatsGuideScreen(modifier = Modifier.padding(padding))
        } else {
            SettingsScreen(appearance, appearanceSettings::setMode, appearanceSettings::setPalette,
                appearanceSettings::setPureBlack, appearanceSettings::reset,
                appearanceSettings::setPaletteTuning, appearanceSettings::setCustomColors, appearanceSettings::setInterfaceScale,
                modifier = Modifier.padding(padding), onBack = { selectedTab = 0 })
        }
    }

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

    ui.pendingMerge?.let { plan ->
        ImportMergeReview(plan, ui.mergeChoices, viewModel::chooseMerge,
            { viewModel.confirmMerge(context) }, viewModel::cancelMerge, viewModel::chooseAllMerges)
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
