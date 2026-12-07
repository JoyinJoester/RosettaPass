package takagi.ru.rosettapass.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.ui.icons.rounded.GridView
import takagi.ru.rosettapass.ui.icons.rounded.Palette
import takagi.ru.rosettapass.ui.icons.rounded.SwapHoriz
import takagi.ru.rosettapass.ui.icons.rounded.Tune

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RosettaTopBar(
    stagedCount: Int = 0,
    isDirty: Boolean = false,
    onOpenSettings: () -> Unit
) {
    val isZh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    val hasStaged = stagedCount > 0

    TopAppBar(
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Brand emblem morphs from Cookie9Sided (idle) to SoftBurst (active session in RAM)
                MorphingShapeContainer(
                    restingShape = MaterialShapes.Cookie9Sided,
                    activeShape = MaterialShapes.SoftBurst,
                    active = hasStaged,
                    containerColor = when {
                        hasStaged && isDirty -> MaterialTheme.colorScheme.tertiaryContainer
                        hasStaged -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = when {
                        hasStaged && isDirty -> MaterialTheme.colorScheme.onTertiaryContainer
                        hasStaged -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.onPrimaryContainer
                    },
                    size = 38.dp,
                    activeRotationDegrees = 36f
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                AnimatedVisibility(
                    visible = hasStaged,
                    enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) +
                        scaleIn(MaterialTheme.motionScheme.fastSpatialSpec(), initialScale = 0.7f) +
                        expandHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()),
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                        scaleOut(MaterialTheme.motionScheme.fastSpatialSpec(), targetScale = 0.7f) +
                        shrinkHorizontally(MaterialTheme.motionScheme.fastSpatialSpec())
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isDirty) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = if (isDirty) MaterialTheme.colorScheme.onTertiaryContainer
                        else MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (isZh) "暂存" else "RAM",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false
                            )
                            AnimatedContent(
                                targetState = stagedCount,
                                transitionSpec = {
                                    (slideInVertically { -it } + fadeIn()) togetherWith
                                        (slideOutVertically { it } + fadeOut())
                                },
                                label = "stagedCountCounter"
                            ) { count ->
                                Text(
                                    text = "$count",
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        },
        actions = {
            FilledTonalIconButton(
                onClick = onOpenSettings,
                shapes = IconButtonDefaults.shapes()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Palette,
                    contentDescription = stringResource(R.string.settings_title)
                )
            }
            Spacer(Modifier.width(8.dp))
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RosettaNavigation(
    selectedTab: Int,
    stagedCount: Int = 0,
    onSelectTab: (Int) -> Unit
) {
    val itemColors = ShortNavigationBarItemDefaults.colors(
        selectedIndicatorColor = MaterialTheme.colorScheme.secondaryContainer,
        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedTextColorTopIconPosition = MaterialTheme.colorScheme.onSurface,
        selectedTextColorStartIconPosition = MaterialTheme.colorScheme.onSurface,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
    ShortNavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        val navItems = listOf(
            Triple(0, Icons.Rounded.SwapHoriz, R.string.nav_convert),
            Triple(1, Icons.Rounded.Build, R.string.nav_tools),
            Triple(2, Icons.Rounded.GridView, R.string.nav_formats),
            Triple(3, Icons.Rounded.Tune, R.string.nav_settings)
        )
        navItems.forEach { (index, icon, labelRes) ->
            val selected = selectedTab == index
            val iconScale by animateFloatAsState(
                targetValue = if (selected) 1.08f else 1f,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "navIconScale_$index"
            )
            ShortNavigationBarItem(
                colors = itemColors,
                selected = selected,
                onClick = { onSelectTab(index) },
                icon = {
                    val iconModifier = Modifier.graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
                    if (index == 0 && stagedCount > 0 && !selected) {
                        BadgedBox(badge = { Badge() }) {
                            Icon(icon, contentDescription = null, modifier = iconModifier)
                        }
                    } else {
                        Icon(icon, contentDescription = null, modifier = iconModifier)
                    }
                },
                label = {
                    Text(
                        text = stringResource(labelRes),
                        style = if (selected) MaterialTheme.typography.labelMediumEmphasized
                        else MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }
}
