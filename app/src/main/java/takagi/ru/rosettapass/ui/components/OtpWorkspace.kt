package takagi.ru.rosettapass.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import kotlinx.coroutines.delay
import takagi.ru.rosettapass.codec.otp.OtpVerification
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.ui.icons.rounded.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OtpWorkspace(items: List<VaultItem>, close: () -> Unit) {
    val rows = remember(items) { items.filter { it.totp != null } }
    if (rows.isEmpty()) {
        close()
        return
    }
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var index by remember { mutableIntStateOf(0) }
    var reveal by remember(index) { mutableStateOf(false) }
    var confirmed by remember { mutableStateOf(setOf<String>()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    val item = rows[index.coerceIn(rows.indices)]
    val otp = item.totp!!
    val isConfirmed = item.id in confirmed

    LaunchedEffect(reveal) {
        while (reveal) {
            now = System.currentTimeMillis() / 1000
            delay(250)
        }
    }

    val uri = remember(item) { runCatching { OtpVerification.uri(otp, item.title) }.getOrNull() }
    val qr = remember(uri, reveal) {
        if (uri == null || !reveal) null else runCatching {
            val matrix = MultiFormatWriter().encode(
                uri,
                BarcodeFormat.QR_CODE,
                720,
                720,
                mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 2)
            )
            Bitmap.createBitmap(720, 720, Bitmap.Config.ARGB_8888).apply {
                setPixels(
                    IntArray(720 * 720) {
                        if (matrix[it % 720, it / 720]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
                    },
                    0, 720, 0, 0, 720, 720
                )
            }
        }.getOrNull()
    }
    DisposableEffect(qr) {
        onDispose {
            qr?.eraseColor(android.graphics.Color.WHITE)
            qr?.recycle()
        }
    }

    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (zh) "验证器迁移" else "Authenticator migration",
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            MetaPill(
                                text = "${confirmed.size}/${rows.size}",
                                mono = true,
                                icon = Icons.Rounded.Check,
                                containerColor = if (confirmed.size == rows.size) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = if (confirmed.size == rows.size) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = close) {
                            Icon(Icons.Rounded.Close, contentDescription = if (zh) "关闭" else "Close")
                        }
                    }
                )
            },
            bottomBar = {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, tonalElevation = 2.dp) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { index-- },
                                enabled = index > 0,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(if (zh) "上一个" else "Previous")
                            }
                            TextButton(onClick = close, modifier = Modifier.weight(1f)) {
                                Text(if (zh) "关闭" else "Close")
                            }
                            Button(
                                onClick = { index++ },
                                enabled = index < rows.lastIndex,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(if (zh) "下一个" else "Next")
                            }
                        }
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Account Header Card
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${index + 1} / ${rows.size} · ${item.title}",
                                style = MaterialTheme.typography.titleLarge
                            )
                            val sub = listOf(otp.issuer, otp.accountName).filter { it.isNotBlank() }.distinct().joinToString(" · ")
                            if (sub.isNotBlank() && sub != item.title) {
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MetaPill(text = otp.otpType.name, mono = true)
                                MetaPill(text = otp.algorithm, mono = true)
                                MetaPill(text = if (zh) "${otp.digits} 位" else "${otp.digits} digits", mono = true)
                                MetaPill(
                                    text = if (otp.otpType == OtpType.HOTP) "Counter ${otp.counter}" else "${otp.period}s",
                                    mono = true
                                )
                            }
                        }
                    }

                    // Tactile QR & Live Code Stage
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .animateContentSize()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            if (uri == null) {
                                Icon(
                                    Icons.Rounded.Warning,
                                    contentDescription = null,
                                    modifier = Modifier.size(36.dp),
                                    tint = MaterialTheme.colorScheme.tertiary
                                )
                                Text(
                                    text = if (zh) "此类型或参数暂不支持二维码核验，请使用原生备份。"
                                    else "Use a native backup for this token type or parameters.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else if (!reveal) {
                                WorkbenchIconBox(
                                    icon = Icons.Rounded.QrCode2,
                                    sizeDp = 64,
                                    shape = RoundedCornerShape(18.dp)
                                )
                                Text(
                                    text = if (zh) "标准 OTP 二维码默认隐藏" else "Standard OTP QR hidden",
                                    style = MaterialTheme.typography.titleMedium,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = if (zh) "请用目标验证器扫描，并核对同一时刻的验证码。二维码包含密钥，请勿截图或发送给他人。"
                                    else "Scan in your destination authenticator and compare live codes. The QR contains your secret key.",
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = { reveal = true },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (zh) "显示二维码与验证码" else "Show QR and code")
                                }
                            } else {
                                if (qr != null) {
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = Color.White,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        Image(
                                            bitmap = qr.asImageBitmap(),
                                            contentDescription = if (zh) "验证器迁移二维码" else "Authenticator transfer QR",
                                            modifier = Modifier
                                                .sizeIn(maxWidth = 260.dp, maxHeight = 260.dp)
                                                .fillMaxWidth()
                                                .aspectRatio(1f)
                                                .padding(14.dp)
                                        )
                                    }
                                } else {
                                    Text(
                                        text = if (zh) "无法生成二维码，内容可能过长。请使用验证器备份文件导出。"
                                        else "Unable to create a QR; the content may be too long. Export an authenticator backup file.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        textAlign = TextAlign.Center
                                    )
                                }

                                val code = runCatching { OtpVerification.code(otp, now) }.getOrDefault("—")
                                Text(
                                    text = code,
                                    style = MaterialTheme.typography.headlineLarge.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 6.sp
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )

                                if (otp.otpType == OtpType.HOTP) {
                                    MetaPill(text = "HOTP counter: ${otp.counter}", mono = true)
                                } else {
                                    val period = otp.period.coerceAtLeast(1)
                                    val remaining = period - (now % period)
                                    Column(
                                        Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        LinearProgressIndicator(
                                            progress = { remaining.toFloat() / period.toFloat() },
                                            modifier = Modifier
                                                .fillMaxWidth(0.75f)
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                        )
                                        Text(
                                            text = "${remaining}s",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                FilledTonalButton(
                                    onClick = { reveal = false },
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (zh) "隐藏二维码与验证码" else "Hide QR and code")
                                }
                            }
                        }
                    }

                    // Verification checkbox card
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (isConfirmed) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = if (isConfirmed) BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)) else null
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .toggleable(
                                    value = isConfirmed,
                                    role = Role.Checkbox,
                                    onValueChange = { checked ->
                                        confirmed = if (checked) confirmed + item.id else confirmed - item.id
                                    }
                                )
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Checkbox(checked = isConfirmed, onCheckedChange = null)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (zh) "已在目标验证器核对" else "Verified in destination authenticator",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (zh) "已核对 ${confirmed.size}/${rows.size}；仅本次会话保存确认状态。HOTP 不自动递增。"
                                    else "Verified ${confirmed.size}/${rows.size} this session. HOTP counter stays unchanged.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
