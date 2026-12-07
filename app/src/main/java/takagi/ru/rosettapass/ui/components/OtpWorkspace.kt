package takagi.ru.rosettapass.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import kotlinx.coroutines.delay
import takagi.ru.rosettapass.codec.otp.OtpVerification
import takagi.ru.rosettapass.model.OtpType
import takagi.ru.rosettapass.model.VaultItem
import takagi.ru.rosettapass.ui.icons.rounded.QrCode2
import takagi.ru.rosettapass.ui.icons.rounded.Visibility
import takagi.ru.rosettapass.ui.icons.rounded.VisibilityOff

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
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

    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val scaleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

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
                                style = MaterialTheme.typography.titleLargeEmphasized,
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
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    tonalElevation = 2.dp
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { index-- },
                            enabled = index > 0,
                            shapes = ButtonDefaults.shapes()
                        ) {
                            Text(if (zh) "上一个" else "Previous")
                        }
                        TextButton(onClick = close, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                            Text(if (zh) "关闭" else "Close")
                        }
                        Button(
                            onClick = { index++ },
                            enabled = index < rows.lastIndex,
                            shapes = ButtonDefaults.shapes()
                        ) {
                            Text(if (zh) "下一个" else "Next")
                        }
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                AnimatedContent(
                    targetState = index,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(spatialSpec) { dir * (it / 5) } + fadeIn(effectsSpec)) togetherWith
                            (slideOutHorizontally(spatialSpec) { -dir * (it / 6) } + fadeOut(effectsSpec))
                    },
                    label = "otpAccountSwitch"
                ) { activeIndex ->
                    val currentItem = rows[activeIndex.coerceIn(rows.indices)]
                    val currentOtp = currentItem.totp!!
                    val currentConfirmed = currentItem.id in confirmed
                    val verifyBg by animateColorAsState(
                        targetValue = if (currentConfirmed) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                        label = "otpVerifyBg"
                    )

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
                            shape = RoundedCornerShape(28.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "${activeIndex + 1} / ${rows.size} · ${currentItem.title}",
                                    style = MaterialTheme.typography.titleLargeEmphasized
                                )
                                val sub = listOf(currentOtp.issuer, currentOtp.accountName)
                                    .filter { it.isNotBlank() }.distinct().joinToString(" · ")
                                if (sub.isNotBlank() && sub != currentItem.title) {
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
                                    MetaPill(text = currentOtp.otpType.name, mono = true)
                                    MetaPill(text = currentOtp.algorithm, mono = true)
                                    MetaPill(text = if (zh) "${currentOtp.digits} 位" else "${currentOtp.digits} digits", mono = true)
                                    MetaPill(
                                        text = if (currentOtp.otpType == OtpType.HOTP) "Counter ${currentOtp.counter}" else "${currentOtp.period}s",
                                        mono = true
                                    )
                                }
                            }
                        }

                        // Sculptural QR & Live Code Stage with smooth spring reveal
                        Surface(
                            shape = RoundedCornerShape(30.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            AnimatedContent(
                                targetState = reveal && activeIndex == index,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
                                transitionSpec = {
                                    (scaleIn(scaleSpec, initialScale = 0.92f) + fadeIn(effectsSpec)) togetherWith
                                        (scaleOut(scaleSpec, targetScale = 0.94f) + fadeOut(effectsSpec))
                                },
                                label = "qrRevealTransition"
                            ) { isRevealed ->
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(22.dp),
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
                                    } else if (!isRevealed || !reveal || activeIndex != index) {
                                        // AnimatedContent retains outgoing content during its exit. Revoke
                                        // sensitive pixels immediately while the surrounding card animates.
                                        ExpressiveShapeIcon(
                                            icon = Icons.Rounded.QrCode2,
                                            restingShape = MaterialShapes.Sunny,
                                            activeShape = MaterialShapes.SoftBurst,
                                            active = false,
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            size = 72.dp
                                        )
                                        Text(
                                            text = if (zh) "标准 OTP 二维码默认隐藏" else "Standard OTP QR hidden",
                                            style = MaterialTheme.typography.titleMediumEmphasized,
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
                                            shapes = ButtonDefaults.shapes(),
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
                                        ) {
                                            Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(if (zh) "显示二维码与验证码" else "Show QR and code")
                                        }
                                    } else {
                                        if (qr != null) {
                                            Surface(
                                                shape = RoundedCornerShape(24.dp),
                                                color = Color.White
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

                                        val code = runCatching { OtpVerification.code(currentOtp, now) }.getOrDefault("—")
                                        Text(
                                            text = code,
                                            style = MaterialTheme.typography.displaySmallEmphasized.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.ExtraBold,
                                                letterSpacing = 6.sp
                                            ),
                                            color = MaterialTheme.colorScheme.primary
                                        )

                                        if (currentOtp.otpType == OtpType.HOTP) {
                                            MetaPill(text = "HOTP counter: ${currentOtp.counter}", mono = true)
                                        } else {
                                            val period = currentOtp.period.coerceAtLeast(1)
                                            val remaining = period - (now % period)
                                            Column(
                                                Modifier.fillMaxWidth(),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                LinearWavyProgressIndicator(
                                                    progress = { remaining.toFloat() / period.toFloat() },
                                                    modifier = Modifier.fillMaxWidth(0.78f)
                                                )
                                                Text(
                                                    text = "${remaining}s",
                                                    style = MaterialTheme.typography.labelMediumEmphasized.copy(fontFamily = FontFamily.Monospace),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        FilledTonalButton(
                                            onClick = { reveal = false },
                                            shapes = ButtonDefaults.shapes()
                                        ) {
                                            Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(if (zh) "隐藏二维码与验证码" else "Hide QR and code")
                                        }
                                    }
                                }
                            }
                        }

                        // Verification toggle card with morphing polygon check emblem
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = verifyBg
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .toggleable(
                                        value = currentConfirmed,
                                        role = Role.Checkbox,
                                        onValueChange = { checked ->
                                            confirmed = if (checked) confirmed + currentItem.id else confirmed - currentItem.id
                                        }
                                    )
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Checkbox(checked = currentConfirmed, onCheckedChange = null)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = if (zh) "已在目标验证器核对" else "Verified in destination authenticator",
                                        style = MaterialTheme.typography.titleSmallEmphasized
                                    )
                                    Text(
                                        text = if (zh) "已核对 ${confirmed.size}/${rows.size}；仅本次会话保存确认状态。HOTP 不自动递增。"
                                        else "Verified ${confirmed.size}/${rows.size} this session. HOTP counter stays unchanged.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                MorphingShapeContainer(
                                    restingShape = MaterialShapes.Circle,
                                    activeShape = MaterialShapes.Sunny,
                                    active = currentConfirmed,
                                    containerColor = if (currentConfirmed) MaterialTheme.colorScheme.secondary
                                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                                    contentColor = if (currentConfirmed) MaterialTheme.colorScheme.onSecondary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    size = 34.dp
                                ) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
