package io.loadify.core.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Layout and shape tokens, measured from the design at 390 dp width. */
object LoadifyDimens {
    val ScreenPadding = 20.dp
    val TopPadding = 12.dp
    val HeaderHeight = 48.dp
    val TabBarHeight = 76.dp
    val Hairline = 1.dp
    val MinTouch = 48.dp
    val PrimaryButtonHeight = 64.dp
    val GhostButtonHeight = 48.dp
    val FieldMinHeight = 60.dp
    val ThumbList = 64.dp
    val IconSmall = 18.dp
    val Icon = 22.dp
    val IconTab = 24.dp
    val ProgressHeight = 12.dp
    val RadioSize = 26.dp
    val RadioDot = 16.dp
    val ToggleWidth = 56.dp
    val ToggleHeight = 32.dp
    val ToggleKnob = 22.dp
    val Mark = 26.dp
    val BigProgressHeight = 20.dp
}

object LoadifyShapes {
    val Card = RoundedCornerShape(22.dp)
    val Field = RoundedCornerShape(16.dp)
    val Button = RoundedCornerShape(50)
    val Thumbnail = RoundedCornerShape(14.dp)
    val ListThumb = RoundedCornerShape(12.dp)
    val Paste = RoundedCornerShape(50)
    val Chip = RoundedCornerShape(50)
    val Toggle = RoundedCornerShape(50)
    val Badge = RoundedCornerShape(8.dp)
    val DurationBadge = RoundedCornerShape(6.dp)
    val Progress = RoundedCornerShape(50)
    val Mark = RoundedCornerShape(8.dp)
    val Row = RoundedCornerShape(18.dp)
    val Sheet = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
}
