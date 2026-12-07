package takagi.ru.rosettapass.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.*
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.codec.otp.messageRes
import takagi.ru.rosettapass.state.ConverterUiState

@Composable
fun OtpQrImportScreen(
    ui: ConverterUiState, onClose: () -> Unit, onText: (String) -> Unit,
    onImages: (List<Uri>) -> Unit, onClear: () -> Unit, onConfirm: () -> Unit
) {
    var scanning by rememberSaveable { mutableStateOf(false) }
    // Secret input must never enter saved instance state.
    var text by remember { mutableStateOf("") }
    val session = androidx.activity.compose.LocalActivity.current as? takagi.ru.rosettapass.SessionActivity
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        session?.externalPickerActive = false
        if (it.isNotEmpty()) onImages(it)
    }
    BackHandler { if (scanning) scanning = false else if (!ui.isBusy) onClose() }
    if (scanning) {
        OtpCameraScanner(onClose = { scanning = false }, onResult = { scanning = false; onText(it) })
        return
    }
    val credentials = remember(ui.qrCollection) { ui.qrCollection.credentials }
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 20.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.qr_import), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onClose, enabled = !ui.isBusy) { Text(stringResource(R.string.qr_close)) }
                }
                LazyColumn(Modifier.weight(1f).testTag("qr_content"), contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { Text(stringResource(R.string.qr_hint), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    item {
                        Button(onClick = { scanning = true }, enabled = !ui.isBusy, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.qr_scan))
                        }
                        OutlinedButton(onClick = { session?.externalPickerActive = true; picker.launch(arrayOf("image/*")) }, enabled = !ui.isBusy, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.qr_images))
                        }
                    }
                    item {
                        OutlinedTextField(value = text, onValueChange = { if (it.length <= 64 * 1024) text = it },
                            label = { Text(stringResource(R.string.qr_uri)) }, modifier = Modifier.fillMaxWidth().testTag("qr_uri"),
                            enabled = !ui.isBusy, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password))
                        TextButton(onClick = { onText(text); text = "" }, enabled = text.isNotBlank() && !ui.isBusy) {
                            Text(stringResource(R.string.qr_parse))
                        }
                    }
                    if (ui.isBusy) item {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(stringResource(R.string.qr_loading))
                    }
                    ui.qrError?.let { error -> item {
                        Text(stringResource(error.messageRes()), Modifier.testTag("qr_error"), color = MaterialTheme.colorScheme.error)
                    } }
                    if (ui.qrCollection.missingParts > 0) item {
                        Text(stringResource(R.string.qr_missing, ui.qrCollection.missingParts), color = MaterialTheme.colorScheme.error)
                    }
                    item { Text(stringResource(R.string.qr_review, credentials.size), style = MaterialTheme.typography.titleMedium) }
                    itemsIndexed(credentials) { _, otp ->
                        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(otp.issuer.ifBlank { otp.accountName }, style = MaterialTheme.typography.titleSmall)
                                if (otp.accountName.isNotEmpty()) Text(otp.accountName)
                                Text("${otp.otpType} · ${otp.algorithm} · ${otp.digits}", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    if (credentials.isNotEmpty()) item {
                        TextButton(onClick = onClear, enabled = !ui.isBusy) { Text(stringResource(R.string.qr_clear)) }
                    }
                    item { Text(stringResource(R.string.qr_memory_hint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                Button(onClick = onConfirm, enabled = ui.qrCollection.canImport && !ui.isBusy,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.qr_confirm))
                }
            }
        }
    }
}

@Composable
private fun OtpCameraScanner(onClose: () -> Unit, onResult: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var cameraError by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val latestResult by rememberUpdatedState(onResult)
    val barcodeView = remember { BarcodeView(context).apply {
        setUseTextureView(true)
        decoderFactory = DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE))
        addStateListener(object : CameraPreview.StateListener {
            override fun previewSized() = Unit
            override fun previewStarted() = Unit
            override fun previewStopped() = Unit
            override fun cameraClosed() = Unit
            override fun cameraError(error: Exception) { cameraError = true; pause() }
        })
        decodeSingle(object : BarcodeCallback {
            override fun barcodeResult(result: BarcodeResult) { pause(); latestResult(result.text) }
        })
    } }
    DisposableEffect(lifecycle, granted) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                if (granted) barcodeView.resume()
            } else if (event == Lifecycle.Event.ON_PAUSE) barcodeView.pause()
        }
        lifecycle.addObserver(observer)
        if (granted && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) barcodeView.resume()
        onDispose { lifecycle.removeObserver(observer); barcodeView.pause() }
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            TextButton(onClick = onClose) { Text(stringResource(R.string.qr_close)) }
            Text(stringResource(R.string.qr_scan_hint), style = MaterialTheme.typography.titleMedium)
            if (!granted) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.qr_permission))
                    Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text(stringResource(R.string.qr_grant)) }
                    TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        "package:${context.packageName}".toUri())) }) { Text(stringResource(R.string.qr_app_settings)) }
                }
            } else if (cameraError) {
                Text(stringResource(R.string.qr_camera_error), color = MaterialTheme.colorScheme.error)
            } else {
                AndroidView(factory = { barcodeView }, modifier = Modifier.fillMaxWidth().weight(1f).testTag("qr_camera"))
            }
        }
    }
}
