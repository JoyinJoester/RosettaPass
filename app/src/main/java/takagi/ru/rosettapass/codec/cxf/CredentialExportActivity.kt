package takagi.ru.rosettapass.codec.cxf

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import takagi.ru.rosettapass.state.ConverterViewModel
import takagi.ru.rosettapass.ui.components.ImportMergeReview
import takagi.ru.rosettapass.ui.components.OperationProgressDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import takagi.ru.rosettapass.ui.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.providerevents.IntentHandler
import androidx.credentials.providerevents.exception.ImportCredentialsCancellationException
import androidx.credentials.providerevents.exception.ImportCredentialsException
import androidx.credentials.providerevents.exception.ImportCredentialsUnknownCallerException
import androidx.credentials.providerevents.exception.ImportCredentialsUnknownErrorException
import androidx.credentials.providerevents.transfer.CredentialTypes
import androidx.credentials.providerevents.transfer.ImportCredentialsResponse
import androidx.credentials.providerevents.transfer.ProviderImportCredentialsRequest
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.model.VaultBundle
import takagi.ru.rosettapass.state.CsvVaultStore
import takagi.ru.rosettapass.state.SavedCsvVaultSummary
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.ui.components.UnlockFileDialog
import takagi.ru.rosettapass.ui.theme.RosettaPassTheme

/**
 * Android Credential Exchange (CXF) Export Provider Activity.
 * Triggered when another password manager requests credentials from RosettaPass via CXF.
 * Supports delivering already-staged RAM items OR loading a local file on the spot!
 */
class CredentialExportActivity : takagi.ru.rosettapass.SessionActivity() {
    private var incomingRequest: ProviderImportCredentialsRequest? = null
    private var busy by mutableStateOf(false)
    private var errorText by mutableStateOf<String?>(null)
    private val viewModel: ConverterViewModel by viewModels()
    override val handingOff: Boolean get() = viewModel.externalHandoff
    override fun clearSession(): Boolean {
        if(busy || viewModel.ui.value.isBusy) return false
        return viewModel.wipeAll(this, "Session cleared")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if ((application as takagi.ru.rosettapass.RosettaPassApp).workflow.state.value.screenshotProtection) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= 31) window.setHideOverlayWindows(true)

        val incoming = runCatching { IntentHandler.retrieveProviderImportCredentialsRequest(intent) }.getOrNull()
        lifecycleScope.launch {
            val receiverLabel = incoming?.let { TransferCallingAppVerifier.verifyExportEntry(this@CredentialExportActivity, it) }
            if (isFinishing || isDestroyed) return@launch
            if (incoming == null || receiverLabel == null) {
                finishWithError(ImportCredentialsUnknownCallerException(getString(R.string.exchange_unverified_app)))
                return@launch
            }
            incomingRequest = incoming
            setContent {
                RosettaPassTheme {
                    GuardSession { ExportConfirmationScreen(receiverLabel, incoming.callingAppInfo.packageName) }
                }
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun ExportConfirmationScreen(receiverLabel: String, packageName: String) {
        BackHandler { cancel() }
        val ui by viewModel.ui.collectAsState()
        val busy = busy || ui.isBusy
        val staging by StagingRepository.state.collectAsState()
        val selected = staging.selectedItems
        val loginCount = selected.count { it.type == ItemType.LOGIN }
        val passkeyCount = selected.count { it.passkey != null }
        val totpCount = selected.count { it.totp != null }
        val isZh = resources.configuration.locales[0].language.startsWith("zh")
        val csvStore = remember { CsvVaultStore.forContext(this) }
        var savedCsvVaults by remember { mutableStateOf<List<SavedCsvVaultSummary>>(emptyList()) }
        var loadedCsvVaultId by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(Unit) {
            val list = withContext(Dispatchers.IO) { csvStore.listSummaries() }
            savedCsvVaults = list
            // If RAM is empty (e.g. background process died after organizing CSV), auto-load the CXF-ready stored CSV vault for confirmation!
            if (StagingRepository.state.value.items.isEmpty()) {
                val ready = withContext(Dispatchers.IO) { csvStore.loadCxfReadyVault() }
                if (ready != null && ready.items.isNotEmpty()) {
                    StagingRepository.replaceWith(VaultBundle(ready.name, FormatId.CHROME_CSV, ready.items))
                    loadedCsvVaultId = ready.id
                }
            }
        }

        val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            viewModel.externalHandoff = false
            if (uri != null) viewModel.handlePickedFile(this, uri, appendMode = true)
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.exchange_export_title)) },
                    navigationIcon = {
                        IconButton(onClick = ::cancel) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cancel))
                        }
                    }
                )
            },
            bottomBar = {
                Surface(tonalElevation = 3.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = ::deliverStagedItems,
                            enabled = !busy && selected.isNotEmpty(),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth().height(56.dp)
                        ) {
                            if (busy) {
                                LoadingIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.exchange_export_confirm, selected.size))
                        }
                    }
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(50.dp)
                                .clip(MaterialShapes.Cookie9Sided.toShape())
                                .background(MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(
                                Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Text(
                            text = stringResource(R.string.exchange_export_request, receiverLabel),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(R.string.exchange_export_help),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                if (selected.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.exchange_export_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FilledTonalButton(
                                onClick = { viewModel.externalHandoff = true; filePicker.launch(arrayOf("*/*")) },
                                enabled = !busy,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.exchange_export_load_file))
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.selected_summary, selected.size, staging.items.size),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                TextButton(onClick = { viewModel.externalHandoff = true; filePicker.launch(arrayOf("*/*")) }, enabled = !busy) {
                                    Text(stringResource(R.string.exchange_export_load_file))
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (loginCount > 0) CountBadge(stringResource(R.string.type_login), loginCount)
                                if (passkeyCount > 0) CountBadge(stringResource(R.string.type_passkey), passkeyCount)
                                if (totpCount > 0) CountBadge(stringResource(R.string.type_totp), totpCount)
                            }
                        }
                    }
                }

                if (savedCsvVaults.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isZh) "已加密暂存的 CSV 整理库" else "Saved encrypted CSV vaults",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            savedCsvVaults.forEach { summary ->
                                val isLoaded = loadedCsvVaultId == summary.id
                                Surface(
                                    onClick = {
                                        if (!busy) {
                                            lifecycleScope.launch {
                                                val loaded = withContext(Dispatchers.IO) { csvStore.loadVault(summary.id) }
                                                if (loaded != null) {
                                                    StagingRepository.replaceWith(VaultBundle(loaded.name, FormatId.CHROME_CSV, loaded.items))
                                                    loadedCsvVaultId = loaded.id
                                                    errorText = null
                                                }
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isLoaded) MaterialTheme.colorScheme.secondaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainer
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(summary.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                            Text(
                                                text = if (isZh) "${summary.itemCount} 条记录" else "${summary.itemCount} items",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = if (isLoaded) (if (isZh) "已载入" else "Loaded")
                                            else (if (isZh) "载入发送" else "Load"),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                errorText?.let { err ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
        }

        ui.pendingUnlock?.let { pending ->
            UnlockFileDialog(pending.fileName, pending.detectedFormat, ui.unlockError, ui.isBusy,
                viewModel::dismissUnlockDialog,
                { password, uri -> viewModel.unlockAndImportPendingFile(this, password, uri) })
        }
        ui.pendingMerge?.let { plan ->
            ImportMergeReview(plan, ui.mergeChoices, viewModel::chooseMerge,
                { viewModel.confirmMerge(this) }, viewModel::cancelMerge, viewModel::chooseAllMerges, ui.mergeFields, viewModel::chooseMergeField)
        }
        ui.snackbarMessage?.let { message ->
            AlertDialog(onDismissRequest = viewModel::consumeSnackbar, text = { Text(message) },
                confirmButton = { TextButton(onClick = viewModel::consumeSnackbar) { Text("OK") } })
        }
        OperationProgressDialog(ui, viewModel::cancelOperation)
    }

    @Composable
    private fun CountBadge(label: String, count: Int) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Text(
                text = "$label: $count",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }

    private fun deliverStagedItems() {
        val req = incomingRequest ?: return
        val items = StagingRepository.state.value.selectedItems
        if (items.isEmpty()) return
        busy = true
        errorText = null
        lifecycleScope.launch {
            StagingRepository.activeTransfers++
            try {
                val requested = buildSet {
                    if (CredentialTypes.CREDENTIAL_TYPE_BASIC_AUTH in req.request.credentialTypes) add("basic-auth")
                    if (CredentialTypes.CREDENTIAL_TYPE_PUBLIC_KEY in req.request.credentialTypes) add("passkey")
                    add("totp")
                    add("note")
                }
                val payload = withContext(Dispatchers.IO) {
                    val payload = CxfCredentialCodec.encode(items, accountName = "RosettaPass", requestedTypes = requested)
                    val decoded = CxfCredentialCodec.decode(payload)
                    val expected = items.flatMap { item ->
                        coroutineContext.ensureActive()
                        CxfCredentialCodec.decode(CxfCredentialCodec.encode(listOf(item), requestedTypes = requested)).items
                    }
                    require(decoded.items.isNotEmpty()) { "No supported credentials for this recipient" }
                    takagi.ru.rosettapass.codec.ConversionAudit.verifyRecords(expected, decoded.items)
                    payload
                }
                val resultIntent = Intent()
                withContext(Dispatchers.IO) {
                    IntentHandler.setImportCredentialsResponse(
                        this@CredentialExportActivity,
                        req.uri,
                        resultIntent,
                        ImportCredentialsResponse(payload)
                    )
                }
                setResult(RESULT_OK, resultIntent)
                finish()
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (error: Exception) {
                busy = false
                errorText = error.message ?: getString(R.string.exchange_failed)
            } finally {
                StagingRepository.activeTransfers--
                busy = false
            }
        }
    }

    private fun cancel() {
        finishWithError(ImportCredentialsCancellationException("Cancelled by user"))
    }

    private fun finishWithError(error: ImportCredentialsException) {
        val resultIntent = Intent()
        IntentHandler.setImportCredentialsException(resultIntent, error)
        setResult(RESULT_OK, resultIntent)
        finish()
    }

}
