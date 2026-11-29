package io.loadify.core.ui.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.loadify.core.ui.components.BottomTabBar
import io.loadify.core.ui.components.ChipItem
import io.loadify.core.ui.components.DownloadCard
import io.loadify.core.ui.components.EmptyState
import io.loadify.core.ui.components.ErrorBanner
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.HairlineProgress
import io.loadify.core.ui.components.ListThumbnail
import io.loadify.core.ui.components.LoadifyCard
import io.loadify.core.ui.components.LoadifyField
import io.loadify.core.ui.components.LoadifyToggleRow
import io.loadify.core.ui.components.LoadifyWordmark
import io.loadify.core.ui.components.MediaRow
import io.loadify.core.ui.components.PasteButton
import io.loadify.core.ui.components.PrimaryButton
import io.loadify.core.ui.components.QualityRow
import io.loadify.core.ui.components.ScreenHeader
import io.loadify.core.ui.components.SecondaryButton
import io.loadify.core.ui.components.SectionLabel
import io.loadify.core.ui.components.SegmentedChips
import io.loadify.core.ui.components.SettingRow
import io.loadify.core.ui.components.Step
import io.loadify.core.ui.components.StepList
import io.loadify.core.ui.components.StepState
import io.loadify.core.ui.components.TabItem
import io.loadify.core.ui.components.Thumbnail
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.icons.LoadifyIllustration
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme

/**
 * Every component in every state on one scrollable page. Debug builds expose it from
 * the launcher; screenshot tests capture it to catch visual regressions.
 */
@Composable
fun ComponentGallery(modifier: Modifier = Modifier, animate: Boolean = true) {
    Column(
        modifier
            .background(LoadifyColors.Ink)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = LoadifyDimens.ScreenPadding, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LoadifyWordmark()
        Text("Paste a link.\nKeep what\nyou find.", style = LoadifyTheme.type.display, color = LoadifyColors.OnSurface)
        SecondaryButton("Use a different link", onClick = {})
        SecondaryButton("Stop and delete", onClick = {}, danger = true)
        ScreenHeader("Active") { Text("2 running", style = LoadifyTheme.type.caption, color = LoadifyColors.Muted) }

        SectionLabel("Buttons")
        PrimaryButton("Download · 1080p · 148 MB", onClick = {}, leadingIcon = LoadifyIcon.Download)
        PrimaryButton("Analyze", onClick = {}, enabled = false, trailingIcon = LoadifyIcon.ArrowRight)
        Row {
            GhostButton("Pause", onClick = {}, icon = LoadifyIcon.Pause)
            GhostButton("Cancel", onClick = {}, icon = LoadifyIcon.X)
            GhostButton("Retry", onClick = {}, icon = LoadifyIcon.Retry, accent = true)
            GhostButton(null, onClick = {
            }, icon = LoadifyIcon.More, contentDescription = "More", iconSize = LoadifyDimens.Icon)
        }

        SectionLabel("Field")
        LoadifyField(
            state = rememberTextFieldState(),
            label = "Media link",
            placeholder = "https://",
            leadingIcon = LoadifyIcon.Link,
            trailing = { PasteButton("Paste", "Paste link from clipboard", onClick = {}) },
        )
        LoadifyField(
            state = rememberTextFieldState("javascript:alert(1)"),
            label = "Media link",
            placeholder = "https://",
            leadingIcon = LoadifyIcon.Link,
            error = "That doesn't look like a web link.",
        )

        SectionLabel("Chips")
        var chip by remember { mutableIntStateOf(0) }
        SegmentedChips(
            listOf(
                ChipItem("Video", LoadifyIcon.Video),
                ChipItem("Audio", LoadifyIcon.Music),
                ChipItem("Subtitles", LoadifyIcon.Captions),
            ),
            chip,
            onSelect = { chip = it },
        )

        SectionLabel("Quality")
        var quality by remember { mutableIntStateOf(1) }
        listOf(
            Triple("2160p", "4K", "412 MB"),
            Triple("1080p", "FHD", "148 MB"),
            Triple("720p", "HD", "76 MB"),
        ).forEachIndexed {
                i,
                q,
            ->
            QualityRow(q.first, "MP4", q.third, selected = i == quality, onClick = { quality = i }, badge = q.second)
        }

        SectionLabel("Progress")
        HairlineProgress(0.62f)
        HairlineProgress(0.92f, color = LoadifyColors.OnSurface)
        HairlineProgress(null)
        StepList(
            listOf(
                Step("Page found", StepState.DONE),
                Step("Formats listed", StepState.DONE),
                Step("Fetching preview", StepState.ACTIVE),
                Step("Estimating sizes", StepState.PENDING),
            ),
            animate = animate,
        )

        SectionLabel("Cards")
        DownloadCard(
            title = "How a lens bends light",
            meta = "1080p MP4 · 148 MB",
            progress = 0.62f,
            speedLine = "62% · 8.4 MB/s",
            etaLine = "0:11 left",
        ) {
            GhostButton("Pause", onClick = {}, icon = LoadifyIcon.Pause)
            GhostButton("Cancel", onClick = {}, icon = LoadifyIcon.X)
        }
        DownloadCard(
            title = "Slow morning, field recordings",
            meta = "M4A · 61 MB",
            progress = 0.92f,
            postProcessing = true,
            statusLine = "Merging audio and video",
        )
        LoadifyCard { Text("Card content", style = LoadifyTheme.type.body) }
        Thumbnail(
            null,
            LoadifyIcon.Video,
            Modifier.fillMaxWidth().height(176.dp),
            shape = LoadifyShapes.Thumbnail,
            duration = "12:48",
            showPlay = true,
        )

        SectionLabel("Rows")
        var toggle by remember { mutableStateOf(true) }
        SettingRow(LoadifyIcon.Folder, "Save location", "Downloads/Loadify", onClick = {})
        LoadifyToggleRow(LoadifyIcon.Wifi, "Wi-Fi only", toggle, onCheckedChange = {
            toggle = it
        }, subtitle = "Pause on mobile data")
        LoadifyToggleRow(LoadifyIcon.Help, "Ask every time", false, onCheckedChange = {
        }, subtitle = "Pick a folder for each download")
        MediaRow("How a lens bends light", "1080p MP4 · 148 MB", thumbnail = {
            ListThumbnail(null, LoadifyIcon.Video)
        }) {
            GhostButton(null, onClick = {
            }, icon = LoadifyIcon.More, contentDescription = "More", iconSize = LoadifyDimens.Icon)
        }
        MediaRow(
            "Evening raga, full set",
            "Download stopped at 38%",
            thumbnail = {
                Thumbnail(
                    null,
                    LoadifyIcon.Alert,
                    Modifier.size(LoadifyDimens.ThumbList),
                    iconTint = LoadifyColors.Error,
                )
            },
        ) { GhostButton("Retry", onClick = {}, icon = LoadifyIcon.Retry, accent = true) }

        SectionLabel("Feedback")
        ErrorBanner(
            title = "Needs a login",
            message = "This needs a login. Loadify doesn't sign in to sites, so it can't download this one.",
            actionLabel = "Try again",
            onAction = {},
            copyLabel = "Copy details",
            onCopy = {},
        )
        EmptyState(LoadifyIllustration.EmptyActive, "Nothing downloading.", body = "Paste a link to begin.")

        SectionLabel("Icons")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LoadifyIcon.entries.forEach {
                LoadifyIconView(it, contentDescription = it.name, tint = LoadifyColors.Muted)
            }
        }
        Spacer(Modifier.height(8.dp))
        BottomTabBar(
            listOf(
                TabItem("Get", LoadifyIcon.Link),
                TabItem("Active", LoadifyIcon.ArrowDownToLine, showDot = true),
                TabItem("History", LoadifyIcon.History),
                TabItem("Settings", LoadifyIcon.Sliders),
            ),
            selectedIndex = 0,
            onSelect = {},
        )
    }
}

@Preview(widthDp = 390, heightDp = 3600, backgroundColor = 0xFF0D0D0C, showBackground = true)
@Composable
private fun ComponentGalleryPreview() {
    LoadifyTheme { ComponentGallery(Modifier.fillMaxWidth()) }
}
