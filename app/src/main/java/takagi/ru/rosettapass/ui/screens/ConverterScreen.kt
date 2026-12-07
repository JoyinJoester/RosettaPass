package takagi.ru.rosettapass.ui.screens

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.codec.FormatRegistry
import takagi.ru.rosettapass.codec.csv.BrowserCsvAdapter
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.state.ConverterUiState
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.ui.components.ConversionReview
import takagi.ru.rosettapass.ui.components.ExpressiveHeroBackdropShape
import takagi.ru.rosettapass.ui.components.ExpressiveShapeIcon
import takagi.ru.rosettapass.ui.components.ExpressiveSurface
import takagi.ru.rosettapass.ui.components.FormatPickerSheet
import takagi.ru.rosettapass.ui.components.ImportQueueCard
import takagi.ru.rosettapass.ui.components.InspectSummaryCard
import takagi.ru.rosettapass.ui.components.MigrationWizard
import takagi.ru.rosettapass.ui.components.MorphingShapeContainer
import takagi.ru.rosettapass.ui.components.NoticePanel
import takagi.ru.rosettapass.ui.components.OtpWorkspace
import takagi.ru.rosettapass.ui.components.SectionLabel
import takagi.ru.rosettapass.ui.components.ToolRow
import takagi.ru.rosettapass.ui.components.TranslationBridgeCard
import takagi.ru.rosettapass.ui.components.activePolygon
import takagi.ru.rosettapass.ui.components.groupedItemShape
import takagi.ru.rosettapass.ui.components.icon
import takagi.ru.rosettapass.ui.components.restingPolygon
import takagi.ru.rosettapass.ui.icons.rounded.Description
import takagi.ru.rosettapass.ui.icons.rounded.FolderOpen
import takagi.ru.rosettapass.ui.icons.rounded.QrCode2
import takagi.ru.rosettapass.ui.icons.rounded.SaveAlt
import takagi.ru.rosettapass.ui.icons.rounded.Shield
import takagi.ru.rosettapass.ui.icons.rounded.SwapHoriz
import takagi.ru.rosettapass.ui.icons.rounded.TableChart
import takagi.ru.rosettapass.ui.icons.rounded.Tune
import takagi.ru.rosettapass.ui.icons.rounded.Verified

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConverterScreen(
    staging: StagingRepository.StagingState,
    ui: ConverterUiState,
    onImportCxf: (Boolean) -> Unit,
    onPickFile: (Boolean) -> Unit,
    onSelectImportOverride: (FormatId?) -> Unit,
    onSelectTargetFormat: (FormatId) -> Unit,
    onOpenInspector: () -> Unit,
    onExportFile: () -> Unit,
    onShareFile: () -> Unit,
    onRefreshCxf: () -> Unit,
    onWipeAll: () -> Unit,
    modifier: Modifier = Modifier,
    onRetryQueued: (String) -> Unit = {},
    onResumeQueue: () -> Unit = {},
    onCustomCsv: () -> Unit = {},
    onExportReport: (Boolean) -> Unit = {},
    onSaveDownloads: () -> Unit = {},
    onImportQr: () -> Unit = {},
    onExportBarHeight: (Int) -> Unit = {}
) {
    val isZh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    val hasData = staging.items.isNotEmpty()
    var showWizard by rememberSaveable { mutableStateOf(false) }
    var showOtpWorkspace by remember { mutableStateOf(false) }
    var showBrowserFormats by rememberSaveable { mutableStateOf(false) }
    var showConversionReview by rememberSaveable { mutableStateOf(false) }
    var showImportFormatPicker by rememberSaveable { mutableStateOf(false) }
    val selected = staging.selectedItems
    val forecast = remember(selected, ui.targetFormat, isZh) {
        FormatRegistry.forecastCompatibility(selected, ui.targetFormat, isZh)
    }

    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val scaleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
            AnimatedContent(
                targetState = hasData,
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    if (targetState) {
                        (slideInVertically(spatialSpec) { it / 12 } +
                            scaleIn(scaleSpec, initialScale = 0.96f) +
                            fadeIn(effectsSpec)) togetherWith
                            (slideOutVertically(spatialSpec) { -it / 14 } + fadeOut(effectsSpec))
                    } else {
                        (slideInVertically(spatialSpec) { -it / 12 } +
                            scaleIn(scaleSpec, initialScale = 0.96f) +
                            fadeIn(effectsSpec)) togetherWith
                            (slideOutVertically(spatialSpec) { it / 14 } + fadeOut(effectsSpec))
                    }
                },
                label = "workbenchModeTransition"
            ) { loaded ->
                if (!loaded) {
                    // --- EMPTY TRANSLATOR STAGE ---
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp)
                            .padding(top = 6.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        if (ui.importQueue.isNotEmpty()) {
                            ImportQueueCard(
                                queue = ui.importQueue,
                                queuePaused = ui.queuePaused,
                                isBusy = ui.isBusy,
                                isZh = isZh,
                                onRetryQueued = onRetryQueued,
                                onResumeQueue = onResumeQueue
                            )
                        }

                        // Sculptural Material 3 Expressive Hero Card
                        RosettaHeroStage(
                            isBusy = ui.isBusy,
                            isZh = isZh,
                            selectedOverride = ui.selectedImportOverride,
                            onPickFile = { onPickFile(false) },
                            onOpenFormatPicker = { showImportFormatPicker = true }
                        )

                        // Expressive 2x2 Shape-Coded Quick-Import Bento Grid
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionLabel(stringResource(R.string.quick_import))
                            ExpressiveQuickImportGrid(
                                isBusy = ui.isBusy,
                                isZh = isZh,
                                onPickShortcut = { format ->
                                    if (format == FormatId.CHROME_CSV) {
                                        showBrowserFormats = true
                                    } else {
                                        onSelectImportOverride(if (format == FormatId.MONICA_ZIP) null else format)
                                        onPickFile(false)
                                    }
                                }
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                            SectionLabel(if (isZh) "更多方式" else "More")
                            Spacer(Modifier.height(2.dp))
                            ToolRow(
                                title = stringResource(R.string.qr_import),
                                subtitle = "",
                                icon = Icons.Rounded.QrCode2,
                                polygon = MaterialShapes.Sunny,
                                activePolygon = MaterialShapes.Flower,
                                onClick = onImportQr,
                                enabled = !ui.isBusy,
                                index = 0,
                                count = 4
                            )
                            ToolRow(
                                title = if (isZh) "自定义 CSV 映射导入" else "Import with CSV mapping",
                                subtitle = "",
                                icon = Icons.Rounded.TableChart,
                                polygon = MaterialShapes.Slanted,
                                activePolygon = MaterialShapes.Oval,
                                onClick = onCustomCsv,
                                enabled = !ui.isBusy,
                                index = 1,
                                count = 4
                            )
                            ToolRow(
                                title = stringResource(R.string.action_cxf_import),
                                subtitle = "",
                                icon = Icons.Rounded.SwapHoriz,
                                polygon = MaterialShapes.Clover4Leaf,
                                activePolygon = MaterialShapes.Cookie6Sided,
                                onClick = { onImportCxf(false) },
                                enabled = !ui.isBusy,
                                index = 2,
                                count = 4
                            )
                            ToolRow(
                                title = if (isZh) "迁移向导" else "Migration guide",
                                subtitle = "",
                                icon = Icons.Rounded.Info,
                                polygon = MaterialShapes.Clover8Leaf,
                                activePolygon = MaterialShapes.SoftBurst,
                                onClick = { showWizard = true },
                                enabled = !ui.isBusy,
                                index = 3,
                                count = 4
                            )
                        }

                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                            )
                            Text(
                                text = if (isZh) "完全离线 · 凭证仅暂存内存" else "Offline · RAM-only staging",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                            )
                        }
                    }
                } else {
                    // --- ACTIVE TRANSLATION STUDIO ---
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp)
                            .padding(top = 8.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (ui.importQueue.isNotEmpty()) {
                            ImportQueueCard(
                                queue = ui.importQueue,
                                queuePaused = ui.queuePaused,
                                isBusy = ui.isBusy,
                                isZh = isZh,
                                onRetryQueued = onRetryQueued,
                                onResumeQueue = onResumeQueue
                            )
                        }

                        // Sculptural Source -> Target Translation Bridge
                        TranslationBridgeCard(
                            sources = staging.sources,
                            selectedTarget = ui.targetFormat,
                            isDirty = staging.dirty,
                            isBusy = ui.isBusy,
                            isZh = isZh,
                            onAppendCxf = { onImportCxf(true) },
                            onAppendFile = { onPickFile(true) },
                            onWipeAll = onWipeAll,
                            onSelectTarget = onSelectTargetFormat,
                            onAppendQr = onImportQr,
                            onAppendCsv = onCustomCsv
                        )

                        // Selection & Vault Breakdown with LinearWavyProgressIndicator
                        InspectSummaryCard(staging, onOpenInspector)

                        AnimatedVisibility(
                            visible = selected.any { it.totp != null },
                            enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                                fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                            exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) +
                                fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
                        ) {
                            ToolRow(
                                title = if (isZh) "验证器迁移与核验" else "Authenticator migration and verification",
                                subtitle = "",
                                icon = Icons.Rounded.QrCode2,
                                polygon = MaterialShapes.Sunny,
                                activePolygon = MaterialShapes.Cookie12Sided,
                                onClick = { showOtpWorkspace = true },
                                enabled = !ui.isBusy,
                                badge = "${selected.count { it.totp != null }}"
                            )
                        }

                        if (forecast.warnings.isNotEmpty()) {
                            NoticePanel(
                                title = stringResource(R.string.compat_warnings_title),
                                messages = forecast.warnings
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                            ToolRow(
                                title = if (isZh) "逐项转换检查" else "Review each converted field",
                                subtitle = "",
                                icon = Icons.Rounded.Verified,
                                polygon = MaterialShapes.Cookie12Sided,
                                activePolygon = MaterialShapes.SoftBurst,
                                onClick = { showConversionReview = true },
                                enabled = !ui.isBusy && selected.isNotEmpty(),
                                index = 0,
                                count = 3
                            )
                            ToolRow(
                                title = if (isZh) "迁移向导" else "Migration guide",
                                subtitle = "",
                                icon = Icons.Rounded.Info,
                                polygon = MaterialShapes.Clover8Leaf,
                                activePolygon = MaterialShapes.SoftBurst,
                                onClick = { showWizard = true },
                                enabled = !ui.isBusy,
                                index = 1,
                                count = 3
                            )
                            ReportExportRow(
                                enabled = !ui.isBusy,
                                isZh = isZh,
                                onExportReport = onExportReport,
                                shape = groupedItemShape(2, 3)
                            )
                        }

                        if (ui.targetFormat == FormatId.CXF_SYSTEM) {
                            CxfReadyCard(
                                registered = ui.cxfRegistered,
                                selectedCount = selected.size,
                                error = ui.cxfStatusError,
                                isBusy = ui.isBusy,
                                isZh = isZh,
                                onRefresh = onRefreshCxf
                            )
                        }

                        ui.lastExportResult?.let { result ->
                            ExportResultCard(result = result, isZh = isZh)
                        }
                    }
                }
            }

            AnimatedVisibility(visible = ui.isBusy) {
                LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }

            AnimatedVisibility(
                visible = hasData && ui.targetFormat != FormatId.CXF_SYSTEM,
                modifier = Modifier.onSizeChanged { onExportBarHeight(it.height) },
                enter = slideInVertically(spatialSpec) { it } + fadeIn(effectsSpec),
                exit = slideOutVertically(spatialSpec) { it } + fadeOut(effectsSpec)
            ) {
                ExpressiveExportBar(
                    exportableCount = forecast.exportableCount,
                    targetFormat = ui.targetFormat,
                    isBusy = ui.isBusy,
                    isZh = isZh,
                    onExportFile = onExportFile,
                    onShareFile = onShareFile,
                    onSaveDownloads = onSaveDownloads
                )
            }
        }
    }

    if (showImportFormatPicker) {
        FormatPickerSheet(
            selected = ui.selectedImportOverride,
            isZh = isZh,
            importing = true,
            onSelect = { onSelectImportOverride(it); showImportFormatPicker = false },
            onDismiss = { showImportFormatPicker = false }
        )
    }
    if (showWizard) {
        MigrationWizard(
            items = staging.items,
            choose = { source, target ->
                onSelectImportOverride(source)
                onSelectTargetFormat(target)
                if (!hasData) onPickFile(false)
            },
            close = { showWizard = false }
        )
    }
    if (showOtpWorkspace) {
        OtpWorkspace(selected, { showOtpWorkspace = false })
    }
    if (showBrowserFormats) {
        FormatPickerSheet(
            selected = ui.selectedImportOverride,
            isZh = isZh,
            importing = true,
            onSelect = { format ->
                onSelectImportOverride(format)
                showBrowserFormats = false
                onPickFile(false)
            },
            onDismiss = { showBrowserFormats = false },
            allowedFormats = BrowserCsvAdapter.formats
        )
    }
    if (showConversionReview) {
        ConversionReview(selected, ui.targetFormat, { showConversionReview = false })
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RosettaHeroStage(
    isBusy: Boolean,
    isZh: Boolean,
    selectedOverride: FormatId?,
    onPickFile: () -> Unit,
    onOpenFormatPicker: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
        ) {
            // Living morphing polygon watermark in top-end corner
            Box(
                modifier = Modifier
                    .size(156.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 36.dp, y = (-32).dp)
            ) {
                ExpressiveHeroBackdropShape(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                    from = MaterialShapes.Cookie12Sided,
                    to = MaterialShapes.SoftBurst
                )
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Text(
                    text = stringResource(R.string.home_title),
                    style = MaterialTheme.typography.headlineLargeEmphasized
                )

                Button(
                    onClick = onPickFile,
                    enabled = !isBusy,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.action_pick_file),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    onClick = onOpenFormatPicker,
                    enabled = !isBusy,
                    shape = CircleShape,
                    color = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.import_format),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = selectedOverride?.shortBadge ?: stringResource(R.string.auto_detect_format),
                            style = MaterialTheme.typography.labelLargeEmphasized.copy(
                                fontFamily = if (selectedOverride != null) FontFamily.Monospace else FontFamily.SansSerif
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Rounded.ArrowDropDown,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                        )
                    }
                }
            }
        }
    }
}

private data class QuickVaultSpec(
    val format: FormatId,
    val title: String,
    val subtitle: String,
    val restingShape: RoundedPolygon,
    val activeShape: RoundedPolygon,
    val containerColor: Color,
    val contentColor: Color,
    val badgeBg: Color,
    val badgeFg: Color
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressiveQuickImportGrid(
    isBusy: Boolean,
    isZh: Boolean,
    onPickShortcut: (FormatId) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val items = listOf(
        QuickVaultSpec(
            format = FormatId.MONICA_ZIP,
            title = "Monica",
            subtitle = "",
            restingShape = MaterialShapes.Cookie9Sided,
            activeShape = MaterialShapes.SoftBurst,
            containerColor = cs.surfaceContainerLow,
            contentColor = cs.onSurface,
            badgeBg = cs.secondaryContainer,
            badgeFg = cs.onSecondaryContainer
        ),
        QuickVaultSpec(
            format = FormatId.KEEPASS_KDBX,
            title = "KeePass",
            subtitle = "",
            restingShape = MaterialShapes.Clover4Leaf,
            activeShape = MaterialShapes.Cookie6Sided,
            containerColor = cs.surfaceContainerLow,
            contentColor = cs.onSurface,
            badgeBg = cs.tertiaryContainer,
            badgeFg = cs.onTertiaryContainer
        ),
        QuickVaultSpec(
            format = FormatId.BITWARDEN_JSON,
            title = "Bitwarden",
            subtitle = "",
            restingShape = MaterialShapes.Gem,
            activeShape = MaterialShapes.Circle,
            containerColor = cs.surfaceContainerLow,
            contentColor = cs.onSurface,
            badgeBg = cs.primaryContainer,
            badgeFg = cs.onPrimaryContainer
        ),
        QuickVaultSpec(
            format = FormatId.CHROME_CSV,
            title = if (isZh) "浏览器密码" else "Browser passwords",
            subtitle = "",
            restingShape = MaterialShapes.Sunny,
            activeShape = MaterialShapes.Flower,
            containerColor = cs.surfaceContainerLow,
            contentColor = cs.onSurface,
            badgeBg = cs.secondaryContainer,
            badgeFg = cs.onSecondaryContainer
        )
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(2).forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { spec ->
                    ExpressiveSurface(
                        onClick = { onPickShortcut(spec.format) },
                        enabled = !isBusy,
                        restingRadius = 26.dp,
                        pressedRadius = 15.dp,
                        containerColor = spec.containerColor,
                        pressedContainerColor = cs.surfaceContainerHigh,
                        contentColor = spec.contentColor,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) { pressed ->
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ExpressiveShapeIcon(
                                icon = spec.format.icon(),
                                restingShape = spec.restingShape,
                                activeShape = spec.activeShape,
                                active = pressed,
                                containerColor = spec.badgeBg,
                                contentColor = spec.badgeFg,
                                size = 40.dp
                            )
                            Text(
                                text = spec.title,
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun ReportExportRow(
    enabled: Boolean,
    isZh: Boolean,
    onExportReport: (Boolean) -> Unit,
    shape: RoundedCornerShape
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalButton(
                    onClick = { onExportReport(false) },
                    enabled = enabled,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (isZh) "导出匿名报告" else "Export anonymous report",
                        style = MaterialTheme.typography.labelMediumEmphasized
                    )
                }
                OutlinedButton(
                    onClick = { onExportReport(true) },
                    enabled = enabled,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (isZh) "报告包含标题" else "Report with titles",
                        style = MaterialTheme.typography.labelMediumEmphasized
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CxfReadyCard(
    registered: Boolean,
    selectedCount: Int,
    error: String?,
    isBusy: Boolean,
    isZh: Boolean,
    onRefresh: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MorphingShapeContainer(
                    restingShape = MaterialShapes.Cookie6Sided,
                    activeShape = MaterialShapes.SoftBurst,
                    active = registered,
                    containerColor = if (registered) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = if (registered) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onTertiaryContainer,
                    size = 42.dp
                ) {
                    Icon(
                        if (registered) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(if (registered) R.string.action_cxf_ready_title else R.string.cxf_not_ready),
                        style = MaterialTheme.typography.titleMediumEmphasized
                    )
                    Text(
                        text = if (isZh) "系统传输协议 · 实验性" else "System exchange · Experimental",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Text(
                text = stringResource(R.string.action_cxf_ready_desc, selectedCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            error?.let {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
            FilledTonalButton(
                onClick = onRefresh,
                enabled = !isBusy,
                shapes = ButtonDefaults.shapes()
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_cxf_reregister))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExportResultCard(
    result: takagi.ru.rosettapass.state.ExportResultBanner,
    isZh: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.secondaryContainer
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ExpressiveShapeIcon(
                    icon = if (result.shared) Icons.Rounded.Share else Icons.Rounded.Check,
                    restingShape = MaterialShapes.Sunny,
                    activeShape = MaterialShapes.SoftBurst,
                    active = true,
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                    size = 44.dp
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (result.shared) {
                            if (isZh) "已发起分享" else "Share started"
                        } else {
                            stringResource(R.string.export_success_title)
                        },
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = if (result.shared) {
                            if (isZh) "已生成 ${result.count} 条记录；请在接收应用中确认。"
                            else "Generated ${result.count} records; confirm receipt in the destination app."
                        } else {
                            stringResource(R.string.export_success_message, result.count, result.format.displayName(isZh))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                    )
                }
            }
        }
        if (result.warnings.isNotEmpty()) {
            NoticePanel(stringResource(R.string.export_notes), result.warnings)
        }
    }
}

/**
 * Compact, high-craft Material 3 Expressive Export Bar featuring a real [SplitButtonLayout]
 * (morphing leading save button + checkable rotating-chevron trailing menu for Downloads/Share)
 * paired with a 1-tap morphing Share icon button. Keeps vertical height sleek even at 1.5x font scale!
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressiveExportBar(
    exportableCount: Int,
    targetFormat: FormatId,
    isBusy: Boolean,
    isZh: Boolean,
    onExportFile: () -> Unit,
    onShareFile: () -> Unit,
    onSaveDownloads: () -> Unit
) {
    val canExport = !isBusy && exportableCount > 0
    var menuExpanded by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "splitChevronRotation"
    )
    val moreOptionsDesc = if (isZh) "更多导出方式" else "More export options"

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.compat_will_export, exportableCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (targetFormat.requiresPasswordOnExport) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = targetFormat.shortBadge,
                        style = MaterialTheme.typography.labelMediumEmphasized.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    SplitButtonLayout(
                        modifier = Modifier.fillMaxWidth(),
                        leadingButton = {
                            SplitButtonDefaults.LeadingButton(
                                onClick = onExportFile,
                                enabled = canExport,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SaveAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize)
                                )
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                Text(
                                    text = stringResource(R.string.action_export_file),
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        trailingButton = {
                            SplitButtonDefaults.TrailingButton(
                                checked = menuExpanded,
                                onCheckedChange = { menuExpanded = it },
                                enabled = canExport,
                                modifier = Modifier
                                    .heightIn(min = 52.dp)
                                    .semantics { contentDescription = moreOptionsDesc }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(SplitButtonDefaults.TrailingIconSize)
                                        .graphicsLayer { rotationZ = chevronRotation }
                                )
                            }
                        }
                    )

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        if (Build.VERSION.SDK_INT >= 29) {
                            DropdownMenuItem(
                                text = { Text(if (isZh) "保存到下载目录" else "Save to Downloads") },
                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, null, Modifier.size(20.dp)) },
                                onClick = { menuExpanded = false; onSaveDownloads() }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_share_file)) },
                            leadingIcon = { Icon(Icons.Rounded.Share, null, Modifier.size(20.dp)) },
                            onClick = { menuExpanded = false; onShareFile() }
                        )
                    }
                }

                FilledTonalIconButton(
                    onClick = onShareFile,
                    enabled = canExport,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.action_share_file)
                    )
                }
            }
        }
    }
}
