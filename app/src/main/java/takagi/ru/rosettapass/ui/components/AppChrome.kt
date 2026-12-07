package takagi.ru.rosettapass.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.ui.icons.rounded.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RosettaTopBar(
    stagedCount: Int = 0,
    isDirty: Boolean = false,
    onOpenSettings: () -> Unit
) {
    val isZh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    TopAppBar(
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(11.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
                ) {
                    Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.app_name),
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (stagedCount > 0) {
                    Surface(
                        shape = CircleShape,
                        color = if (isDirty) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = if (isZh) "内存 $stagedCount" else "RAM $stagedCount",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (isDirty) MaterialTheme.colorScheme.onTertiaryContainer
                            else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            maxLines = 1
                        )
                    }
                }
            }
        },
        actions = {
            IconButton(onClick = onOpenSettings) {
                Icon(
                    Icons.Rounded.Palette,
                    contentDescription = stringResource(R.string.settings_title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(4.dp))
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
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
        selectedTextColorTopIconPosition = MaterialTheme.colorScheme.onSurface,
        selectedTextColorStartIconPosition = MaterialTheme.colorScheme.onSurface,
    )
    ShortNavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        ShortNavigationBarItem(
            colors = itemColors,
            selected = selectedTab == 0,
            onClick = { onSelectTab(0) },
            icon = {
                if (stagedCount > 0 && selectedTab != 0) {
                    BadgedBox(badge = { Badge() }) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null)
                    }
                } else {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null)
                }
            },
            label = { Text(stringResource(R.string.nav_convert)) }
        )
        ShortNavigationBarItem(
            colors = itemColors,
            selected = selectedTab == 1,
            onClick = { onSelectTab(1) },
            icon = { Icon(Icons.Rounded.GridView, contentDescription = null) },
            label = { Text(stringResource(R.string.nav_formats)) }
        )
        ShortNavigationBarItem(
            colors = itemColors,
            selected = selectedTab == 2,
            onClick = { onSelectTab(2) },
            icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
            label = { Text(stringResource(R.string.nav_settings)) }
        )
    }
}
