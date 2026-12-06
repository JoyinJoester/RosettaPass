package takagi.ru.rosettapass.state

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode {
    SYSTEM, LIGHT, DARK;
    fun isDark(systemDark: Boolean) = when (this) { SYSTEM -> systemDark; LIGHT -> false; DARK -> true }
}

enum class AppPalette {
    DEFAULT,
    OCEAN_BLUE,      // 海洋蓝
    SUNSET_ORANGE,   // 日落橙
    FOREST_GREEN,    // 森林绿
    TECH_PURPLE,     // 科技紫
    BLACK_MAMBA,     // 黑曼巴
    GREY_STYLE,      // 小黑紫
    WATER_LILIES,    // 睡莲
    IMPRESSION_SUNRISE, // 印象·日出
    JAPANESE_BRIDGE, // 日本桥
    HAYSTACKS,       // 干草堆
    ROUEN_CATHEDRAL, // 鲁昂大教堂
    PARLIAMENT_FOG,  // 国会大厦
    CATPPUCCIN_LATTE,     // Catppuccin · Latte
    CATPPUCCIN_FRAPPE,    // Catppuccin · Frappé
    CATPPUCCIN_MACCHIATO, // Catppuccin · Macchiato
    CATPPUCCIN_MOCHA,     // Catppuccin · Mocha
    CUSTOM           // 自定义
}

data class AppearanceConfig(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val palette: AppPalette = AppPalette.DEFAULT,
    val pureBlack: Boolean = false,
    val paletteAdjustments: Map<AppPalette, PaletteTuning> = emptyMap(),
    val customPrimaryColor: Long = 0xFF6650A4,
    val customSecondaryColor: Long = 0xFF625B71,
    val customTertiaryColor: Long = 0xFF7D5260,
    val customNeutralColor: Long = 0xFF605D66,
    val customNeutralVariantColor: Long = 0xFF625B71,
    val interfaceScalePercent: Int = InterfaceScale.DEFAULT_PERCENT,
    val interfaceScaleDisplayPercent: Int? = null,
)

/** Only appearance preferences are persisted. Vault contents remain in the staging store. */
class AppearanceSettings(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow(read())
    val state = mutableState.asStateFlow()
    private val writes = Channel<SharedPreferences.Editor.() -> Unit>(Channel.UNLIMITED)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        scope.launch {
            for (edit in writes) {
                // Publish only after disk persistence, so an acknowledged selection survives
                // immediate process termination. The queue preserves rapid tap order.
                if (preferences.edit().apply(edit).commit()) mutableState.value = read()
            }
        }
    }

    private fun update(edit: SharedPreferences.Editor.() -> Unit) {
        writes.trySend {
            // Migrate the previous Rosetta preset/dynamic switch to Monica's DEFAULT entry.
            if (!preferences.contains("appearance_version")) {
                putString("palette", mutableState.value.palette.name)
                remove("dynamic_color")
            }
            putInt("appearance_version", 2)
            edit()
        }
    }

    private fun read(): AppearanceConfig {
        val legacyDynamic = !preferences.contains("appearance_version") && preferences.getBoolean("dynamic_color", false)
        return AppearanceConfig(
            mode = enumValue(preferences.getString("mode", null), ThemeMode.SYSTEM),
            palette = if (legacyDynamic) AppPalette.DEFAULT else enumValue(preferences.getString("palette", null), AppPalette.DEFAULT),
            pureBlack = preferences.getBoolean("pure_black", false),
            paletteAdjustments = AppPalette.entries.mapNotNull { palette ->
                preferences.getString("tuning_${palette.name}", null)?.let { palette to PaletteTuning.decode(it) }
            }.toMap(),
            customPrimaryColor = preferences.getLong("custom_primary", 0xFF6650A4),
            customSecondaryColor = preferences.getLong("custom_secondary", 0xFF625B71),
            customTertiaryColor = preferences.getLong("custom_tertiary", 0xFF7D5260),
            customNeutralColor = preferences.getLong("custom_neutral", 0xFF605D66),
            customNeutralVariantColor = preferences.getLong("custom_variant", 0xFF625B71),
            interfaceScalePercent = InterfaceScale.normalizePercent(preferences.getInt("scale_percent", InterfaceScale.DEFAULT_PERCENT)),
            interfaceScaleDisplayPercent = if (preferences.contains("scale_display_percent"))
                InterfaceScale.normalizeDisplayPercent(preferences.getInt("scale_display_percent", 100)) else null,
        )
    }

    fun setMode(mode: ThemeMode) = update { putString("mode", mode.name) }
    fun setPalette(palette: AppPalette) = update { putString("palette", palette.name) }
    fun setPureBlack(enabled: Boolean) = update { putBoolean("pure_black", enabled) }
    fun setPaletteTuning(palette: AppPalette, tuning: PaletteTuning) = update {
        putString("tuning_${palette.name}", tuning.encode())
    }
    fun setCustomColors(primary: Long, secondary: Long, tertiary: Long, neutral: Long, variant: Long) = update {
        putLong("custom_primary", primary).putLong("custom_secondary", secondary).putLong("custom_tertiary", tertiary)
            .putLong("custom_neutral", neutral).putLong("custom_variant", variant).putString("palette", AppPalette.CUSTOM.name)
    }
    fun setInterfaceScale(displayPercent: Int) = update {
        putInt("scale_display_percent", InterfaceScale.normalizeDisplayPercent(displayPercent))
    }
    fun reset() { writes.trySend { clear().putInt("appearance_version", 2) } }

    private inline fun <reified T : Enum<T>> enumValue(value: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == value } ?: fallback
}
