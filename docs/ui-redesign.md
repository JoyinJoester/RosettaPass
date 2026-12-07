# RosettaPass UI Redesign Notes

## Visual Direction
RosettaPass is redesigned as a calm, authoritative native Android **Precision Vault Workbench** built on Material 3 Expressive surface stepping (`background` -> `surfaceContainerLow` -> `surfaceContainer` -> `surfaceContainerHigh`), connected grouped list geometry (`20.dp` outer / `4.dp` inner corners), tabular monospace metadata (`MetaPill` for file extensions, counts, algorithms, and masked credential chips), and an explicit `01 -> 02 -> 03` conversion pipeline spine when records are staged in RAM.

All existing appearance capabilities (Monica palettes, Monet/Catppuccin/Custom seed colors, palette tuning, light/dark/AMOLED pure black, and in-app DPI scaling) continue to work through `MaterialTheme.colorScheme` tokens without hardcoded brand overrides.

## Key UX & Layout Changes

### 1. App Chrome (`AppChrome.kt`, `MainActivity.kt`)
- `RosettaTopBar` shows a subtle live RAM session pill (`RAM N` / `内存 N`, warning-tinted when unsaved) when credentials are staged.
- `RosettaNavigation` displays a Material 3 badge on the Convert tab whenever credentials remain staged in RAM while viewing Formats or Settings.
- Confirmation dialogs in `MainActivity.kt` (incoming file Add/Replace/Cancel, Wipe RAM, Pre-export Conversion Review) use consistent `28.dp` dialogs, clear destructive button styling for Wipe, and structured spacing.

### 2. Migration Workbench (`ConverterScreen.kt`, `PipelineCards.kt`, `WorkbenchPrimitives.kt`)
- **Empty State**: Removed the two stacked full-width outlined buttons above the primary CTA. Opens with an offline/RAM-only status pill, headline, and the primary 2-part **Import Deck** (`Open a backup` + attached `File format` override strip). Alternative methods (`Import authenticator QR codes`, `Import with CSV mapping`, `Receive from an app`) sit in a clean 3-row grouped card, followed by a balanced equal-height 2x2 shortcut grid (Monica, KeePass, Bitwarden, Browser passwords) and a quiet **Migration guide** card at the bottom.
- **File Queue (`ImportQueueCard`)**: Upgraded bare queue text lines into a structured card with completion ratio (`done/total`), color-coded status pills, inline failure detail messages, per-file retry, and a prominent `Resume queue` action.
- **Loaded State**: Organized into a clear three-step pipeline:
  - **01 Source (`LoadedSourceCard`)**: Source rows with format icon, filename, format name, prominent count badge, `FlowRow` accounting pills (highlighting `skipped`, `partial`, `incomplete`, `attachments`, and `history`), `Add / Merge` dropdown (File, QR, Custom CSV, CXF), and explicit `Wipe RAM` action.
  - **02 Inspect & Select (`InspectSummaryCard`)**: Unified card pairing `Inspect & Select`, live selection progress bar, item-type count pills, collapsible `Import notes`, and contextual `Authenticator migration and verification` row when TOTP records are present.
  - **03 Convert to**: Prominent target card displaying `.ext` and encryption lock badges, concise format note, animated expandable compatibility warnings (`NoticePanel`), grouped pre-export audit (`Review each converted field`) + report export (`Export anonymous report` / `Report with titles`) rows, experimental CXF status card, and distinct `Saved` vs `Share started` result banner.
- **Sticky Export Action Dock**: Elevated bottom dock with exportable count + target badge, primary `Convert & Save`, tonal `Share` icon button, and full-width tonal `Save to Downloads` button (API 29+).

### 3. Categorized Format Atlas & Picker (`FormatsGuideScreen.kt`, `FormatPickerSheet`, `FormatIcons.kt`)
- Grouped all formats into 4 clear categories (`Password managers`, `Browsers`, `Authenticators`, `System & exchange`) with consistent icons (including distinct icons for structured item types: Identity, Address, SSH key, Wi-Fi, License).
- Both `FormatsGuideScreen` and `FormatPickerSheet` support search + category filter chips, compact grouped rows with `.ext`, encryption lock indicator, and `Import` / `Export` capability pills.

### 4. Vault Inspector & Record Editor (`ItemPreviewSheet.kt`, `ItemEditor.kt`)
- **ItemInspectorSheet**: Replaced 3 stacked TextButton rows with a header Undo pill and a single horizontal action chip strip (`Select visible`, `Clear visible`, `Invert visible`, `Add tags`, `Move selected`).
- Integrated `Edit` cleanly inside each `InspectableVaultRow` alongside the Reveal/Hide secret button instead of rendering a separate floating `TextButton` below every card.
- Added tag (`#tag`), attachment count, history revision count, and favorite badges to record rows, plus existing-folder quick-pick suggestion chips in the batch Move dialog.
- **ItemEditor**: Organized into grouped section cards (Credentials, Organization & notes, Structured fields, Custom fields with per-field secret toggle & delete action, and Read-only Preserved Assets listing attachment names/sizes and history count) with a balanced sticky bottom bar.

### 5. Review, Wizard, CSV Mapping & OTP Flows (`MigrationReview.kt`, `MigrationWizard.kt`, `CsvMappingEditor.kt`, `OtpWorkspace.kt`, `OtpQrImportScreen.kt`)
- **ConversionReview**: Added a 3-tile summary strip (`Exact`, `Affected`, `Unreadable`), status-tinted record cards, and aligned field outcome rows with color-coded badges.
- **ImportMergeReview**: Added resolution progress bar, status pills, structured field-merge checkbox container, and clean key-value record comparison cards with per-card secret masking.
- **MigrationWizard**: Replaced flat dropdowns with a 3-step segmented indicator, searchable `FormatPickerSheet` selectors, structured export quick-guide, highlighted recommendation card, and a visual `Source -> Destination` transfer blueprint.
- **CsvMappingEditor**: Structured into Parse Settings card, mapped-column cards with monospaced masked sample strips, and a clean Mapping Templates card.
- **OtpWorkspace & OtpQrImportScreen**: Added a shielded QR placeholder stage, pure-white quiet-zone QR frame for reliable dark/OLED scanning, monospaced wide-tracked live OTP code with animated countdown bar, full-width verification toggle card, and grouped QR scan/image/link import deck.

### 6. Unified Preferences & Lock Screen (`WorkflowSettingsSection.kt`, `SettingsScreen.kt`, `SessionActivity.kt`, `OperationProgressDialog.kt`, `PasswordPromptDialog.kt`)
- Replaced the 4 raw `ChoiceMenu` buttons in `WorkflowSettingsSection` with grouped `SettingsSection` / `SettingsItem` rows matching the Appearance section: **Migration workflow** (`Default destination` using `FormatPickerSheet`, `App language` radio dialog) and **Privacy and security** (`Lock on background` switch, `Clear stale task on return` radio dialog, `Share file lifetime` radio dialog, `Clear shared files now`).
- Polished `SessionActivity` lock screen (`GuardSession`), `OperationProgressDialog`, `PasswordPromptDialog`, and `CredentialExportActivity` (`FlowRow` count badges).

## Changed Files
- `app/src/main/java/takagi/ru/rosettapass/ui/theme/Theme.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/components/WorkbenchPrimitives.kt` (new)
- `app/src/main/java/takagi/ru/rosettapass/ui/components/FormatIcons.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/components/AppChrome.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/components/PipelineCards.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/components/ItemPreviewSheet.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/components/ItemEditor.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/components/MigrationReview.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/components/MigrationWizard.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/components/CsvMappingEditor.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/components/OtpWorkspace.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/components/OperationProgressDialog.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/components/PasswordPromptDialog.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/screens/ConverterScreen.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/screens/FormatsGuideScreen.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/screens/OtpQrImportScreen.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/screens/WorkflowSettingsSection.kt`
- `app/src/main/java/takagi/ru/rosettapass/ui/screens/SettingsScreen.kt`
- `app/src/main/java/takagi/ru/rosettapass/MainActivity.kt`
- `app/src/main/java/takagi/ru/rosettapass/SessionActivity.kt`
- `app/src/main/java/takagi/ru/rosettapass/codec/cxf/CredentialExportActivity.kt`

## Automation / E2E Notes for Parent Agent
Most existing action labels, `contentDescription`s, and `testTag`s were kept compatible, with two notable updates in `WorkflowSettingsSection` and `ConverterScreen` loaded state:
1. **`WorkflowSettingsSection`**: `App language`, `Clear stale task on return`, `Share file lifetime`, and `Default destination` are now native `SettingsItem` rows (separate title & subtitle text nodes) instead of combined `"Label: Value"` buttons. `ReleaseWorkflowTest.workflowSettingsAndLanguageSurviveRestart` should locate/click the row title (e.g. `"应用语言|App language"`) and verify the subtitle text separately.
2. **Loaded state QR import**: In the loaded state on `ConverterScreen`, `Import authenticator QR codes` is now nested inside the `Add / Merge` dropdown menu rather than floating as a loose top-level `TextButton`. (On the empty screen it remains a top-level grouped row.)
3. **`ItemInspectorSheet`**: The `Clear visible` (`取消筛选结果`) chip replaces `Clear Selection` (`全不选`); verify `ReleaseWorkflowTest.selectionIncomingShareRotationAndWipe` if it matches `"全不选|Clear Selection"`.
