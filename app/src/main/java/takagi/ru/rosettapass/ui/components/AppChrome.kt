package takagi.ru.rosettapass.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.ui.icons.rounded.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RosettaTopBar(onOpenSettings: () -> Unit) {
    TopAppBar(title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(shape = RoundedCornerShape(11.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.SwapHoriz, null, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
        }
    }, actions = {
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Rounded.Palette,
                stringResource(R.string.settings_title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(4.dp))
    }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RosettaNavigation(selectedTab: Int, onSelectTab: (Int) -> Unit) {
    val itemColors = ShortNavigationBarItemDefaults.colors(
        selectedTextColorTopIconPosition = MaterialTheme.colorScheme.onSurface,
        selectedTextColorStartIconPosition = MaterialTheme.colorScheme.onSurface,
    )
    ShortNavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        ShortNavigationBarItem(colors = itemColors, selected = selectedTab == 0, onClick = { onSelectTab(0) },
            icon = { Icon(Icons.Rounded.SwapHoriz, null) }, label = { Text(stringResource(R.string.nav_convert)) })
        ShortNavigationBarItem(colors = itemColors, selected = selectedTab == 1, onClick = { onSelectTab(1) },
            icon = { Icon(Icons.Rounded.GridView, null) }, label = { Text(stringResource(R.string.nav_formats)) })
        ShortNavigationBarItem(colors = itemColors, selected = selectedTab == 2, onClick = { onSelectTab(2) },
            icon = { Icon(Icons.Rounded.Tune, null) }, label = { Text(stringResource(R.string.nav_settings)) })
    }
}
