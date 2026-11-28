package io.loadify.core.ui.components

import androidx.compose.runtime.Immutable
import io.loadify.core.ui.icons.LoadifyIcon

/** One bottom-tab entry; [showDot] marks running work (Active tab). */
@Immutable
data class TabItem(val label: String, val icon: LoadifyIcon, val showDot: Boolean = false)
