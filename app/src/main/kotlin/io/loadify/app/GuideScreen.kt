package io.loadify.app

import android.speech.tts.TextToSpeech
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.ListThumbnail
import io.loadify.core.ui.components.LoadifyCard
import io.loadify.core.ui.components.MediaRow
import io.loadify.core.ui.components.PrimaryButton
import io.loadify.core.ui.components.QualityRow
import io.loadify.core.ui.components.SecondaryButton
import io.loadify.core.ui.components.Thumbnail
import io.loadify.core.ui.components.rememberReducedMotion
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme

private const val PULSE_MS = 700
private const val PRACTICE_TITLE = "How a lens bends light"

/** What one practice step says; the matching mock screen is drawn by [Stage]. */
private data class GuideStep(val title: String, val body: String)

private val STEPS = listOf(
    GuideStep("Find a video you like", "This is a pretend video app. Tap Share under the video."),
    GuideStep("Now tap Copy link", "Your phone remembers the video's address for you."),
    GuideStep("Open Loadify", "It already found your link. Tap Use this link."),
    GuideStep("Tap Download", "A good picture quality is already picked for you."),
    GuideStep("It's saved on your phone", "Find it under Saved. Tap Play to watch, even without internet."),
)

/**
 * Practice guide: a five-step rehearsal on pretend screens built from the real components. Each
 * step rings the one button to tap; nothing is downloaded. "Listen" reads the step aloud with the
 * phone's own text-to-speech.
 */
@Composable
fun GuideScreen(onClose: () -> Unit, modifier: Modifier = Modifier) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val speak = rememberSpeaker()
    val current = STEPS.getOrNull(step)
    Column(
        modifier
            .fillMaxSize()
            .background(LoadifyColors.Ink)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = LoadifyDimens.ScreenPadding)
            .padding(top = LoadifyDimens.TopPadding, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            GhostButton("Close", onClick = onClose, icon = LoadifyIcon.X)
            Text(
                if (current != null) "Step ${step + 1} of ${STEPS.size}" else "Finished",
                style = LoadifyTheme.type.bodyStrong,
                color = LoadifyColors.OnSurface,
            )
            GhostButton(
                "Listen",
                onClick = { current?.let { speak("${it.title}. ${it.body}") } },
                enabled = current != null,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            STEPS.indices.forEach { i ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(8.dp)
                        .background(
                            if (i <= step) LoadifyColors.OnSurface else LoadifyColors.SurfaceHigh,
                            LoadifyShapes.Progress,
                        ),
                )
            }
        }
        if (current == null) {
            Finished(onClose = onClose, onAgain = { step = 0 })
        } else {
            Text(
                current.title,
                style = LoadifyTheme.type.headline,
                color = LoadifyColors.OnSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().semantics { heading() },
            )
            Text(
                current.body,
                style = LoadifyTheme.type.button,
                color = LoadifyColors.OnSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Crossfade(step, label = "step") { shown -> LoadifyCard { Stage(shown, onNext = { step++ }) } }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(18.dp).background(LoadifyColors.Accent, CircleShape))
                Text(
                    "Tap the button with the yellow ring",
                    style = LoadifyTheme.type.bodyStrong,
                    color = LoadifyColors.OnSurface,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                GhostButton("Go back a step", onClick = { step-- }, enabled = step > 0)
                GhostButton("Skip this step", onClick = { step++ })
            }
        }
    }
}

/** The pretend screen for [step]: everything but the ringed button is switched off. */
@Composable
private fun ColumnScope.Stage(step: Int, onNext: () -> Unit) {
    when (step) {
        0 -> {
            Thumbnail(null, LoadifyIcon.Video, Modifier.fillMaxWidth().height(150.dp), showPlay = true)
            Text(
                PRACTICE_TITLE,
                style = LoadifyTheme.type.bodyStrong,
                color = LoadifyColors.OnSurface,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GhostButton("Like", onClick = {}, enabled = false)
                TapTarget { GhostButton("Share", onClick = onNext, accent = true) }
                GhostButton("Save", onClick = {}, enabled = false)
            }
        }

        1 -> {
            Text("Share this video", style = LoadifyTheme.type.label, color = LoadifyColors.Muted)
            Spacer(Modifier.height(12.dp))
            SecondaryButton("Send in a message", onClick = {}, enabled = false)
            Spacer(Modifier.height(16.dp))
            TapTarget { SecondaryButton("Copy link", onClick = onNext) }
            Spacer(Modifier.height(16.dp))
            SecondaryButton("Send by email", onClick = {}, enabled = false)
        }

        2 -> {
            Text("You copied a link", style = LoadifyTheme.type.bodyStrong, color = LoadifyColors.OnSurface)
            Text(
                "youtu.be/Ab3kQ9",
                style = LoadifyTheme.type.button,
                color = LoadifyColors.OnSurface,
                modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
            )
            TapTarget { PrimaryButton("Use this link", onClick = onNext) }
            Spacer(Modifier.height(8.dp))
        }

        3 -> {
            QualityRow("Full HD", "1080p", "148 MB", selected = true, onClick = {}, detail = "recommended")
            QualityRow("Small", "480p", "38 MB", selected = false, onClick = {})
            Spacer(Modifier.height(12.dp))
            TapTarget { PrimaryButton("Download", onClick = onNext, leadingIcon = LoadifyIcon.Download) }
            Spacer(Modifier.height(8.dp))
        }

        else -> {
            Text("Saved · today", style = LoadifyTheme.type.label, color = LoadifyColors.Muted)
            Spacer(Modifier.height(12.dp))
            MediaRow(
                title = PRACTICE_TITLE,
                meta = "Video · 148 MB",
                thumbnail = { ListThumbnail(null, LoadifyIcon.Video) },
            ) { TapTarget { GhostButton("Play", onClick = onNext, accent = true) } }
        }
    }
}

@Composable
private fun Finished(onClose: () -> Unit, onAgain: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(96.dp).background(LoadifyColors.Accent, CircleShape), contentAlignment = Alignment.Center) {
            LoadifyIconView(LoadifyIcon.Check, contentDescription = null, size = 56.dp, tint = LoadifyColors.Ink)
        }
        Text(
            "You've got it",
            style = LoadifyTheme.type.display,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            "That was only practice. Nothing was downloaded.\nCopy a link, open Loadify, tap Download.",
            style = LoadifyTheme.type.button,
            color = LoadifyColors.OnSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        PrimaryButton("Start for real", onClick = onClose)
        SecondaryButton("Practise again", onClick = onAgain)
    }
}

/** Draws a pulsing Accent ring around the one control to tap (steady when animations are off). */
@Composable
private fun TapTarget(content: @Composable () -> Unit) {
    val still = rememberReducedMotion()
    val pulse by rememberInfiniteTransition(label = "tap").animateFloat(
        initialValue = 0f,
        targetValue = if (still) 0f else 1f,
        animationSpec = infiniteRepeatable(tween(PULSE_MS), RepeatMode.Reverse),
        label = "pulse",
    )
    Box(
        Modifier.drawBehind {
            // Read in the draw phase only: the ring animates without recomposing the button.
            val grow = 7.dp.toPx() + 4.dp.toPx() * pulse
            drawRoundRect(
                LoadifyColors.Accent,
                topLeft = Offset(-grow, -grow),
                size = Size(size.width + 2 * grow, size.height + 2 * grow),
                cornerRadius = CornerRadius(size.height),
                style = Stroke(4.dp.toPx()),
            )
        },
    ) { content() }
}

/** Speaks text with the phone's text-to-speech engine; silently does nothing if there is none. */
@Composable
private fun rememberSpeaker(): (String) -> Unit {
    val context = LocalContext.current.applicationContext
    var engine by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(context) {
        val tts = TextToSpeech(context) {}
        engine = tts
        onDispose { tts.shutdown() }
    }
    return { text -> engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "guide") }
}

@Preview(widthDp = 390, heightDp = 844, showBackground = true, backgroundColor = 0xFF0D0D0C)
@Composable
private fun GuidePreview() {
    LoadifyTheme { GuideScreen(onClose = {}) }
}
