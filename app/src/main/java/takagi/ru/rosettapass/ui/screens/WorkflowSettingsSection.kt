package takagi.ru.rosettapass.ui.screens

import android.app.KeyguardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.RosettaPassApp
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.state.ShareExportCache
import takagi.ru.rosettapass.ui.components.FormatPickerSheet
import takagi.ru.rosettapass.ui.icons.rounded.DeleteSweep
import takagi.ru.rosettapass.ui.icons.rounded.Public
import takagi.ru.rosettapass.ui.icons.rounded.SaveAlt
import takagi.ru.rosettapass.ui.icons.rounded.Security
import takagi.ru.rosettapass.ui.icons.rounded.Timer
import takagi.ru.rosettapass.ui.icons.rounded.VisibilityOff

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
            sectionShape = settingsSectionItemShape(0, 2),
            polygon = MaterialShapes.Cookie4Sided
        )
        SettingsItem(
            icon = Icons.Rounded.Public,
            title = if (zh) "应用语言" else "App language",
            subtitle = currentLanguageLabel,
            onClick = { showLanguageDialog = true },
            sectionShape = settingsSectionItemShape(1, 2),
            polygon = MaterialShapes.Oval
        )
    }

    // Section 2: Privacy & session security
    SettingsSection(if (zh) "隐私与会话安全" else "Privacy and security") {
        SettingsItem(
            icon = Icons.Rounded.VisibilityOff,
            title = if (zh) "防截屏保护" else "Screenshot protection",
            subtitle = if (zh) (if (config.screenshotProtection) "已开启" else "已关闭，允许截屏与录屏")
            else (if (config.screenshotProtection) "On" else "Off · screenshots allowed"),
            onClick = { settings.update(config.copy(screenshotProtection = !config.screenshotProtection)) },
            trailingContent = {
                Switch(
                    checked = config.screenshotProtection,
                    onCheckedChange = { settings.update(config.copy(screenshotProtection = it)) }
                )
            },
            sectionShape = settingsSectionItemShape(0, 5),
            polygon = MaterialShapes.PuffyDiamond,
            active = config.screenshotProtection
        )
        SettingsItem(
            icon = Icons.Rounded.Security,
            title = if (zh) "后台锁定" else "Lock on background",
            subtitle = if (zh) "返回时需设备锁屏验证" else "Require screen lock on return",
            onClick = toggleLock,
            trailingContent = { Switch(checked = config.lockOnBackground, onCheckedChange = { toggleLock() }) },
            sectionShape = settingsSectionItemShape(1, 5),
            polygon = MaterialShapes.Gem,
            active = config.lockOnBackground
        )
        SettingsItem(
            icon = Icons.Rounded.Timer,
            title = if (zh) "返回时清理过期任务" else "Clear stale task on return",
            subtitle = currentTimeoutLabel,
            onClick = { showTimeoutDialog = true },
            sectionShape = settingsSectionItemShape(2, 5),
            polygon = MaterialShapes.Cookie6Sided
        )
        SettingsItem(
            icon = Icons.Rounded.Share,
            title = if (zh) "分享文件有效期" else "Share file lifetime",
            subtitle = "${config.shareMinutes} min",
            onClick = { showShareDialog = true },
            sectionShape = settingsSectionItemShape(3, 5),
            polygon = MaterialShapes.Arch
        )
        SettingsItem(
            icon = Icons.Rounded.DeleteSweep,
            title = if (zh) "立即清理分享文件" else "Clear shared files now",
            subtitle = if (zh) "撤销尚未读取的临时文件" else "Revoke unread temp files",
            iconTint = MaterialTheme.colorScheme.error,
            onClick = {
                ShareExportCache(context.cacheDir).clear()
                message = if (zh) "分享文件已清理" else "Shared files cleared"
            },
            sectionShape = settingsSectionItemShape(4, 5),
            polygon = MaterialShapes.Slanted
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
            shape = RoundedCornerShape(32.dp),
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } }
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
        shape = RoundedCornerShape(32.dp),
        title = { Text(title, style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!description.isNullOrBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(
                    Modifier.selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                ) {
                    options.forEachIndexed { index, label ->
                        val isSelected = index == selectedIndex
                        SegmentedListItem(
                            selected = isSelected,
                            onClick = { onSelect(index) },
                            shapes = ListItemDefaults.segmentedShapes(index = index, count = options.size),
                            colors = ListItemDefaults.segmentedColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            leadingContent = { RadioButton(selected = isSelected, onClick = null) },
                            content = { Text(label, style = MaterialTheme.typography.bodyLarge) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(if (zh) "关闭" else "Close") }
        }
    )
}
