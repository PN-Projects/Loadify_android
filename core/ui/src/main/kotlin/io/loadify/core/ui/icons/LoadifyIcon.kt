package io.loadify.core.ui.icons

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import io.loadify.core.ui.R
import io.loadify.core.ui.theme.LoadifyDimens

/**
 * The single outline icon set: 24 px grid, 1.75 stroke, round caps, generated from
 * `assets/icons` by `tools/svg2vector.py`. Screens use these names, never drawable ids.
 */
enum class LoadifyIcon(@DrawableRes val res: Int) {
    Alert(R.drawable.ic_alert),
    ArrowDownToLine(R.drawable.ic_arrow_down_to_line),
    ArrowRight(R.drawable.ic_arrow_right),
    Captions(R.drawable.ic_captions),
    Check(R.drawable.ic_check),
    ChevronLeft(R.drawable.ic_chevron_left),
    ChevronRight(R.drawable.ic_chevron_right),
    Circle(R.drawable.ic_circle),
    Clipboard(R.drawable.ic_clipboard),
    Copy(R.drawable.ic_copy),
    Download(R.drawable.ic_download),
    ExternalLink(R.drawable.ic_external_link),
    FileText(R.drawable.ic_file_text),
    Film(R.drawable.ic_film),
    Folder(R.drawable.ic_folder),
    Globe(R.drawable.ic_globe),
    HardDrive(R.drawable.ic_hard_drive),
    Help(R.drawable.ic_help),
    History(R.drawable.ic_history),
    Image(R.drawable.ic_image),
    Info(R.drawable.ic_info),
    Layers(R.drawable.ic_layers),
    Link(R.drawable.ic_link),
    List(R.drawable.ic_list),
    Loader(R.drawable.ic_loader),
    Monitor(R.drawable.ic_monitor),
    More(R.drawable.ic_more),
    Music(R.drawable.ic_music),
    Pause(R.drawable.ic_pause),
    Play(R.drawable.ic_play),
    Retry(R.drawable.ic_retry),
    Search(R.drawable.ic_search),
    Share(R.drawable.ic_share),
    Sliders(R.drawable.ic_sliders),
    Trash(R.drawable.ic_trash),
    Video(R.drawable.ic_video),
    Wifi(R.drawable.ic_wifi),
    X(R.drawable.ic_x),
    Zap(R.drawable.ic_zap),
}

/**
 * Draws [icon] tinted with [tint] (default: the current content colour). Decorative icons next to
 * text pass `contentDescription = null`; icon-only buttons must pass a label.
 */
@Composable
fun LoadifyIconView(
    icon: LoadifyIcon,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = LoadifyDimens.Icon,
    tint: Color = LocalContentColor.current,
) {
    Icon(
        painter = painterResource(icon.res),
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        tint = tint,
    )
}
