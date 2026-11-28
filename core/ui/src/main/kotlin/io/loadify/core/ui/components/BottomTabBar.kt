package io.loadify.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyTheme

/**
 * Four-tab bar: 68 dp, top hairline, 22 dp icon over an 11 sp label. Selected:
 * Magenta icon + OnSurface label; others Muted. The Active tab shows a small Magenta dot while
 * jobs run (dot only, no numbers).
 */
@Composable
fun BottomTabBar(tabs: List<TabItem>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(LoadifyColors.Ink).navigationBarsPadding()) {
        Hairline()
        Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = LoadifyDimens.TabBarHeight).selectableGroup()) {
            tabs.forEachIndexed { i, tab ->
                val selected = i == selectedIndex
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = LoadifyDimens.TabBarHeight)
                        .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(i) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
                ) {
                    Box {
                        LoadifyIconView(
                            tab.icon,
                            contentDescription = null,
                            size = LoadifyDimens.IconTab,
                            tint = if (selected) LoadifyColors.Magenta else LoadifyColors.Muted,
                        )
                        if (tab.showDot) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 3.dp, y = (-1).dp)
                                    .size(6.dp)
                                    .background(LoadifyColors.Magenta, CircleShape),
                            )
                        }
                    }
                    Text(
                        tab.label,
                        style = LoadifyTheme.type.tab,
                        color = if (selected) LoadifyColors.OnSurface else LoadifyColors.Muted,
                    )
                }
            }
        }
    }
}
