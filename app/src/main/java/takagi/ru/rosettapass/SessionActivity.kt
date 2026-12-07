package takagi.ru.rosettapass

import android.app.KeyguardManager
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.ui.icons.rounded.Security

object SessionGate {
    var locked by mutableStateOf(false)
    var leftAt: Long? = null
    var expired by mutableStateOf(false)
}

abstract class SessionActivity : FragmentActivity() {
    override fun attachBaseContext(base: android.content.Context) {
        val preference = base.getSharedPreferences("workflow", 0).getString("language", "").orEmpty()
        // We currently ship Simplified Chinese and English. Android treats Hans/Hant
        // separately; explicitly use our Chinese translation for other Chinese locales.
        val tag = preference.ifEmpty {
            if (base.resources.configuration.locales[0].language == "zh") "zh-CN" else ""
        }
        if(tag.isEmpty()) super.attachBaseContext(base) else {
            val config = android.content.res.Configuration(base.resources.configuration)
            config.setLocales(android.os.LocaleList.forLanguageTags(tag))
            super.attachBaseContext(base.createConfigurationContext(config))
        }
    }
    var externalPickerActive = false
    private var authenticating = false
    protected open val handingOff: Boolean get() = false
    protected abstract fun clearSession(): Boolean
    private val unlock = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        authenticating = false
        if(result.resultCode == RESULT_OK) SessionGate.locked = false
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        externalPickerActive = savedInstanceState?.getBoolean("external_picker") ?: false
        authenticating = savedInstanceState?.getBoolean("authenticating") ?: false
        if(savedInstanceState?.getBoolean("session_locked") == true) SessionGate.locked = true
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("external_picker", externalPickerActive)
        outState.putBoolean("session_locked", SessionGate.locked)
        outState.putBoolean("authenticating", authenticating)
        super.onSaveInstanceState(outState)
    }
    override fun onStop() {
        if(!isChangingConfigurations && !authenticating) {
            SessionGate.leftAt = SystemClock.elapsedRealtime()
            if(!handingOff && !externalPickerActive && (application as RosettaPassApp).workflow.state.value.lockOnBackground) SessionGate.locked = true
        }
        super.onStop()
    }
    override fun onResume() {
        super.onResume()
        val minutes = (application as RosettaPassApp).workflow.state.value.clearAfterMinutes
        val elapsed = SessionGate.leftAt?.let { SystemClock.elapsedRealtime() - it } ?: 0
        if(!authenticating && !handingOff && !externalPickerActive && minutes > 0 && elapsed >= minutes * 60_000L) SessionGate.expired = true
        SessionGate.leftAt = null
    }
    @Composable
    protected fun GuardSession(content: @Composable () -> Unit) {
        if(SessionGate.expired) {
            LaunchedEffect(Unit) {
                while(!clearSession()) kotlinx.coroutines.delay(250)
                SessionGate.expired = false
            }
            Surface(Modifier.fillMaxSize()) { Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            return
        }
        if(!SessionGate.locked) { content(); return }
        val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Security,
                                contentDescription = null,
                                modifier = Modifier.size(32.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Text(
                        text = if (zh) "任务已锁定" else "Session locked",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = if (zh) "已开启后台锁定，验证设备锁屏凭证后继续操作当前内存任务。"
                        else "Background lock is active. Verify your device credential to resume the in-memory session.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = {
                            val intent = getSystemService(KeyguardManager::class.java)
                                .createConfirmDeviceCredentialIntent(
                                    "RosettaPass",
                                    if (zh) "验证设备锁屏密码以继续" else "Authenticate to continue"
                                )
                            if (intent != null) {
                                authenticating = true
                                unlock.launch(intent)
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
                    ) {
                        Text(if (zh) "解锁" else "Unlock")
                    }
                    TextButton(onClick = { if (clearSession()) SessionGate.locked = false }) {
                        Text(if (zh) "清空任务并返回" else "Clear task and return")
                    }
                }
            }
        }
    }
}
