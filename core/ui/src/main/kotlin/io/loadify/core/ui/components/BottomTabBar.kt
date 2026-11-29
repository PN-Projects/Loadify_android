package io.loadify.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme

private val PILL_WIDTH = 64.dp
private val PILL_HEIGHT = 36.dp

/**
 * Four labelled tabs: 76 dp, top hairline, 24 dp icon over a 14 sp label. Every tab is full
 * contrast; the selected one sits on an OnSurface pill with a bold label. The Downloads tab shows
 * an Accent dot while jobs run.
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
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    Box(
                        Modifier
                            .size(PILL_WIDTH, PILL_HEIGHT)
                            .background(
                                if (selected) LoadifyColors.OnSurface else LoadifyColors.Ink,
                                LoadifyShapes.Chip,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        LoadifyIconView(
                            tab.icon,
                            contentDescription = null,
                            size = LoadifyDimens.IconTab,
                            tint = if (selected) LoadifyColors.Ink else LoadifyColors.OnSurface,
                        )
                        if (tab.showDot) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = (-12).dp, y = 4.dp)
                                    .size(12.dp)
                                    .background(LoadifyColors.Accent, CircleShape)
                                    .border(2.dp, LoadifyColors.Ink, CircleShape),
                            )
                        }
                    }
                    Text(
                        tab.label,
                        style = LoadifyTheme.type.tab.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        ),
                        color = LoadifyColors.OnSurface,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
