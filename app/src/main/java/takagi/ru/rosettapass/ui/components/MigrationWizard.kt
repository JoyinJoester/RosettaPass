package takagi.ru.rosettapass.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import takagi.ru.rosettapass.model.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MigrationWizard(items: List<VaultItem>, choose: (FormatId?, FormatId) -> Unit, close: () -> Unit) {
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var step by remember { mutableIntStateOf(0) }
    var source by remember { mutableStateOf<FormatId?>(null) }
    var target by remember { mutableStateOf(FormatId.KEEPASS_KDBX) }
    val sources = FormatId.entries.filter { it.canImport && it != FormatId.CXF_SYSTEM }
    val targets = FormatId.entries.filter { it.canExport && it != FormatId.CXF_SYSTEM }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(Modifier.fillMaxSize(), topBar = { TopAppBar(title = { Text(if(zh) "迁移向导" else "Migration guide") }) },
            bottomBar = { Row(Modifier.navigationBarsPadding().padding(16.dp)) {
                TextButton(onClick = close) { Text(if(zh) "取消" else "Cancel") }
                TextButton(onClick = { step-- }, enabled = step > 0) { Text(if(zh) "上一步" else "Back") }
                Button(onClick = { if(step < 2) step++ else { choose(source, target); close() } }) { Text(if(zh) { if(step < 2) "下一步" else "应用方案" } else if(step < 2) "Next" else "Apply plan") }
            } }) { padding ->
            Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("${step + 1} / 3", style = MaterialTheme.typography.labelLarge)
                when(step) {
                    0 -> {
                        Text(if(zh) "从哪里迁出" else "Choose a source", style = MaterialTheme.typography.headlineSmall)
                        val auto = if(zh) "自动识别文件" else "Detect automatically"
                        ChoiceMenu(if(zh) "来源格式" else "Source format", source?.displayName(zh) ?: auto, listOf(auto) + sources.map { it.displayName(zh) }) { name -> source = sources.firstOrNull { it.displayName(zh) == name } }
                        Text(source?.notes(zh) ?: if(zh) "在原应用的备份或导出页面生成文件。浏览器请选择密码管理器中的导出密码；书签和完整浏览器备份不含可迁移的密码表。" else "Create a backup/export in the source app. In browsers, use Export passwords in the password manager.")
                        Text(if(zh) "Monica：设置 → 备份；KeePass：选择 KDBX 数据库；Bitwarden：工具 → 导出密码库，优先 JSON；1Password：桌面端导出 1PUX；验证器：使用原生备份或二维码导出。菜单名称可能随版本变化。" else "Monica: Settings → Backup. KeePass: select the KDBX database. Bitwarden: Tools → Export vault → JSON. 1Password: export 1PUX on desktop. Authenticators: native backup or QR export. Menu names vary by version.")
                    }
                    1 -> {
                        Text(if(zh) "选择接收格式" else "Choose a destination", style = MaterialTheme.typography.headlineSmall)
                        ChoiceMenu(if(zh) "目标格式" else "Destination", target.displayName(zh), targets.map { it.displayName(zh) }) { name -> target = targets.first { it.displayName(zh) == name } }
                        Text(target.notes(zh))
                        val suggestion = when {
                            items.any { it.attachments.isNotEmpty() || it.history.isNotEmpty() || it.tags.isNotEmpty() || it.structuredFields.isNotEmpty() } -> FormatId.KEEPASS_KDBX
                            items.isNotEmpty() && items.all { it.type == ItemType.TOTP } -> FormatId.TWO_FAS_ENCRYPTED
                            else -> FormatId.BITWARDEN_JSON_ENCRYPTED
                        }
                        Text(if(zh) "建议优先使用可加密且能保留更多字段的格式；最终以接收应用实际支持为准。" else "Prefer encrypted formats that preserve more fields; confirm support in the receiving app.")
                        OutlinedButton(onClick = { target = suggestion }) { Text((if(zh) "使用建议：" else "Use suggestion: ") + suggestion.displayName(zh)) }
                    }
                    else -> {
                        Text(if(zh) "检查并开始" else "Review and start", style = MaterialTheme.typography.headlineSmall)
                        Text("${source?.displayName(zh) ?: if(zh) "自动识别" else "Auto-detect"} → ${target.displayName(zh)}")
                        Text(if(zh) "导入 → 处理重复项 → 预览和编辑 → 导出前检查 → 保存或分享 → 在目标应用恢复并验证。应用方案后可以随时返回修改。" else "Import → resolve duplicates → inspect/edit → review conversion → save/share → restore and verify in the destination. You can revise this plan anytime.")
                        Text(if(zh) "请保留原备份，直到目标应用中账号、附件及验证码核验完成。系统直传和 Passkey 网站登录仍需分别实测。" else "Keep the source backup until you verify accounts, attachments and codes. System transfer and Passkey sign-in need separate end-to-end checks.")
                    }
                }
            }
        }
    }
}
