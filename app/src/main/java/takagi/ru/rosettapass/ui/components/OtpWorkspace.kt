package takagi.ru.rosettapass.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import kotlinx.coroutines.delay
import takagi.ru.rosettapass.codec.otp.OtpVerification
import takagi.ru.rosettapass.model.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OtpWorkspace(items: List<VaultItem>, close: () -> Unit) {
    val rows = remember(items) { items.filter { it.totp != null } }
    if(rows.isEmpty()) { close(); return }
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var index by remember { mutableIntStateOf(0) }
    var reveal by remember(index) { mutableStateOf(false) }
    var confirmed by remember { mutableStateOf(setOf<String>()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    val item = rows[index.coerceIn(rows.indices)]
    val otp = item.totp!!
    LaunchedEffect(reveal) { while(reveal) { now = System.currentTimeMillis() / 1000; delay(250) } }
    val uri = remember(item) { runCatching { OtpVerification.uri(otp, item.title) }.getOrNull() }
    val qr = remember(uri, reveal) {
        if(uri == null || !reveal) null else runCatching {
            val matrix = MultiFormatWriter().encode(uri, BarcodeFormat.QR_CODE, 720, 720,
                mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 4))
            Bitmap.createBitmap(720, 720, Bitmap.Config.ARGB_8888).apply {
                setPixels(IntArray(720 * 720) { if(matrix[it % 720, it / 720]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }, 0, 720, 0, 0, 720, 720)
            }
        }.getOrNull()
    }
    DisposableEffect(qr) { onDispose { qr?.eraseColor(android.graphics.Color.WHITE); qr?.recycle() } }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(Modifier.fillMaxSize(), topBar = { TopAppBar(title = { Text(if(zh) "验证器迁移" else "Authenticator migration") }) },
            bottomBar = { Row(Modifier.navigationBarsPadding().padding(12.dp)) {
                TextButton(onClick = close) { Text(if(zh) "关闭" else "Close") }
                TextButton(onClick = { index-- }, enabled = index > 0) { Text(if(zh) "上一个" else "Previous") }
                TextButton(onClick = { index++ }, enabled = index < rows.lastIndex) { Text(if(zh) "下一个" else "Next") }
            } }) { padding ->
            Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${index + 1} / ${rows.size} · ${item.title}", style = MaterialTheme.typography.titleLarge)
                Text("${otp.otpType} · ${otp.algorithm} · ${otp.digits} · ${otp.period}s")
                Text(if(zh) "标准 OTP 二维码。请用目标验证器扫描，并核对同一时刻的验证码。二维码包含密钥，请勿截图或发送给他人。" else "Standard OTP QR. Scan in your destination authenticator and compare codes at the same time. The QR contains the secret.")
                if(uri == null) Text(if(zh) "此类型或参数暂不支持二维码核验，请使用原生备份。" else "Use a native backup for this token type or parameters.")
                else Button(onClick = { reveal = !reveal }) { Text(if(zh) { if(reveal) "隐藏二维码与验证码" else "显示二维码与验证码" } else if(reveal) "Hide QR and code" else "Show QR and code") }
                if(reveal) {
                    qr?.let { Image(it.asImageBitmap(), if(zh) "验证器迁移二维码" else "Authenticator transfer QR", Modifier.fillMaxWidth().aspectRatio(1f)) }
                    if (qr == null) Text(if (zh) "无法生成二维码，内容可能过长。请使用验证器备份文件导出。"
                        else "Unable to create a QR; the content may be too long. Export an authenticator backup file.")
                    Text(runCatching { OtpVerification.code(otp, now) }.getOrDefault("—"), style = MaterialTheme.typography.headlineLarge)
                    Text(if(otp.otpType == OtpType.HOTP) "HOTP counter: ${otp.counter}" else "${otp.period - now % otp.period}s")
                }
                Row { Checkbox(item.id in confirmed, { confirmed = if(it) confirmed + item.id else confirmed - item.id }); Text(if(zh) "已在目标验证器核对" else "Verified in destination authenticator") }
                Text(if(zh) "已核对 ${confirmed.size}/${rows.size}；仅本次会话保存确认状态。HOTP 不自动递增。" else "Verified ${confirmed.size}/${rows.size} this session. HOTP counter stays unchanged.")
            }
        }
    }
}
