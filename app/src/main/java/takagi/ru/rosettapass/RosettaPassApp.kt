package takagi.ru.rosettapass

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import takagi.ru.rosettapass.codec.cxf.CredentialExchangeRegistrar

class RosettaPassApp : Application() {
    val appearance by lazy { takagi.ru.rosettapass.state.AppearanceSettings(this) }
    val workflow by lazy { takagi.ru.rosettapass.state.WorkflowSettings(this) }
    var taskInterruptedOnLaunch = false
        private set
    fun consumeInterruptedTask(): Boolean = taskInterruptedOnLaunch.also { taskInterruptedOnLaunch = false }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        taskInterruptedOnLaunch = workflow.interruptedTask
        workflow.interruptedTask = false
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            takagi.ru.rosettapass.state.StagingRepository.state.collect { workflow.interruptedTask = it.items.isNotEmpty() }
        }
        // Register RosettaPass as an Android Credential Exchange export provider on launch
        appScope.launch {
            CredentialExchangeRegistrar.register(this@RosettaPassApp)
        }
        appScope.launch {
            while (true) {
                takagi.ru.rosettapass.state.ShareExportCache(cacheDir).prune()
                delay(15 * 60 * 1000L)
            }
        }
    }
}
