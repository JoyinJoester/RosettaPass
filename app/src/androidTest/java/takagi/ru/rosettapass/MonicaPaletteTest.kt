package takagi.ru.rosettapass
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.state.*
import takagi.ru.rosettapass.ui.theme.*

class MonicaPaletteTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun everyPresetKeepsReadableTextAndBlackOledAtContrastExtremes() {
        for (preset in AppPalette.entries) for (mode in 0..2) {
            val base = basePalette(ctx, mode != 0, mode == 2, preset, 0xff254c81, 0xff876721, 0xff4c915a, 0xff818491, 0xff777781)
            assertSame(base, tunePalette(base, PaletteTuning.Default))
            for (level in listOf(-100,100)) {
                val tuned = tunePalette(base, PaletteTuning(PaletteStyle.VIVID, level, true, 0xffed9529.toInt()))
                for (fill in listOf(tuned.surface, tuned.surfaceContainerLow, tuned.surfaceContainerHighest)) {
                    for (ink in listOf(tuned.onSurface,tuned.onSurfaceVariant)) {
                        assertTrue("$preset/$mode/$level", ColorUtils.calculateContrast(ink.toArgb(), fill.toArgb()) >= 4.48)
                    }
                }
                assertTrue(ColorUtils.calculateContrast(tuned.onPrimary.toArgb(),tuned.primary.toArgb()) >= 4.48)
                if (mode == 2) {
                    assertEquals(Color.Black, tuned.background)
                    assertNotEquals(tuned.background, tuned.surfaceContainerLow)
                }
                assertEquals(base.error, tuned.error)
            }
        }
    }
}
