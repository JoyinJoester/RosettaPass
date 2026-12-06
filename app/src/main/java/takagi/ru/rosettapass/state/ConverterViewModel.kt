package takagi.ru.rosettapass.state

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.credentials.providerevents.ProviderEventsManager
import androidx.credentials.providerevents.exception.ImportCredentialsCancellationException
import androidx.credentials.providerevents.transfer.ImportCredentialsRequest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.codec.ConversionAudit
import takagi.ru.rosettapass.codec.readVaultBytes
import takagi.ru.rosettapass.codec.cxf.CredentialExchangeErrors
import takagi.ru.rosettapass.codec.cxf.CredentialExchangeRegistrar
import takagi.ru.rosettapass.codec.cxf.CxfCredentialCodec
import takagi.ru.rosettapass.codec.cxf.TransferCallingAppVerifier
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.model.VaultBundle
import takagi.ru.rosettapass.codec.otp.*
import takagi.ru.rosettapass.R
import java.io.File

data class PendingUnlockFile(
    val bytes: ByteArray,
    val fileName: String,
    val detectedFormat: FormatId,
    val formatOverride: FormatId?,
    val appendMode: Boolean
)

data class ExportResultBanner(
    val format: FormatId,
    val count: Int,
    val warnings: List<String>
)

data class PendingExportPayload(
    val format: FormatId,
    val suggestedName: String,
    val bytes: ByteArray,
    val count: Int,
    val warnings: List<String>,
    val id: String = java.util.UUID.randomUUID().toString()
)

data class ConverterUiState(
    val pendingMerge: ImportMergePlan? = null,
    val mergeChoices: Map<Int, MergeChoice> = emptyMap(),
    val qrImportOpen: Boolean = false,
    val qrCollection: OtpQrCollection = OtpQrCollection(),
    val qrError: OtpQrError? = null,
    val isBusy: Boolean = false,
    val busyMessage: String? = null,
    val selectedImportOverride: FormatId? = null, // null = Auto-detect
    val targetFormat: FormatId = FormatId.KEEPASS_KDBX,
    val activeTypeFilter: ItemType? = null, // null = All
    val searchQuery: String = "",
    val pendingUnlock: PendingUnlockFile? = null,
    val unlockError: String? = null,
    val showEncryptDialog: Boolean = false,
    val exportToShareAfterEncrypt: Boolean = false,
    val pendingSavePayload: PendingExportPayload? = null,
    val lastExportResult: ExportResultBanner? = null,
    val cxfRegistered: Boolean = false,
    val cxfStatusError: String? = null,
    val snackbarMessage: String? = null
)

class ConverterViewModel : ViewModel() {
    val staging: StateFlow<StagingRepository.StagingState> = StagingRepository.state

    private val _ui = MutableStateFlow(ConverterUiState())
    val ui: StateFlow<ConverterUiState> = _ui.asStateFlow()

    fun openQrImport() {
        if (_ui.value.isBusy || _ui.value.pendingMerge != null) return
        _ui.update { it.copy(qrImportOpen = true, qrError = null) }
    }

    fun closeQrImport() {
        if (_ui.value.isBusy) return
        _ui.update { it.copy(qrImportOpen = false, qrCollection = OtpQrCollection(), qrError = null) }
    }

    fun clearQrImport() {
        if (_ui.value.isBusy) return
        _ui.update { it.copy(qrCollection = OtpQrCollection(), qrError = null) }
    }

    fun readQrText(text: String) = readQr { listOf(text) }

    fun readQrImages(context: Context, uris: List<Uri>) = readQr {
        qrRequire(uris.size in 1..64, OtpQrError.TOO_LARGE)
        uris.flatMap { OtpQrImageDecoder.decode(context, it) }
    }

    private fun readQr(read: suspend () -> List<String>) {
        if (_ui.value.isBusy || _ui.value.pendingMerge != null) return
        _ui.update { it.copy(isBusy = true, qrImportOpen = true, qrError = null) }
        viewModelScope.launch {
            try {
                val previous = _ui.value.qrCollection
                val next = withContext(Dispatchers.IO) { previous.add(read().map(OtpQrCodec::parse)) }
                _ui.update { it.copy(qrCollection = next) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _ui.update { it.copy(qrError = (error as? OtpQrException)?.reason ?: OtpQrError.INVALID) }
            } finally { _ui.update { it.copy(isBusy = false) } }
        }
    }

    fun confirmQrImport(context: Context) {
        val state = _ui.value
        if (state.isBusy || !state.qrCollection.canImport) return
        val bundle = state.qrCollection.bundle(context.getString(R.string.qr_source))
        // QR imports append so opening a shared image cannot overwrite an existing conversion.
        applyImportedBundle(context, bundle, appendMode = staging.value.items.isNotEmpty())
        _ui.update { it.copy(qrImportOpen = false, qrCollection = OtpQrCollection(), qrError = null) }
    }

    fun setImportFormatOverride(format: FormatId?) {
        _ui.update { it.copy(selectedImportOverride = format) }
    }

    fun setTargetFormat(format: FormatId) {
        _ui.update { it.copy(targetFormat = format, lastExportResult = null) }
    }

    fun setTypeFilter(type: ItemType?) {
        _ui.update { it.copy(activeTypeFilter = type) }
    }

    fun setSearchQuery(query: String) {
        _ui.update { it.copy(searchQuery = query) }
    }

    fun consumeSnackbar() {
        _ui.update { it.copy(snackbarMessage = null) }
    }

    fun dismissUnlockDialog() {
        if (_ui.value.isBusy) return
        _ui.value.pendingUnlock?.bytes?.fill(0)
        _ui.update { it.copy(pendingUnlock = null, unlockError = null) }
    }

    fun dismissEncryptDialog() {
        _ui.update { it.copy(showEncryptDialog = false) }
    }

    fun consumePendingSave() {
        _ui.value.pendingSavePayload?.bytes?.fill(0)
        _ui.update { it.copy(pendingSavePayload = null) }
    }

    fun refreshCxfRegistration(context: Context) {
        viewModelScope.launch {
            val count = staging.value.selectedItems.size
            val subtitle = if (count > 0) "RosettaPass ($count)" else null
            val result = CredentialExchangeRegistrar.register(context, subtitle)
            _ui.update {
                if (result.isSuccess) {
                    it.copy(cxfRegistered = true, cxfStatusError = null)
                } else {
                    val msgRes = result.exceptionOrNull()?.let(CredentialExchangeErrors::message)
                    it.copy(
                        cxfRegistered = false,
                        cxfStatusError = msgRes?.let(context::getString)
                    )
                }
            }
        }
    }

    fun importViaCxf(activity: Activity, appendMode: Boolean) {
        if (_ui.value.isBusy || _ui.value.pendingMerge != null) return
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, lastExportResult = null) }
            try {
                val response = ProviderEventsManager.create(activity).importCredentials(
                    activity,
                    ImportCredentialsRequest(CredentialExchangeRegistrar.supportedTypes, emptySet())
                )
                val label = TransferCallingAppVerifier.verifiedLabel(activity, response.callingAppInfo)
                    ?: throw SecurityException("Unverified caller")
                val decoded = withContext(Dispatchers.IO) {
                    CxfCredentialCodec.decode(response.response.responseJson)
                }
                val warnings = decoded.skipped.entries.filter { it.value > 0 }.map { (r, c) ->
                    "Skipped $c item(s): ${r.name}"
                }
                val bundle = VaultBundle(
                    sourceLabel = "CXF · $label",
                    sourceFormat = FormatId.CXF_SYSTEM,
                    items = decoded.items,
                    warnings = warnings
                )
                applyImportedBundle(activity, bundle, appendMode)
            } catch (_: ImportCredentialsCancellationException) {
                // User cancelled system picker
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val msg = activity.getString(CredentialExchangeErrors.message(error))
                _ui.update { it.copy(snackbarMessage = msg) }
            } finally {
                _ui.update { it.copy(isBusy = false) }
            }
        }
    }

    fun handlePickedFile(context: Context, uri: Uri, appendMode: Boolean) {
        if (_ui.value.isBusy || _ui.value.pendingMerge != null) return
        if (runCatching { context.contentResolver.getType(uri)?.startsWith("image/") == true }.getOrDefault(false)) {
            readQrImages(context, listOf(uri))
            return
        }
        val override = _ui.value.selectedImportOverride
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, lastExportResult = null, unlockError = null) }
            var input: ByteArray? = null
            try {
                val (fileName, bytes) = withContext(Dispatchers.IO) {
                    val name = resolveDisplayName(context, uri)
                    val data = context.contentResolver.openInputStream(uri)?.use { it.readVaultBytes() }
                        ?: throw IllegalStateException("Cannot read selected file")
                    name to data
                }
                input = bytes
                val detected = override ?: withContext(Dispatchers.Default) {
                    FormatRegistry.detectFormat(bytes, fileName)
                }
                val needsPassword = withContext(Dispatchers.Default) {
                    FormatRegistry.requiresPasswordToImport(bytes, detected)
                }
                if (needsPassword) {
                    _ui.value.pendingUnlock?.bytes?.fill(0)
                    _ui.update {
                        it.copy(
                            isBusy = false,
                            pendingUnlock = PendingUnlockFile(bytes, fileName, detected, override, appendMode)
                        )
                    }
                    input = null // Ownership moves to the unlock dialog for password retries.
                } else {
                    val bundle = withContext(Dispatchers.IO) {
                        FormatRegistry.importBytes(bytes, fileName, override)
                    }
                    bytes.fill(0)
                    applyImportedBundle(context, bundle, appendMode)
                    _ui.update { it.copy(isBusy = false) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _ui.update {
                    it.copy(isBusy = false, snackbarMessage = if (error is OtpQrException)
                        context.getString(error.reason.messageRes()) else error.message ?: "Import failed")
                }
            } finally {
                input?.fill(0)
                _ui.update { it.copy(isBusy = false) }
            }
        }
    }

    fun unlockAndImportPendingFile(context: Context, password: String, keyFileUri: Uri?) {
        if (_ui.value.isBusy) return
        val pending = _ui.value.pendingUnlock ?: return
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, unlockError = null) }
            try {
                val keyBytes = keyFileUri?.let { uri ->
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readVaultBytes(1024 * 1024) }
                            ?: throw IllegalStateException("Cannot read key file")
                    }
                }
                val bundle = try {
                    withContext(Dispatchers.IO) {
                        FormatRegistry.importBytes(
                            bytes = pending.bytes,
                            fileName = pending.fileName,
                            formatOverride = pending.formatOverride ?: pending.detectedFormat,
                            password = password.ifEmpty { null },
                            keyFileBytes = keyBytes
                        )
                    }
                } finally {
                    keyBytes?.fill(0)
                }
                pending.bytes.fill(0)
                _ui.update { it.copy(pendingUnlock = null, unlockError = null, isBusy = false) }
                applyImportedBundle(context, bundle, pending.appendMode)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _ui.update {
                    it.copy(
                        isBusy = false,
                        unlockError = error.message ?: "Wrong password or unsupported file"
                    )
                }
            }
        }
    }

    fun beginFileExport(shareMode: Boolean) {
        if (_ui.value.isBusy || _ui.value.pendingSavePayload != null || _ui.value.pendingMerge != null) return
        val target = _ui.value.targetFormat
        if (target == FormatId.CXF_SYSTEM) return
        val selected = staging.value.selectedItems
        if (selected.isEmpty()) return

        if (target.requiresPasswordOnExport) {
            _ui.update {
                it.copy(showEncryptDialog = true, exportToShareAfterEncrypt = shareMode)
            }
        } else {
            executeExport(target, password = null, shareMode = shareMode)
        }
    }

    fun confirmEncryptedExport(password: String) {
        val target = _ui.value.targetFormat
        val shareMode = _ui.value.exportToShareAfterEncrypt
        _ui.update { it.copy(showEncryptDialog = false) }
        executeExport(target, password = password, shareMode = shareMode)
    }

    private fun executeExport(target: FormatId, password: String?, shareMode: Boolean) {
        if (_ui.value.isBusy || _ui.value.pendingSavePayload != null) return
        val selected = staging.value.selectedItems
        if (selected.isEmpty()) return
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, lastExportResult = null) }
            try {
                val verified = withContext(Dispatchers.IO) {
                    ConversionAudit.exportVerified(selected, target, password)
                }
                val payload = PendingExportPayload(
                    format = target,
                    suggestedName = FormatRegistry.suggestedFileName(target),
                    bytes = verified.bytes,
                    count = verified.readableCount,
                    warnings = verified.warnings
                )
                _ui.update {
                    it.copy(
                        isBusy = false,
                        exportToShareAfterEncrypt = shareMode,
                        pendingSavePayload = payload
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _ui.update {
                    it.copy(isBusy = false, snackbarMessage = error.message ?: "Export failed")
                }
            }
        }
    }

    fun writeExportToUri(context: Context, uri: Uri, payload: PendingExportPayload) {
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, pendingSavePayload = null) }
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(payload.bytes)
                        out.flush()
                    } ?: throw IllegalStateException("Cannot open destination URI")
                }
                payload.bytes.fill(0)
                _ui.update {
                    it.copy(
                        isBusy = false,
                        lastExportResult = ExportResultBanner(payload.format, payload.count, payload.warnings)
                    )
                }
            } catch (error: Exception) {
                payload.bytes.fill(0)
                _ui.update {
                    it.copy(isBusy = false, snackbarMessage = error.message ?: "Failed to save file")
                }
            }
        }
    }

    suspend fun createTempShareFile(context: Context, payload: PendingExportPayload): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, payload.suggestedName)
        try { file.writeBytes(payload.bytes) } catch (error: Exception) {
            file.delete()
            throw error
        }
        file
    }

    fun completeShare(payload: PendingExportPayload) {
        payload.bytes.fill(0)
        _ui.update {
            it.copy(
                pendingSavePayload = null,
                lastExportResult = ExportResultBanner(payload.format, payload.count, payload.warnings)
            )
        }
    }

    fun reportShareFailure(error: Exception) {
        consumePendingSave()
        _ui.update { it.copy(lastExportResult = null, snackbarMessage = error.message ?: "Unable to share file") }
    }

    fun wipeAll(context: Context, toastMessage: String) {
        if (_ui.value.isBusy) return
        _ui.value.pendingUnlock?.bytes?.fill(0)
        _ui.value.pendingSavePayload?.bytes?.fill(0)
        StagingRepository.clear()
        File(context.cacheDir, "exports").deleteRecursively()
        _ui.update {
            it.copy(
                activeTypeFilter = null,
                searchQuery = "",
                lastExportResult = null,
                pendingUnlock = null,
                pendingSavePayload = null,
                unlockError = null,
                showEncryptDialog = false,
                qrImportOpen = false,
                qrCollection = OtpQrCollection(),
                qrError = null,
                pendingMerge = null,
                mergeChoices = emptyMap(),
                snackbarMessage = toastMessage
            )
        }
        refreshCxfRegistration(context)
    }

    private fun applyImportedBundle(context: Context, bundle: VaultBundle, appendMode: Boolean) {
        if (bundle.items.isEmpty()) {
            _ui.update { it.copy(snackbarMessage = context.getString(takagi.ru.rosettapass.R.string.import_empty)) }
            return
        }
        val plan = ImportMerge.prepare(staging.value.items, bundle, replaceAll = !appendMode)
        if (plan.conflicts.isNotEmpty()) {
            _ui.update { it.copy(pendingMerge = plan, mergeChoices = emptyMap(), lastExportResult = null) }
            return
        }
        StagingRepository.applyMerge(plan, emptyMap())
        finishImport(context, bundle, appendMode)
    }

    fun chooseMerge(index: Int, choice: MergeChoice) {
        val conflict = _ui.value.pendingMerge?.conflicts?.firstOrNull { it.incomingIndex == index } ?: return
        if (choice == MergeChoice.REPLACE && !conflict.canReplace) return
        _ui.update { it.copy(mergeChoices = it.mergeChoices + (index to choice)) }
    }

    fun cancelMerge() { _ui.update { it.copy(pendingMerge = null, mergeChoices = emptyMap()) } }

    fun chooseAllMerges(choice: MergeChoice) {
        if (choice == MergeChoice.REPLACE) return
        val plan = _ui.value.pendingMerge ?: return
        _ui.update { it.copy(mergeChoices = plan.conflicts.associate { conflict -> conflict.incomingIndex to choice }) }
    }

    fun confirmMerge(context: Context) {
        val state = _ui.value
        val plan = state.pendingMerge ?: return
        if (plan.conflicts.any { it.incomingIndex !in state.mergeChoices }) return
        try {
            StagingRepository.applyMerge(plan, state.mergeChoices)
            _ui.update { it.copy(pendingMerge = null, mergeChoices = emptyMap()) }
            finishImport(context, plan.bundle, appendMode = !plan.replaceAll)
        } catch (error: IllegalArgumentException) {
            _ui.update { it.copy(snackbarMessage = error.message) }
        }
    }

    private fun finishImport(context: Context, bundle: VaultBundle, appendMode: Boolean) {
        // Smart default target: if imported via CXF, suggest KDBX; if imported from file, suggest CXF System or Bitwarden JSON
        val smartTarget = when (bundle.sourceFormat) {
            FormatId.CXF_SYSTEM, FormatId.CXF_JSON -> FormatId.KEEPASS_KDBX
            FormatId.KEEPASS_KDBX -> FormatId.CXF_SYSTEM
            FormatId.BITWARDEN_JSON, FormatId.BITWARDEN_JSON_ENCRYPTED -> FormatId.CXF_SYSTEM
            FormatId.AEGIS_JSON, FormatId.STRATUM_BACKUP, FormatId.STEAM_MAFILE, FormatId.OTP_URI_TXT -> FormatId.KEEPASS_KDBX
            else -> FormatId.CXF_SYSTEM
        }.let { if (it == FormatId.CXF_SYSTEM && !_ui.value.cxfRegistered) FormatId.KEEPASS_KDBX else it }
        _ui.update {
            it.copy(
                targetFormat = if (appendMode) it.targetFormat else smartTarget,
                activeTypeFilter = null,
                searchQuery = "",
                lastExportResult = null
            )
        }
        refreshCxfRegistration(context)
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) c.getString(idx)?.takeIf { it.isNotBlank() }?.let { return it }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "vault"
    }

    override fun onCleared() {
        _ui.value.pendingUnlock?.bytes?.fill(0)
        _ui.value.pendingSavePayload?.bytes?.fill(0)
        super.onCleared()
    }
}
