package takagi.ru.rosettapass.ui.screens

import android.app.KeyguardManager
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.RosettaPassApp
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.state.ShareExportCache
import takagi.ru.rosettapass.ui.components.ChoiceMenu

@Composable
fun WorkflowSettingsSection() {
    val context = LocalContext.current
    val activity = androidx.activity.compose.LocalActivity.current
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    val settings = (context.applicationContext as RosettaPassApp).workflow
    val config by settings.state.collectAsState()
    var message by remember { mutableStateOf<String?>(null) }
    val toggleLock = {
        if(!config.lockOnBackground && !context.getSystemService(KeyguardManager::class.java).isDeviceSecure)
            message = if(zh) "请先设置 Android 锁屏密码。" else "Set an Android screen lock first."
        else settings.update(config.copy(lockOnBackground = !config.lockOnBackground))
    }
    SettingsSection(if(zh) "迁移与隐私" else "Migration and privacy") {
        SettingsItem(Icons.Rounded.Settings, if(zh) "后台锁定" else "Lock on background",
            if(zh) "返回应用时使用设备锁屏密码解锁" else "Unlock with your device credential on return", onClick = toggleLock,
            trailingContent = { Switch(config.lockOnBackground, { toggleLock() }) }, sectionShape = settingsSectionItemShape(0, 2))
        SettingsItem(Icons.Rounded.Settings, if(zh) "立即清理分享文件" else "Clear shared files now",
            if(zh) "撤销新读取；已被接收方保存的副本不受影响" else "Revoke new reads; copies already saved by recipients are unaffected", onClick = {
                ShareExportCache(context.cacheDir).clear()
                message = if(zh) "分享文件已清理" else "Shared files cleared"
            }, sectionShape = settingsSectionItemShape(1, 2))
        Column(Modifier.padding(12.dp)) {
            val prefs = context.getSharedPreferences("workflow", 0)
            val tags = listOf("", "zh-CN", "en")
            val labels = listOf(if(zh) "跟随系统" else "System", "简体中文", "English")
            val chosen = prefs.getString("language", "").orEmpty()
            ChoiceMenu(if(zh) "应用语言" else "App language", labels[tags.indexOf(chosen).coerceAtLeast(0)], labels) {
                prefs.edit().putString("language", tags[labels.indexOf(it)]).apply()
                activity?.recreate()
            }

            val timeoutValues = listOf(0, 1, 5, 15)
            val timeoutLabels = timeoutValues.map { if(it == 0) { if(zh) "关闭" else "Off" } else "$it min" }
            ChoiceMenu(if(zh) "返回时清理过期任务" else "Clear stale task on return", timeoutLabels[timeoutValues.indexOf(config.clearAfterMinutes)], timeoutLabels) {
                settings.update(config.copy(clearAfterMinutes = timeoutValues[timeoutLabels.indexOf(it)]))
            }
            Text(if(zh) "按离开应用的时间计算；文件选择器和正在执行的操作不会被中断。" else "Based on time away; file pickers and running operations are not interrupted.", style = MaterialTheme.typography.bodySmall)
            ChoiceMenu(if(zh) "分享文件有效期" else "Share file lifetime", "${config.shareMinutes} min", listOf("5 min", "15 min", "60 min")) {
                settings.update(config.copy(shareMinutes = it.substringBefore(' ').toInt()))
            }
            val formats = FormatId.entries.filter { it.canExport && it != FormatId.CXF_SYSTEM }
            ChoiceMenu(if(zh) "默认目标格式" else "Default destination", config.defaultTarget.displayName(zh), formats.map { it.displayName(zh) }) { label ->
                settings.update(config.copy(defaultTarget = formats.first { it.displayName(zh) == label }))
            }
            Text(if(zh) "选择 KeePass、Monica 加密备份或 Bitwarden 加密 JSON 可默认使用加密输出；主密码始终需要重新输入。" else "Choose KeePass, Monica encrypted backup or Bitwarden encrypted JSON for encrypted output by default. Master passwords are never remembered.", style = MaterialTheme.typography.bodySmall)
        }
    }
    message?.let { AlertDialog(onDismissRequest = { message = null }, text = { Text(it) }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } }) }
}
