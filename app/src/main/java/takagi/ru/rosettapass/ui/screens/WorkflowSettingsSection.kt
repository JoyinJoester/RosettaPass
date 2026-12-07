package takagi.ru.rosettapass.ui.screens

import android.app.KeyguardManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.RosettaPassApp
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.state.ShareExportCache
import takagi.ru.rosettapass.ui.components.FormatPickerSheet
import takagi.ru.rosettapass.ui.icons.rounded.*

@Composable
fun WorkflowSettingsSection() {
    val context = LocalContext.current
    val activity = androidx.activity.compose.LocalActivity.current
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    val settings = (context.applicationContext as RosettaPassApp).workflow
    val config by settings.state.collectAsState()
    var message by remember { mutableStateOf<String?>(null) }

    var showLanguageDialog by remember { mutableStateOf(false) }
    var showTimeoutDialog by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var showDefaultTargetPicker by remember { mutableStateOf(false) }

    val prefs = remember(context) { context.getSharedPreferences("workflow", 0) }
    val languageTags = listOf("", "zh-CN", "en")
    val languageLabels = listOf(if (zh) "跟随系统" else "System", "简体中文", "English")
    val currentLanguageTag = prefs.getString("language", "").orEmpty()
    val currentLanguageLabel = languageLabels[languageTags.indexOf(currentLanguageTag).coerceAtLeast(0)]

    val timeoutValues = listOf(0, 1, 5, 15)
    val timeoutLabels = timeoutValues.map { if (it == 0) (if (zh) "关闭" else "Off") else "$it min" }
    val currentTimeoutLabel = timeoutLabels[timeoutValues.indexOf(config.clearAfterMinutes).coerceAtLeast(0)]

    val shareValues = listOf(5, 15, 60)
    val shareLabels = shareValues.map { "$it min" }

    val toggleLock = {
        if (!config.lockOnBackground && !context.getSystemService(KeyguardManager::class.java).isDeviceSecure) {
            message = if (zh) "请先设置 Android 锁屏密码。" else "Set an Android screen lock first."
        } else {
            settings.update(config.copy(lockOnBackground = !config.lockOnBackground))
        }
    }

    // Section 1: Migration workflow preferences
    SettingsSection(if (zh) "迁移工作流" else "Migration workflow") {
        SettingsItem(
            icon = Icons.Rounded.SaveAlt,
            title = if (zh) "默认目标格式" else "Default destination",
            subtitle = config.defaultTarget.displayName(zh),
            onClick = { showDefaultTargetPicker = true },
            sectionShape = settingsSectionItemShape(0, 2)
        )
        SettingsItem(
            icon = Icons.Rounded.Public,
            title = if (zh) "应用语言" else "App language",
            subtitle = currentLanguageLabel,
            onClick = { showLanguageDialog = true },
            sectionShape = settingsSectionItemShape(1, 2)
        )
    }

    // Section 2: Privacy & session security
    SettingsSection(if (zh) "隐私与会话安全" else "Privacy and security") {
        SettingsItem(
            icon = Icons.Rounded.Security,
            title = if (zh) "后台锁定" else "Lock on background",
            subtitle = if (zh) "返回应用时使用设备锁屏密码解锁" else "Unlock with your device credential on return",
            onClick = toggleLock,
            trailingContent = { Switch(checked = config.lockOnBackground, onCheckedChange = { toggleLock() }) },
            sectionShape = settingsSectionItemShape(0, 4)
        )
        SettingsItem(
            icon = Icons.Rounded.Timer,
            title = if (zh) "返回时清理过期任务" else "Clear stale task on return",
            subtitle = currentTimeoutLabel,
            onClick = { showTimeoutDialog = true },
            sectionShape = settingsSectionItemShape(1, 4)
        )
        SettingsItem(
            icon = Icons.Rounded.Share,
            title = if (zh) "分享文件有效期" else "Share file lifetime",
            subtitle = "${config.shareMinutes} min",
            onClick = { showShareDialog = true },
            sectionShape = settingsSectionItemShape(2, 4)
        )
        SettingsItem(
            icon = Icons.Rounded.DeleteSweep,
            title = if (zh) "立即清理分享文件" else "Clear shared files now",
            subtitle = if (zh) "撤销新读取；已被接收方保存的副本不受影响" else "Revoke new reads; copies already saved by recipients are unaffected",
            iconTint = MaterialTheme.colorScheme.error,
            onClick = {
                ShareExportCache(context.cacheDir).clear()
                message = if (zh) "分享文件已清理" else "Shared files cleared"
            },
            sectionShape = settingsSectionItemShape(3, 4)
        )
    }

    if (showDefaultTargetPicker) {
        val exportFormats = remember { FormatId.entries.filter { it.canExport && it != FormatId.CXF_SYSTEM }.toSet() }
        FormatPickerSheet(
            selected = config.defaultTarget,
            isZh = zh,
            importing = false,
            allowedFormats = exportFormats,
            onSelect = { picked ->
                picked?.let { settings.update(config.copy(defaultTarget = it)) }
                showDefaultTargetPicker = false
            },
            onDismiss = { showDefaultTargetPicker = false }
        )
    }

    if (showLanguageDialog) {
        OptionPickerDialog(
            title = if (zh) "应用语言" else "App language",
            options = languageLabels,
            selectedIndex = languageTags.indexOf(currentLanguageTag).coerceAtLeast(0),
            onSelect = { index ->
                showLanguageDialog = false
                prefs.edit().putString("language", languageTags[index]).apply()
                activity?.recreate()
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showTimeoutDialog) {
        OptionPickerDialog(
            title = if (zh) "返回时清理过期任务" else "Clear stale task on return",
            description = if (zh) "按离开应用的时间计算；文件选择器和正在执行的操作不会被中断。"
            else "Based on time away; file pickers and running operations are not interrupted.",
            options = timeoutLabels,
            selectedIndex = timeoutValues.indexOf(config.clearAfterMinutes).coerceAtLeast(0),
            onSelect = { index ->
                showTimeoutDialog = false
                settings.update(config.copy(clearAfterMinutes = timeoutValues[index]))
            },
            onDismiss = { showTimeoutDialog = false }
        )
    }

    if (showShareDialog) {
        OptionPickerDialog(
            title = if (zh) "分享文件有效期" else "Share file lifetime",
            description = if (zh) "超过有效期后分享临时文件会自动失效；清空内存可立即撤销。"
            else "Shared temp files expire after this duration; wiping RAM revokes access immediately.",
            options = shareLabels,
            selectedIndex = shareValues.indexOf(config.shareMinutes).coerceAtLeast(0),
            onSelect = { index ->
                showShareDialog = false
                settings.update(config.copy(shareMinutes = shareValues[index]))
            },
            onDismiss = { showShareDialog = false }
        )
    }

    message?.let {
        AlertDialog(
            onDismissRequest = { message = null },
            shape = RoundedCornerShape(24.dp),
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } }
        )
    }
}

@Composable
private fun OptionPickerDialog(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    description: String? = null
) {
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!description.isNullOrBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(Modifier.selectableGroup()) {
                    options.forEachIndexed { index, label ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .selectable(
                                    selected = index == selectedIndex,
                                    role = Role.RadioButton,
                                    onClick = { onSelect(index) }
                                )
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RadioButton(selected = index == selectedIndex, onClick = null)
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(if (zh) "关闭" else "Close") }
        }
    )
}
