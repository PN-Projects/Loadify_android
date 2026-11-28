package io.loadify.core.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Layout and shape tokens, measured from the design at 390 dp width. */
object LoadifyDimens {
    val ScreenPadding = 24.dp
    val TopPadding = 12.dp
    val HeaderHeight = 44.dp
    val TabBarHeight = 68.dp
    val Hairline = 1.dp
    val MinTouch = 48.dp
    val PrimaryButtonHeight = 52.dp
    val GhostButtonHeight = 44.dp
    val FieldMinHeight = 52.dp
    val ThumbList = 56.dp
    val IconSmall = 16.dp
    val Icon = 20.dp
    val IconTab = 22.dp
    val ProgressHeight = 3.dp
    val RadioSize = 18.dp
    val RadioDot = 8.dp
    val ToggleWidth = 44.dp
    val ToggleHeight = 26.dp
    val ToggleKnob = 20.dp
    val Mark = 26.dp
}

object LoadifyShapes {
    val Card = RoundedCornerShape(16.dp)
    val Field = RoundedCornerShape(16.dp)
    val Button = RoundedCornerShape(14.dp)
    val Thumbnail = RoundedCornerShape(14.dp)
    val ListThumb = RoundedCornerShape(10.dp)
    val Paste = RoundedCornerShape(10.dp)
    val Chip = RoundedCornerShape(18.dp)
    val Toggle = RoundedCornerShape(13.dp)
    val Badge = RoundedCornerShape(4.dp)
    val DurationBadge = RoundedCornerShape(6.dp)
    val Progress = RoundedCornerShape(2.dp)
    val Mark = RoundedCornerShape(8.dp)
    val Sheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
}
