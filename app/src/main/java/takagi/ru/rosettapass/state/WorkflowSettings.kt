package takagi.ru.rosettapass.state

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import takagi.ru.rosettapass.model.FormatId

data class WorkflowConfig(
    val lockOnBackground: Boolean = false,
    val clearAfterMinutes: Int = 0,
    val shareMinutes: Int = 60,
    val defaultTarget: FormatId = FormatId.KEEPASS_KDBX,
    val screenshotProtection: Boolean = true
)

/** Preferences contain choices only. No credentials, URI, filenames or master passwords. */
class WorkflowSettings(context: Context) {
    private val preferences = context.getSharedPreferences("workflow", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(WorkflowConfig(
        preferences.getBoolean("background_lock", false),
        preferences.getInt("clear_minutes", 0).takeIf { it in setOf(0, 1, 5, 15) } ?: 0,
        preferences.getInt("share_minutes", 60).takeIf { it in setOf(5, 15, 60) } ?: 60,
        runCatching { FormatId.valueOf(preferences.getString("target", "KEEPASS_KDBX")!!) }.getOrDefault(FormatId.KEEPASS_KDBX),
        preferences.getBoolean("screenshot_protection", true)
    ))
    val state = _state.asStateFlow()
    fun update(value: WorkflowConfig) {
        require(value.defaultTarget.canExport && value.defaultTarget != FormatId.CXF_SYSTEM)
        require(value.clearAfterMinutes in setOf(0, 1, 5, 15) && value.shareMinutes in setOf(5, 15, 60))
        preferences.edit()
            .putBoolean("background_lock", value.lockOnBackground)
            .putInt("clear_minutes", value.clearAfterMinutes)
            .putInt("share_minutes", value.shareMinutes)
            .putString("target", value.defaultTarget.name)
            .putBoolean("screenshot_protection", value.screenshotProtection)
            .apply()
        _state.value = value
    }
    var interruptedTask: Boolean
        get() = preferences.getBoolean("task_active", false)
        set(value) { preferences.edit().putBoolean("task_active", value).apply() }
}
