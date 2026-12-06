package takagi.ru.rosettapass

import org.junit.Assert.*
import org.junit.Test
import takagi.ru.rosettapass.state.*

class AppearanceThemeTest {
    @Test fun modeRespectsExplicitChoiceAndSystemChanges() {
        for (system in listOf(false, true)) {
            assertFalse(ThemeMode.LIGHT.isDark(system))
            assertTrue(ThemeMode.DARK.isDark(system))
            assertEquals(system, ThemeMode.SYSTEM.isDark(system))
        }
    }
    @Test fun paletteTuningRoundTripsAndRejectsCorruptPreferences() {
        val tuning = PaletteTuning(PaletteStyle.VIVID, 65, true, 0xffed9529.toInt())
        assertEquals(tuning, PaletteTuning.decode(tuning.encode()))
        assertEquals(PaletteTuning.Default, PaletteTuning.decode("broken"))
        assertEquals(100, PaletteTuning.decode("{\"contrast\":999}").contrast)
    }
}
