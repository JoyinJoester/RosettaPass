# UI redesign — 2026-12-05

Reference: [ImageToolbox](https://github.com/T8RIN/ImageToolbox), inspected at
`91a4e7d` (master) through its published home screenshot and the `MainTopAppBar`,
`ScreenPreference` and preference-row components. This is an independent Compose
implementation using its calm surface hierarchy and compact tool-row approach;
no ImageToolbox source, assets, fonts or dependencies are bundled.

## Design

- Botanical fallback palette: background `#FAFBF6`, surface `#F0F3EA`, ink
  `#20261F`, primary `#486549`, selected surface `#DCEBD4`, notice `#F1E5CF`.
  Dark counterparts use `#11150F`, `#1B2118` and `#B0D39F`. System dynamic color
  and automatic light/dark mode remain available.
- Android system sans for titles and body; monospace remains reserved for
  credential values. Heading scale 30/23 sp, row titles 17 sp, descriptions
  12–14 sp. No font files added to the APK.
- A compact brand bar, connected import rows, four backup shortcuts and a
  quiet local-processing note replace the large gradient CXF card. File import
  is the primary action. Monica's shortcut uses content detection for ZIP,
  encrypted ZIP, JSON and CSV.
- After import, sources, selection and target are grouped vertically. Save and
  share stay at the bottom of the viewport. The source list still offers append
  by file/CXF and clearing. Import/export warnings can be expanded in full.
- Both format pickers are searchable bottom sheets. The format guide has text
  search, import/export filters and expandable capabilities. Layouts wrap type
  labels and constrain reading width on larger screens.
- The item inspector keeps selection, filtering and secret reveal; header
  actions and tags wrap more safely, reveal buttons have accessibility labels,
  and searches have explicit empty states.

## Verification

`ConverterUiTest` renders synthetic fixtures in a non-exported debug-only
`UiTestActivity`. It does not read `StagingRepository`, change the production
window protection, or put real credentials in screenshots. The host is absent
from release. Compose UI testing dependencies are Android-test-only.

Tests cover Monica import → deselect → disabled export → select a format by
search → export → real codec re-import, the CXF callback, guide filters and
details, and a 320 dp / 1.5 font-scale layout. Preview captures use a 400 dp wide
fixture and the fixed palette. The real app may use wallpaper-derived colors.

Commands:

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:testDebugUnitTest :app:lintDebug
adb -s <device> shell am instrument -w -r -e class takagi.ru.rosettapass.ConverterUiTest,takagi.ru.rosettapass.StartupTest takagi.ru.rosettapass.test/androidx.test.runner.AndroidJUnitRunner
```

Logs, screenshots and pre-edit UI snapshots: `build/ui-redesign/`.
Final results: debug and release builds pass; 16 application unit tests pass;
all four device tests (two UI flows and two startup checks) pass on the API 35
test environment. Lint reports 0 errors and 20 warnings. The signed release
test APK also passes cold launch. Its size is 6,125,942 bytes (5.84 MiB);
the unsigned release is 6,086,591 bytes (5.80 MiB).

The combined light/dark home preview is `build/ui-redesign/ui-preview.png`.
The existing conversion codecs and `HIDE_OVERLAY_WINDOWS` / `FLAG_SECURE`
production protections are preserved. MDBX remains deferred.
