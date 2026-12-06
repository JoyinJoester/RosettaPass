package takagi.ru.rosettapass.ui.components

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import takagi.ru.rosettapass.state.ConverterUiState
import takagi.ru.rosettapass.state.OperationPhase

@Composable
fun OperationProgressDialog(ui: ConverterUiState, onCancel: () -> Unit) {
    if (!ui.isBusy) return
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var elapsed by remember { mutableLongStateOf(0) }
    LaunchedEffect(Unit) {
        val start = SystemClock.elapsedRealtime()
        while (true) { elapsed = (SystemClock.elapsedRealtime() - start) / 1000; delay(1000) }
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
    AlertDialog(onDismissRequest = { if (ui.canCancel && !ui.isCancelling) onCancel() },
        title = { Text(title) },
        text = {
            Column(Modifier.testTag("operation_progress"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(if (zh) "已用 $elapsed 秒" else "Elapsed: $elapsed s")
                if (ui.isCancelling) Text(if (zh) "正在等待当前读写或解密步骤结束，结果不会加入暂存。"
                    else "Waiting for the current read or cryptographic step to finish. Its result will be discarded.")
                else if (ui.canCancel) Text(if (zh) "取消会保留已有暂存数据。" else "Cancelling keeps your staged data.")
            }
        },
        confirmButton = {
            if (ui.canCancel) TextButton(onClick = onCancel, enabled = !ui.isCancelling,
                modifier = Modifier.testTag("cancel_operation")) { Text(if (zh) "取消操作" else "Cancel operation") }
        })
}
