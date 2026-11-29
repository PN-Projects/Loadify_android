package io.loadify.feature.queue

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.kotest.matchers.shouldBe
import io.loadify.core.ui.theme.LoadifyTheme
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ActiveScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun card(id: Long, kind: CardKind, status: String? = null) = JobCard(
        id = id,
        kind = kind,
        title = "Clip $id",
        meta = "1080p MP4 · 148 MB",
        thumbnailUrl = null,
        isAudio = false,
        progress = 0.62f,
        percent = 62,
        statusLine = status,
        speedLine = if (kind == CardKind.RUNNING) "8.4 MB/s" else null,
        etaLine = if (kind == CardKind.RUNNING) "About 11 seconds left" else null,
    )

    @Test
    fun `empty state leads back to Get`() {
        var went = false
        compose.setContent {
            LoadifyTheme {
                ActiveScreen(
                    ActiveUiState(loading = false),
                    ActiveActions(onGoToGet = { went = true }),
                )
            }
        }
        compose.onNodeWithText("Nothing downloading.").assertExists()
        compose.onNodeWithText("Start a new download").performClick()
        went shouldBe true
    }

    @Test
    fun `cards offer the actions their state allows`() {
        val calls = mutableListOf<String>()
        compose.setContent {
            LoadifyTheme {
                ActiveScreen(
                    ActiveUiState(
                        loading = false,
                        runningCount = 1,
                        cards = persistentListOf(card(1, CardKind.RUNNING), card(2, CardKind.FAILED, "No connection")),
                    ),
                    ActiveActions(
                        onPause = { calls += "pause:$it" },
                        onRetry = { calls += "retry:$it" },
                        onDismiss = { calls += "dismiss:$it" },
                    ),
                )
            }
        }
        compose.onNodeWithText("1 downloading").assertExists()
        compose.onNodeWithText("62%").assertExists()
        compose.onNodeWithText("About 11 seconds left").assertExists()
        compose.onNodeWithText("Pause").performClick()
        compose.onNodeWithText("Retry").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Dismiss Clip 2").performScrollTo().performClick()
        calls shouldBe listOf("pause:1", "retry:2", "dismiss:2")
    }

    @Test
    fun `waiting rows can be removed and expose move actions`() {
        var removed: WaitingRow? = null
        val rows = persistentListOf(
            WaitingRow("j1", persistentListOf(1L), "First", "M4A", null, true, 10),
            WaitingRow("j2", persistentListOf(2L), "Second", "M4A", null, true, 0),
        )
        compose.setContent {
            LoadifyTheme {
                ActiveScreen(
                    ActiveUiState(loading = false, waiting = rows),
                    ActiveActions(onRemoveWaiting = { removed = it }),
                )
            }
        }
        compose.onNodeWithText("2 waiting").assertExists()
        compose.onNodeWithContentDescription("Remove Second").performScrollTo().performClick()
        removed?.key shouldBe "j2"
    }
}
