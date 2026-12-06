package takagi.ru.rosettapass.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.view.WindowCompat
import takagi.ru.rosettapass.RosettaPassApp
import takagi.ru.rosettapass.state.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val RosettaTypography = Typography(
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 30.sp, lineHeight = 38.sp, letterSpacing = (-0.8).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 26.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 23.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 21.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 17.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp)
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RosettaPassTheme(darkTheme: Boolean? = null,
    appearance: AppearanceConfig? = null,
    content: @Composable () -> Unit) {
    val context = LocalContext.current
    val saved by (context.applicationContext as RosettaPassApp).appearance.state.collectAsState()
    val settings = appearance ?: saved
    val dark = darkTheme ?: settings.mode.isDark(isSystemInDarkTheme())
    val configuration = LocalConfiguration.current
    val target = remember(settings, dark, configuration) {
        val base = basePalette(context, dark, settings.pureBlack, settings.palette,
            settings.customPrimaryColor, settings.customSecondaryColor, settings.customTertiaryColor,
            settings.customNeutralColor, settings.customNeutralVariantColor)
        tunePalette(base, settings.paletteAdjustments[settings.palette] ?: PaletteTuning.Default)
    }
    val colors = animatedPalette(target, true)
    val lightBars = colors.background.luminance() > 0.179f
    val view = LocalView.current
    SideEffect {
        var owner = view.context
        while (owner is android.content.ContextWrapper && owner !is android.app.Activity) owner = owner.baseContext
        (owner as? android.app.Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = lightBars
                isAppearanceLightNavigationBars = lightBars
            }
        }
    }
    MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.standard(), typography = RosettaTypography,
        shapes = Shapes(extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp))) {
        takagi.ru.rosettapass.ui.scale.ProvideMonicaInterfaceScale(settings.interfaceScalePercent,
            displayPercent = settings.interfaceScaleDisplayPercent, content = content)
    }
}
