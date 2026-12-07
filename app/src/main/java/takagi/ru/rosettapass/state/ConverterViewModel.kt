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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.codec.ConversionAudit
import takagi.ru.rosettapass.codec.ConversionWork
import takagi.ru.rosettapass.codec.readVaultBytes
import takagi.ru.rosettapass.codec.cxf.CredentialExchangeErrors
import takagi.ru.rosettapass.codec.cxf.CredentialExchangeRegistrar
import takagi.ru.rosettapass.codec.cxf.CxfCredentialCodec
import takagi.ru.rosettapass.codec.cxf.TransferCallingAppVerifier
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.model.VaultBundle
import takagi.ru.rosettapass.model.VaultItem
import takagi.ru.rosettapass.codec.otp.*
import takagi.ru.rosettapass.R
import java.io.File
import java.io.InputStream
import java.util.concurrent.atomic.AtomicReference

enum class OperationPhase { READING, DETECTING, IMPORTING, DECRYPTING, CHECKING, EXPORTING, VERIFYING, SAVING, QR, CXF }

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
    val warnings: List<String>,
    val shared: Boolean = false
)

data class PendingExportPayload(
    val format: FormatId,
    val suggestedName: String,
    val bytes: ByteArray,
    val count: Int,
    val warnings: List<String>,
    val sourceItems: List<VaultItem> = emptyList(),
    val report: Boolean = false,
    val id: String = java.util.UUID.randomUUID().toString()
)

enum class QueueStatus { WAITING, ACTIVE, DONE, FAILED, SKIPPED }
data class ImportQueueFile(val uri: Uri, val label: String, val append: Boolean,
    val format: FormatId?, val status: QueueStatus = QueueStatus.WAITING, val error: String? = null,
    val id: String = java.util.UUID.randomUUID().toString())

data class ConverterUiState(
    val saveToDownloads: Boolean = false,
    val pendingExportReview: List<takagi.ru.rosettapass.codec.ItemAudit>? = null,
    val pendingCsv: PendingCsv? = null,
    val incomingFiles: List<Uri> = emptyList(),
    val confirmWipe: Boolean = false,
    val importQueue: List<ImportQueueFile> = emptyList(),
    val queuePaused: Boolean = false,
    val pendingMerge: ImportMergePlan? = null,
    val mergeChoices: Map<Int, MergeChoice> = emptyMap(),
    val mergeFields: Map<Int, Set<String>> = emptyMap(),
    val qrImportOpen: Boolean = false,
    val qrCollection: OtpQrCollection = OtpQrCollection(),
    val qrError: OtpQrError? = null,
    val isBusy: Boolean = false,
    val busyPhase: OperationPhase? = null,
    val canCancel: Boolean = false,
    val isCancelling: Boolean = false,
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

class PendingCsv(val bytes: ByteArray, val name: String, val append: Boolean)

class ConverterViewModel : ViewModel() {
    companion object {
        // Activities have separate ViewModels but share one volatile migration session.
        // Weak keys avoid extending a destroyed Activity's session lifetime.
        private val sessionModels = java.util.WeakHashMap<ConverterViewModel, Unit>()
    }
    private var reviewedItems: List<VaultItem>? = null
    private var reviewedTarget: FormatId? = null
    private var reviewIsLossless = false
    private var lastVerifiedItems: List<VaultItem>? = null
    private var lastVerifiedTarget: FormatId? = null
    private var lastVerifiedCount = 0
    private var targetChosen = false
    var externalHandoff: Boolean = false
    private var initialized = false

    fun initialize(context: Context) {
        if(initialized) return
        initialized = true
        val app = context.applicationContext as takagi.ru.rosettapass.RosettaPassApp
        _ui.update { it.copy(targetFormat = app.workflow.state.value.defaultTarget,
            snackbarMessage = if(app.consumeInterruptedTask()) "上次内存任务已结束，请重新导入文件 / Previous in-memory task ended; import your files again" else null) }
    }
    val staging: StateFlow<StagingRepository.StagingState> = StagingRepository.state

    private val _ui = MutableStateFlow(ConverterUiState())
    val ui: StateFlow<ConverterUiState> = _ui.asStateFlow()
    private var operation: Job? = null
    private val activeInput = AtomicReference<InputStream?>()
    private var queueContext: Context? = null
    private var activeQueueId: String? = null
    init { sessionModels[this] = Unit }

    fun requestIncoming(context: Context, uris: List<Uri>, append: Boolean = false, external: Boolean = false) {
        if (_ui.value.isBusy || _ui.value.pendingMerge != null || _ui.value.pendingUnlock != null || _ui.value.pendingCsv != null || _ui.value.pendingSavePayload != null || _ui.value.pendingExportReview != null || _ui.value.showEncryptDialog || _ui.value.qrImportOpen) return
        if (external) setImportFormatOverride(null)
        queueContext = context.applicationContext
        if (!append && staging.value.items.isNotEmpty()) _ui.update { it.copy(incomingFiles = uris.take(100)) }
        else enqueue(context, uris, append)
    }

    fun resolveIncoming(append: Boolean?) {
        val files = _ui.value.incomingFiles
        _ui.update { it.copy(incomingFiles = emptyList()) }
        if (append != null) queueContext?.let { enqueue(it, files, append) }
        else cancelFilePicker()
    }

    fun cancelFilePicker() { setImportFormatOverride(null) }

    fun handleCustomCsv(context: Context, uri: Uri) {
        if (_ui.value.isBusy || _ui.value.pendingMerge != null || _ui.value.pendingUnlock != null || _ui.value.pendingCsv != null || _ui.value.pendingSavePayload != null || _ui.value.pendingExportReview != null || _ui.value.showEncryptDialog || _ui.value.qrImportOpen) return
        startOperation(OperationPhase.READING) {
            val name = withContext(Dispatchers.IO) { resolveDisplayName(context, uri) }
            val bytes = readInput(context, uri)
            _ui.update { it.copy(pendingCsv = PendingCsv(bytes, name, true)) }
        }
    }

    fun dismissCsv() {
        if (_ui.value.isBusy) return
        _ui.value.pendingCsv?.bytes?.fill(0)
        _ui.update { it.copy(pendingCsv = null) }
        advanceQueue()
    }

    fun confirmCsv(context: Context, mapping: takagi.ru.rosettapass.codec.csv.CsvMapping) {
        val pending = _ui.value.pendingCsv ?: return
        startOperation(OperationPhase.IMPORTING) {
            val bundle = compute { takagi.ru.rosettapass.codec.csv.CustomCsv.import(pending.bytes, pending.name, mapping) }
            applyImportedBundle(context, bundle, pending.append)
            pending.bytes.fill(0)
            _ui.update { it.copy(pendingCsv = null) }
        }
    }

    private fun enqueue(context: Context, uris: List<Uri>, append: Boolean) {
        if (uris.isEmpty()) { cancelFilePicker(); return }
        queueContext = context.applicationContext
        val format = _ui.value.selectedImportOverride
        _ui.update { it.copy(importQueue = uris.distinct().take(100).mapIndexed { index, uri ->
            ImportQueueFile(uri, "${index + 1}", append || index > 0, format)
        }, selectedImportOverride = null, queuePaused = false) }
        advanceQueue()
    }

    private fun updateQueue(status: QueueStatus, error: String? = null) {
        val id = activeQueueId ?: return
        _ui.update { it.copy(importQueue = it.importQueue.map { row -> if (row.id == id) row.copy(status = status, error = error) else row }) }
    }

    private fun advanceQueue() {
        val state = _ui.value
        if (state.isBusy || state.queuePaused || state.pendingUnlock != null || state.pendingMerge != null || state.pendingCsv != null || state.qrImportOpen) return
        activeQueueId?.let { id ->
            if (state.importQueue.any { it.id == id && it.status == QueueStatus.ACTIVE }) updateQueue(QueueStatus.DONE)
            activeQueueId = null
        }
        val next = _ui.value.importQueue.firstOrNull { it.status == QueueStatus.WAITING } ?: return
        val context = queueContext ?: return
        activeQueueId = next.id
        updateQueue(QueueStatus.ACTIVE)
        handlePickedFile(context, next.uri, next.append, next.format)
    }

    fun retryQueued(id: String) {
        if (_ui.value.isBusy) return
        _ui.update { it.copy(importQueue = it.importQueue.map { row ->
            if (row.id == id && row.status == QueueStatus.FAILED) row.copy(status = QueueStatus.WAITING, append = true, error = null) else row
        }, queuePaused = false) }
        advanceQueue()
    }

    fun resumeQueue() { _ui.update { it.copy(queuePaused = false) }; advanceQueue() }

    fun requestWipe(context: Context, message: String) {
        if (_ui.value.isBusy) return
        if (staging.value.dirty) _ui.update { it.copy(confirmWipe = true) } else wipeAll(context, message)
    }
    fun dismissWipe() { _ui.update { it.copy(confirmWipe = false) } }

    private fun startOperation(
        phase: OperationPhase,
        cancellable: Boolean = true,
        onError: (Exception) -> Unit = { error -> _ui.update { it.copy(snackbarMessage = error.message ?: "Operation failed") } },
        block: suspend CoroutineScope.() -> Unit
    ) {
        if (_ui.value.isBusy) return
        _ui.update { it.copy(isBusy = true, busyPhase = phase, canCancel = cancellable, isCancelling = false) }
        operation = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try { block() }
            catch (cancelled: CancellationException) {
                if(_ui.value.pendingUnlock == null) updateQueue(QueueStatus.SKIPPED)
                _ui.update { it.copy(queuePaused = true) }
                _ui.update { it.copy(snackbarMessage = "操作已取消，暂存数据未改变 / Cancelled; staged data unchanged") }
                throw cancelled
            } catch (error: Exception) {
                if (!currentCoroutineContext().isActive) {
                    _ui.update { it.copy(snackbarMessage = "操作已取消，暂存数据未改变 / Cancelled; staged data unchanged") }
                    throw CancellationException("Operation cancelled", error)
                }
                onError(error)
                if (_ui.value.pendingUnlock == null) updateQueue(QueueStatus.FAILED, error.javaClass.simpleName)
            }
            finally {
                _ui.update { it.copy(isBusy = false, busyPhase = null, canCancel = false, isCancelling = false) }
                operation = null
                advanceQueue()
            }
        }
        operation?.start()
    }

    fun cancelOperation() {
        if (!_ui.value.canCancel || _ui.value.isCancelling) return
        _ui.update { it.copy(isCancelling = true) }
        operation?.cancel()
        closeActiveInput()
    }

    private fun closeActiveInput() {
        activeInput.getAndSet(null)?.let { stream ->
            // Provider close may block; never perform it on the UI thread.
            CoroutineScope(Dispatchers.IO).launch { try { stream.close() } catch (_: Exception) { } }
        }
    }

    private fun phase(value: OperationPhase) { _ui.update { it.copy(busyPhase = value) } }

    private suspend fun <T> compute(block: () -> T): T = withContext(Dispatchers.Default) {
        val job = currentCoroutineContext()
        ConversionWork.run({ job.ensureActive() }, block)
    }

    private suspend fun readInput(context: Context, uri: Uri, limit: Int = 64 * 1024 * 1024): ByteArray {
        var result: ByteArray? = null
        try {
            return withContext(Dispatchers.IO) {
                val job = currentCoroutineContext()
                val stream = context.contentResolver.openInputStream(uri) ?: error("Cannot read selected file")
                activeInput.set(stream)
                try {
                    ConversionWork.run({ job.ensureActive() }) { stream.use { it.readVaultBytes(limit) } }.also { result = it }
                } finally {
                    activeInput.compareAndSet(stream, null)
                    try { stream.close() } catch (_: Exception) { }
                }
            }
        } catch (error: Exception) { result?.fill(0); throw error }
    }

    fun openQrImport() {
        if (_ui.value.isBusy || _ui.value.pendingMerge != null || _ui.value.pendingCsv != null || _ui.value.pendingUnlock != null || _ui.value.pendingSavePayload != null || _ui.value.pendingExportReview != null || _ui.value.showEncryptDialog) return
        _ui.update { it.copy(qrImportOpen = true, qrError = null) }
    }

    fun closeQrImport() {
        if (_ui.value.isBusy) return
        _ui.update { it.copy(qrImportOpen = false, qrCollection = OtpQrCollection(), qrError = null) }
        updateQueue(QueueStatus.SKIPPED); advanceQueue()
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
        if (_ui.value.isBusy || _ui.value.pendingMerge != null || _ui.value.pendingCsv != null || _ui.value.pendingUnlock != null || _ui.value.pendingSavePayload != null || _ui.value.pendingExportReview != null || _ui.value.showEncryptDialog) return
        _ui.update { it.copy(qrImportOpen = true, qrError = null) }
        startOperation(OperationPhase.QR, onError = { error ->
            _ui.update { it.copy(qrError = (error as? OtpQrException)?.reason ?: OtpQrError.INVALID) }
        }) {
            val previous = _ui.value.qrCollection
            val next = withContext(Dispatchers.IO) { previous.add(read().map(OtpQrCodec::parse)) }
            _ui.update { it.copy(qrCollection = next) }
        }
    }

    fun confirmQrImport(context: Context) {
        val state = _ui.value
        if (state.isBusy || !state.qrCollection.canImport) return
        val bundle = state.qrCollection.bundle(context.getString(R.string.qr_source))
        // QR imports append so opening a shared image cannot overwrite an existing conversion.
        startOperation(OperationPhase.CHECKING) {
            applyImportedBundle(context, bundle, appendMode = staging.value.items.isNotEmpty())
            _ui.update { it.copy(qrImportOpen = false, qrCollection = OtpQrCollection(), qrError = null) }
        }
    }

    fun setImportFormatOverride(format: FormatId?) {
        _ui.update { it.copy(selectedImportOverride = format) }
    }

    fun setTargetFormat(format: FormatId) {
        targetChosen = true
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
        updateQueue(QueueStatus.SKIPPED)
        advanceQueue()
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
        startOperation(OperationPhase.CXF, onError = { error ->
            _ui.update { it.copy(snackbarMessage = activity.getString(CredentialExchangeErrors.message(error))) }
        }) {
            _ui.update { it.copy(lastExportResult = null) }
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
                    warnings = warnings,
                    accounting = decoded.accounting
                )
                applyImportedBundle(activity, bundle, appendMode)
            } catch (_: ImportCredentialsCancellationException) {
                // User cancelled system picker
            }
        }
    }

    fun handlePickedFile(context: Context, uri: Uri, appendMode: Boolean, requestedFormat: FormatId? = _ui.value.selectedImportOverride) {
        if (_ui.value.isBusy || _ui.value.pendingMerge != null) return
        if (runCatching { context.contentResolver.getType(uri)?.startsWith("image/") == true }.getOrDefault(false)) {
            readQrImages(context, listOf(uri))
            return
        }
        val override = requestedFormat
        setImportFormatOverride(null)
        startOperation(OperationPhase.READING) {
            _ui.update { it.copy(lastExportResult = null, unlockError = null) }
            var input: ByteArray? = null
            try {
                val fileName = withContext(Dispatchers.IO) { resolveDisplayName(context, uri) }
            val queueId = activeQueueId
            _ui.update { it.copy(importQueue = it.importQueue.map { row -> if(row.id == queueId) row.copy(label = fileName) else row }) }
                _ui.update { it.copy(importQueue = it.importQueue.map { row -> if (row.id == activeQueueId) row.copy(label = fileName) else row }) }
                val bytes = readInput(context, uri)
                input = bytes
                phase(OperationPhase.DETECTING)
                val detected = override ?: compute {
                    FormatRegistry.detectFormat(bytes, fileName)
                }
                val needsPassword = compute {
                    FormatRegistry.requiresPasswordToImport(bytes, detected)
                }
                if (needsPassword) {
                    _ui.value.pendingUnlock?.bytes?.fill(0)
                    _ui.update {
                        it.copy(
                            pendingUnlock = PendingUnlockFile(bytes, fileName, detected, override, appendMode)
                        )
                    }
                    input = null // Ownership moves to the unlock dialog for password retries.
                } else {
                    phase(OperationPhase.IMPORTING)
                    val bundle = compute {
                        FormatRegistry.importBytes(bytes, fileName, override)
                    }
                    bytes.fill(0)
                    applyImportedBundle(context, bundle, appendMode)
                }
            } finally {
                input?.fill(0)
            }
        }
    }

    fun unlockAndImportPendingFile(context: Context, password: String, keyFileUri: Uri?) {
        if (_ui.value.isBusy) return
        val pending = _ui.value.pendingUnlock ?: return
        startOperation(OperationPhase.DECRYPTING, onError = { error ->
            _ui.update { it.copy(unlockError = error.message ?: "Wrong password or unsupported file") }
        }) {
            _ui.update { it.copy(unlockError = null) }
            val keyBytes = keyFileUri?.let { readInput(context, it, 1024 * 1024) }
            val bundle = try {
                compute {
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
            applyImportedBundle(context, bundle, pending.appendMode)
            pending.bytes.fill(0)
            _ui.update { it.copy(pendingUnlock = null, unlockError = null) }
        }
    }

    fun beginFileExport(shareMode: Boolean) {
        if (_ui.value.isBusy || _ui.value.pendingSavePayload != null || _ui.value.pendingMerge != null) return
        val selected = staging.value.selectedItems
        val target = _ui.value.targetFormat
        if(selected.isEmpty() || target == FormatId.CXF_SYSTEM) return
        startOperation(OperationPhase.CHECKING) {
            val reports = compute { selected.map { ConversionWork.checkpoint(); ConversionAudit.inspect(it, target) } }
            reviewedItems = selected; reviewedTarget = target
            reviewIsLossless = reports.all { !it.failed && it.outputCount > 0 && it.fields.none { field ->
                field.key !in setOf("created", "modified", "metadata") && field.outcome in setOf(takagi.ru.rosettapass.codec.FieldOutcome.LOST, takagi.ru.rosettapass.codec.FieldOutcome.CHANGED)
            } }
            _ui.update { it.copy(pendingExportReview = reports, exportToShareAfterEncrypt = shareMode) }
        }
    }

    fun beginDownloadsExport() {
        if(_ui.value.isBusy) return
        _ui.update { it.copy(saveToDownloads = true) }
        beginFileExport(false)
    }
    fun beginPickerExport(share: Boolean) {
        if(_ui.value.isBusy) return
        _ui.update { it.copy(saveToDownloads = false) }
        beginFileExport(share)
    }

    fun writeExportToDownloads(context: Context, payload: PendingExportPayload) {
        if(android.os.Build.VERSION.SDK_INT < 29) return
        startOperation(OperationPhase.SAVING, cancellable = false) {
            _ui.update { it.copy(pendingSavePayload = null, lastExportResult = null) }
            var destination: Uri? = null
            try {
                withContext(Dispatchers.IO) {
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, payload.suggestedName)
                        put(android.provider.MediaStore.MediaColumns.MIME_TYPE, if(payload.report) "application/json" else payload.format.mimeType)
                        put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/RosettaPass")
                        put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val uri = context.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("Cannot create download")
                    destination = uri
                    context.contentResolver.openOutputStream(uri, "w")?.use { it.write(payload.bytes); it.flush() }
                        ?: error("Cannot write download")
                    val saved = context.contentResolver.openInputStream(uri)?.use { it.readVaultBytes(128 * 1024 * 1024) }
                        ?: error("Cannot verify saved download")
                    try { require(saved.contentEquals(payload.bytes)) { "Saved file verification failed" } } finally { saved.fill(0) }
                    require(context.contentResolver.update(uri, android.content.ContentValues().apply {
                        put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
                    }, null, null) == 1) { "Cannot publish verified download" }
                }
                if(!payload.report) StagingRepository.markSaved(payload.sourceItems)
                _ui.update { it.copy(snackbarMessage = "已保存到 Download/RosettaPass / Saved to Download/RosettaPass",
                    lastExportResult = if(payload.report) null else ExportResultBanner(payload.format, payload.count, payload.warnings)) }
            } catch(error: Exception) {
                withContext(Dispatchers.IO) { destination?.let { runCatching { context.contentResolver.delete(it, null, null) } } }
                throw error
            } finally { payload.bytes.fill(0) }
        }
    }

    fun dismissExportReview() { _ui.update { it.copy(pendingExportReview = null) } }

    fun confirmExportReview() {
        val reports = _ui.value.pendingExportReview ?: return
        if(reports.any { it.failed }) return
        val shareMode = _ui.value.exportToShareAfterEncrypt
        _ui.update { it.copy(pendingExportReview = null) }
        beginReviewedExport(shareMode)
    }

    fun prepareReport(includeLabels: Boolean = false) {
        if(_ui.value.isBusy || _ui.value.pendingSavePayload != null) return
        val state = staging.value
        val target = _ui.value.targetFormat
        startOperation(OperationPhase.CHECKING) {
            val bytes = compute { takagi.ru.rosettapass.codec.MigrationReport.bytes(state, target, includeLabels, state.selectedItems == lastVerifiedItems && target == lastVerifiedTarget, lastVerifiedCount) }
            _ui.update { it.copy(pendingSavePayload = PendingExportPayload(target, "migration-report.json", bytes,
                state.selectedItems.size, emptyList(), report = true), exportToShareAfterEncrypt = false, saveToDownloads = android.os.Build.VERSION.SDK_INT >= 29) }
        }
    }

    private fun beginReviewedExport(shareMode: Boolean) {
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
        if(staging.value.selectedItems != reviewedItems || target != reviewedTarget) {
            _ui.update { it.copy(snackbarMessage = "记录或目标已变化，请重新检查 / Records or destination changed; review again") }; return
        }
        if (_ui.value.isBusy || _ui.value.pendingSavePayload != null) return
        val selected = staging.value.selectedItems
        if (selected.isEmpty()) return
        startOperation(OperationPhase.EXPORTING) {
            _ui.update { it.copy(lastExportResult = null) }
            var output: ByteArray? = null
            try {
                val verified = compute {
                    ConversionAudit.exportVerified(selected, target, password) { phase(OperationPhase.VERIFYING) }
                        .also { output = it.bytes }
                }
                lastVerifiedItems = selected; lastVerifiedTarget = target; lastVerifiedCount = verified.readableCount
                val payload = PendingExportPayload(
                    format = target,
                    suggestedName = FormatRegistry.suggestedFileName(target),
                    bytes = verified.bytes,
                    count = verified.readableCount,
                    warnings = verified.warnings,
                    sourceItems = if(reviewIsLossless) selected else emptyList()
                )
                _ui.update {
                    it.copy(
                        exportToShareAfterEncrypt = shareMode,
                        pendingSavePayload = payload
                    )
                }
                output = null // Ownership moves to pendingSavePayload.
            } finally { output?.fill(0) }
        }
    }

    fun writeExportToUri(context: Context, uri: Uri, payload: PendingExportPayload) {
        startOperation(OperationPhase.SAVING, cancellable = false, onError = { error ->
            _ui.update { it.copy(lastExportResult = null, snackbarMessage =
                "保存未完成，目标文件可能不完整，请重新导出 / Save failed; destination may be incomplete. Export again. (${error.javaClass.simpleName})") }
        }) {
            _ui.update { it.copy(pendingSavePayload = null, lastExportResult = null) }
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(payload.bytes)
                        out.flush()
                    } ?: throw IllegalStateException("Cannot open destination URI")
                }
                _ui.update {
                    it.copy(
                        lastExportResult = ExportResultBanner(payload.format, payload.count, payload.warnings)
                    )
                }
                if(payload.report) _ui.update { it.copy(lastExportResult = null, snackbarMessage = "迁移报告已保存 / Migration report saved") }
                else StagingRepository.markSaved(payload.sourceItems)
            } finally { payload.bytes.fill(0) }
        }
    }

    suspend fun createTempShareFile(context: Context, payload: PendingExportPayload): File {
        check(!_ui.value.isBusy)
        operation = currentCoroutineContext()[Job]
        _ui.update { it.copy(isBusy = true, busyPhase = OperationPhase.SAVING, canCancel = false) }
        var created: File? = null
        try {
            return withContext(Dispatchers.IO) {
                val lifetime = (context.applicationContext as takagi.ru.rosettapass.RosettaPassApp).workflow.state.value.shareMinutes * 60_000L
                ShareExportCache(context.cacheDir).create(payload.suggestedName, payload.bytes, lifetime).also { created = it }
            }
        } catch (error: Exception) { created?.delete(); throw error }
        finally {
            operation = null
            _ui.update { it.copy(isBusy = false, busyPhase = null, canCancel = false, isCancelling = false) }
        }
    }

    fun completeShare(context: Context, payload: PendingExportPayload) {
        payload.bytes.fill(0)
        _ui.update {
            it.copy(
                pendingSavePayload = null,
                lastExportResult = ExportResultBanner(payload.format, payload.count, payload.warnings, shared = true),
                snackbarMessage = context.getString(R.string.share_expiry_hint)
            )
        }
    }

    fun reportShareFailure(error: Exception) {
        consumePendingSave()
        _ui.update { it.copy(lastExportResult = null, snackbarMessage = error.message ?: "Unable to share file") }
    }

    fun wipeAll(context: Context, toastMessage: String): Boolean {
        val models = sessionModels.keys.toList()
        if (models.any { it.ui.value.isBusy } || StagingRepository.activeTransfers > 0) {
            _ui.update { it.copy(snackbarMessage = "请等待当前操作结束 / Wait for the current operation") }
            return false
        }
        models.forEach { it.clearPendingSession(toastMessage) }
        StagingRepository.clear()
        ShareExportCache(context.cacheDir).clear()
        refreshCxfRegistration(context)
        return true
    }

    private fun clearPendingSession(toastMessage: String) {
        _ui.value.pendingUnlock?.bytes?.fill(0)
        _ui.value.pendingSavePayload?.bytes?.fill(0)
        _ui.value.pendingCsv?.bytes?.fill(0)
        externalHandoff = false
        activeQueueId = null
        targetChosen = false
        reviewedItems = null; reviewedTarget = null; reviewIsLossless = false
        lastVerifiedItems = null; lastVerifiedTarget = null; lastVerifiedCount = 0
        queueContext = null
        _ui.update {
            it.copy(
                selectedImportOverride = null,
                pendingExportReview = null,
                pendingCsv = null,
                incomingFiles = emptyList(), confirmWipe = false, importQueue = emptyList(), queuePaused = false,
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
                mergeChoices = emptyMap(), mergeFields = emptyMap(),
                snackbarMessage = toastMessage
            )
        }
    }

    private suspend fun applyImportedBundle(context: Context, bundle: VaultBundle, appendMode: Boolean) {
        if (bundle.items.isEmpty()) {
            _ui.update { it.copy(snackbarMessage = context.getString(takagi.ru.rosettapass.R.string.import_empty)) }
            return
        }
        phase(OperationPhase.CHECKING)
        val baseline = staging.value.items
        val plan = compute { ImportMerge.prepare(baseline, bundle, replaceAll = !appendMode) }
        if (plan.conflicts.isNotEmpty()) {
            _ui.update { it.copy(pendingMerge = plan, mergeChoices = emptyMap(), mergeFields = emptyMap(), lastExportResult = null) }
            return
        }
        val merged = compute { ImportMerge.resolve(plan, emptyMap()) }
        currentCoroutineContext().ensureActive()
        StagingRepository.applyResolvedMerge(plan, emptyMap(), merged)
        finishImport(context, bundle, appendMode)
    }

    fun chooseMerge(index: Int, choice: MergeChoice) {
        val conflict = _ui.value.pendingMerge?.conflicts?.firstOrNull { it.incomingIndex == index } ?: return
        if (choice in setOf(MergeChoice.REPLACE, MergeChoice.MERGE) && !conflict.canReplace) return
        _ui.update { it.copy(mergeChoices = it.mergeChoices + (index to choice)) }
    }

    fun chooseMergeField(index: Int, key: String) {
        if(_ui.value.isBusy) return
        _ui.update { state ->
            val current = state.mergeFields[index].orEmpty()
            state.copy(mergeFields = state.mergeFields + (index to if(key in current) current - key else current + key))
        }
    }

    fun cancelMerge() {
        if (_ui.value.isBusy) return
        _ui.update { it.copy(pendingMerge = null, mergeChoices = emptyMap(), mergeFields = emptyMap()) }
        updateQueue(QueueStatus.SKIPPED); advanceQueue()
    }

    fun chooseAllMerges(choice: MergeChoice) {
        if (choice == MergeChoice.MERGE) return
        val plan = _ui.value.pendingMerge ?: return
        _ui.update { state ->
            val updated = state.mergeChoices.toMutableMap()
            plan.conflicts.forEach { conflict ->
                if (choice != MergeChoice.REPLACE || conflict.canReplace) {
                    updated[conflict.incomingIndex] = choice
                }
            }
            state.copy(mergeChoices = updated)
        }
    }

    fun confirmMerge(context: Context) {
        val state = _ui.value
        if (state.isBusy) return
        val plan = state.pendingMerge ?: return
        if (plan.conflicts.any { it.incomingIndex !in state.mergeChoices }) return
        startOperation(OperationPhase.CHECKING) {
            val merged = compute { ImportMerge.resolve(plan, state.mergeChoices, state.mergeFields) }
            currentCoroutineContext().ensureActive()
            StagingRepository.applyResolvedMerge(plan, state.mergeChoices, merged)
            _ui.update { it.copy(pendingMerge = null, mergeChoices = emptyMap(), mergeFields = emptyMap()) }
            finishImport(context, plan.bundle, appendMode = !plan.replaceAll)
        }
    }

    private fun finishImport(context: Context, bundle: VaultBundle, appendMode: Boolean) {
        // Smart default target: if imported via CXF, suggest KDBX; if imported from file, suggest CXF System or Bitwarden JSON
        val smartTarget = (context.applicationContext as takagi.ru.rosettapass.RosettaPassApp).workflow.state.value.defaultTarget
        _ui.update {
            it.copy(
                targetFormat = if (appendMode || targetChosen) it.targetFormat else smartTarget,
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
        sessionModels.remove(this)
        val unlock = _ui.value.pendingUnlock?.bytes
        val export = _ui.value.pendingSavePayload?.bytes
        val csv = _ui.value.pendingCsv?.bytes
        val running = operation
        running?.cancel()
        closeActiveInput()
        if (running != null) running.invokeOnCompletion { unlock?.fill(0); export?.fill(0); csv?.fill(0) }
        else { unlock?.fill(0); export?.fill(0); csv?.fill(0) }
        super.onCleared()
    }
}
