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
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.ui.components.UnlockFileDialog
import takagi.ru.rosettapass.ui.theme.RosettaPassTheme

/**
 * Android Credential Exchange (CXF) Export Provider Activity.
 * Triggered when another password manager requests credentials from RosettaPass via CXF.
 * Supports delivering already-staged RAM items OR loading a local file on the spot!
 */
class CredentialExportActivity : FragmentActivity() {
    private var incomingRequest: ProviderImportCredentialsRequest? = null
    private var busy by mutableStateOf(false)
    private var errorText by mutableStateOf<String?>(null)
    private var pendingUnlockBytes by mutableStateOf<ByteArray?>(null)
    private var pendingUnlockName by mutableStateOf("")
    private var pendingUnlockFormat by mutableStateOf(FormatId.KEEPASS_KDBX)
    private var unlockError by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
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
                    ExportConfirmationScreen(receiverLabel, incoming.callingAppInfo.packageName)
                }
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun ExportConfirmationScreen(receiverLabel: String, packageName: String) {
        BackHandler { cancel() }
        val staging by StagingRepository.state.collectAsState()
        val selected = staging.selectedItems
        val loginCount = selected.count { it.type == ItemType.LOGIN }
        val passkeyCount = selected.count { it.passkey != null }
        val totpCount = selected.count { it.totp != null }

        val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) loadFileOnTheFly(uri)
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
                                onClick = { filePicker.launch(arrayOf("*/*")) },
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
                                TextButton(onClick = { filePicker.launch(arrayOf("*/*")) }, enabled = !busy) {
                                    Text(stringResource(R.string.exchange_export_load_file))
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (loginCount > 0) CountBadge(stringResource(R.string.type_login), loginCount)
                                if (passkeyCount > 0) CountBadge(stringResource(R.string.type_passkey), passkeyCount)
                                if (totpCount > 0) CountBadge(stringResource(R.string.type_totp), totpCount)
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

        val unlockBytes = pendingUnlockBytes
        if (unlockBytes != null) {
            UnlockFileDialog(
                fileName = pendingUnlockName,
                format = pendingUnlockFormat,
                errorMessage = unlockError,
                isBusy = busy,
                onDismiss = {
                    unlockBytes.fill(0)
                    pendingUnlockBytes = null
                    unlockError = null
                },
                onUnlock = { password, keyFileUri ->
                    unlockAndStage(unlockBytes, pendingUnlockName, pendingUnlockFormat, password, keyFileUri)
                }
            )
        }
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

    private fun loadFileOnTheFly(uri: Uri) {
        busy = true
        errorText = null
        lifecycleScope.launch {
            try {
                val (name, bytes) = withContext(Dispatchers.IO) {
                    val displayName = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c ->
                            if (c.moveToFirst()) c.getString(0) else null
                        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "vault"
                    val data = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Unable to read file")
                    displayName to data
                }
                val detected = FormatRegistry.detectFormat(bytes, name)
                if (FormatRegistry.requiresPasswordToImport(bytes, detected)) {
                    pendingUnlockBytes = bytes
                    pendingUnlockName = name
                    pendingUnlockFormat = detected
                    busy = false
                } else {
                    val bundle = withContext(Dispatchers.IO) { FormatRegistry.importBytes(bytes, name, detected) }
                    bytes.fill(0)
                    StagingRepository.replaceWith(bundle)
                    busy = false
                }
            } catch (error: Exception) {
                errorText = error.message ?: "Failed to load file"
                busy = false
            }
        }
    }

    private fun unlockAndStage(
        bytes: ByteArray,
        name: String,
        format: FormatId,
        password: String,
        keyFileUri: Uri?
    ) {
        busy = true
        unlockError = null
        lifecycleScope.launch {
            try {
                val keyBytes = keyFileUri?.let { uri ->
                    withContext(Dispatchers.IO) { contentResolver.openInputStream(uri)?.use { it.readBytes() } }
                }
                val bundle = try {
                    withContext(Dispatchers.IO) {
                        FormatRegistry.importBytes(bytes, name, format, password.ifEmpty { null }, keyBytes)
                    }
                } finally {
                    keyBytes?.fill(0)
                }
                bytes.fill(0)
                pendingUnlockBytes = null
                StagingRepository.replaceWith(bundle)
                busy = false
            } catch (error: Exception) {
                unlockError = error.message ?: "Wrong password"
                busy = false
            }
        }
    }

    private fun deliverStagedItems() {
        val req = incomingRequest ?: return
        val items = StagingRepository.state.value.selectedItems
        if (items.isEmpty()) return
        busy = true
        errorText = null
        lifecycleScope.launch {
            try {
                val requested = buildSet {
                    if (CredentialTypes.CREDENTIAL_TYPE_BASIC_AUTH in req.request.credentialTypes) add("basic-auth")
                    if (CredentialTypes.CREDENTIAL_TYPE_PUBLIC_KEY in req.request.credentialTypes) add("passkey")
                    add("totp")
                    add("note")
                }
                val payload = withContext(Dispatchers.IO) {
                    CxfCredentialCodec.encode(items, accountName = "RosettaPass", requestedTypes = requested)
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
            } catch (error: Exception) {
                busy = false
                errorText = error.message ?: getString(R.string.exchange_failed)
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

    override fun onDestroy() {
        pendingUnlockBytes?.fill(0)
        pendingUnlockBytes = null
        super.onDestroy()
    }
}
