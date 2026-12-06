package takagi.ru.rosettapass

import androidx.activity.ComponentActivity
import android.content.Context
import android.annotation.SuppressLint
import android.content.res.Configuration
import java.util.Locale

/** Empty, non-exported debug host. Tests supply synthetic content; no staging data is read. */
class UiTestActivity : ComponentActivity() {
    // Only used by debug instrumentation, which installs an APK containing both locales.
    @SuppressLint("AppBundleLocaleChanges")
    override fun attachBaseContext(newBase: Context) {
        val config = Configuration(newBase.resources.configuration).apply { setLocale(Locale.SIMPLIFIED_CHINESE) }
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }
}
