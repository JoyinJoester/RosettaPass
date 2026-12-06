// Ported from Monica Android (GPL-3.0-or-later); see third_party/monica-theme.
package takagi.ru.rosettapass.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/** Keeps unsaved appearance changes inside the editor's composition, including its dialogs. */
@Composable
internal fun PalettePreviewTheme(
    colors: ColorScheme,
    animate: Boolean,
    content: @Composable () -> Unit,
) {
    MaterialTheme(colorScheme = animatedPalette(colors, animate), content = content)
}
