package takagi.ru.rosettapass.ui.components

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import takagi.ru.rosettapass.state.ConverterUiState
import takagi.ru.rosettapass.state.OperationPhase

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OperationProgressDialog(ui: ConverterUiState, onCancel: () -> Unit) {
    if (!ui.isBusy) return
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var elapsed by remember { mutableLongStateOf(0) }
    LaunchedEffect(Unit) {
        val start = SystemClock.elapsedRealtime()
        while (true) {
            elapsed = (SystemClock.elapsedRealtime() - start) / 1000
            delay(1000)
        }
    }
    val title = if (ui.isCancelling) {
        if (zh) "正在取消" else "Cancelling"
    } else when (ui.busyPhase) {
        OperationPhase.READING -> if (zh) "正在读取文件" else "Reading file"
        OperationPhase.DETECTING -> if (zh) "正在识别格式" else "Detecting format"
        OperationPhase.IMPORTING -> if (zh) "正在解析凭证" else "Reading credentials"
        OperationPhase.DECRYPTING -> if (zh) "正在解密备份" else "Decrypting backup"
        OperationPhase.CHECKING -> if (zh) "正在检查重复记录" else "Checking duplicates"
        OperationPhase.EXPORTING -> if (zh) "正在转换文件" else "Converting file"
        OperationPhase.VERIFYING -> if (zh) "正在校验导出文件" else "Verifying export"
        OperationPhase.SAVING -> if (zh) "正在保存文件" else "Saving file"
        OperationPhase.QR -> if (zh) "正在识别二维码" else "Reading QR codes"
        else -> if (zh) "正在处理" else "Processing"
    }
    AlertDialog(
        onDismissRequest = { if (ui.canCancel && !ui.isCancelling) onCancel() },
        shape = RoundedCornerShape(32.dp),
        icon = {
            // Signature Material 3 Expressive morphing-polygon loader
            ContainedLoadingIndicator()
        },
        title = {
            AnimatedContent(
                targetState = title,
                transitionSpec = {
                    (slideInVertically { it / 2 } + fadeIn()) togetherWith
                        (slideOutVertically { -it / 2 } + fadeOut())
                },
                label = "operationPhaseTitle"
            ) { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center
                )
            }
        },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .testTag("operation_progress"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = if (zh) "已用 $elapsed 秒" else "Elapsed: $elapsed s",
                    style = MaterialTheme.typography.labelMediumEmphasized.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.primary
                )
                if (ui.isCancelling) {
                    Text(
                        text = if (zh) "正在等待当前读写或解密步骤结束，结果不会加入暂存。"
                        else "Waiting for the current read or cryptographic step to finish. Its result will be discarded.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                } else if (ui.canCancel) {
                    Text(
                        text = if (zh) "取消会保留已有暂存数据。" else "Cancelling keeps your staged data.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        },
        confirmButton = {
            if (ui.canCancel) {
                TextButton(
                    onClick = onCancel,
                    enabled = !ui.isCancelling,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.testTag("cancel_operation")
                ) {
                    Text(if (zh) "取消操作" else "Cancel operation")
                }
            }
        }
    )
}
