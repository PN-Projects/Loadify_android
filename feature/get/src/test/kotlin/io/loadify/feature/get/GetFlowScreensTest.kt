package io.loadify.feature.get

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.kotest.matchers.shouldBe
import io.loadify.core.model.AppError
import io.loadify.core.ui.theme.LoadifyTheme
import io.loadify.feature.get.analyze.AnalyzePhase
import io.loadify.feature.get.analyze.AnalyzeScreen
import io.loadify.feature.get.analyze.AnalyzeUiState
import io.loadify.feature.get.home.GetScreen
import io.loadify.feature.get.home.GetUiState
import io.loadify.feature.get.options.MediaTab
import io.loadify.feature.get.options.OptionRow
import io.loadify.feature.get.options.OptionsActions
import io.loadify.feature.get.options.OptionsHeader
import io.loadify.feature.get.options.OptionsScreen
import io.loadify.feature.get.options.OptionsUiState
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Screen states render as specified and wire their actions. */
@RunWith(AndroidJUnit4::class)
class GetFlowScreensTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `get shows the inline error and a disabled Analyze for invalid input`() {
        compose.setContent {
            LoadifyTheme {
                GetScreen(GetUiState(showInvalid = true), TextFieldState("javascript:alert(1)"), {}, {}, {}, {})
            }
        }
        compose.onNodeWithText("That doesn't look like a web link.").assertExists()
        compose.onNodeWithText("Analyze").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Paste link from clipboard").assertExists()
    }

    @Test
    fun `get offers a batch for several links and the clipboard line`() {
        var used = false
        compose.setContent {
            LoadifyTheme {
                GetScreen(GetUiState(linkCount = 3, clipboardLink = "youtu.be/Ab3kQ9"), TextFieldState(), {}, {
                    used =
                        true
                }, {}, {})
            }
        }
        compose.onNodeWithText("Analyze 3 links").assertIsEnabled()
        compose.onNodeWithText("Link on clipboard: youtu.be/Ab3kQ9").assertExists()
        compose.onNodeWithText("Use it").performScrollTo().performClick()
        used shouldBe true
    }

    @Test
    fun `analyzing shows steps, then an error with its action`() {
        var retried = false
        compose.setContent {
            LoadifyTheme {
                AnalyzeScreen(
                    AnalyzeUiState(
                        "vimeo.com/1",
                        AnalyzePhase.PROBING,
                        error = AppError.NoNetwork(),
                        errorDetails = "x",
                    ),
                    onCancel = {},
                    onErrorAction = { retried = true },
                    onCopyDetails = {},
                )
            }
        }
        compose.onNodeWithText("No connection").assertExists()
        compose.onNodeWithText("Try again").performScrollTo().performClick()
        retried shouldBe true
        compose.onNodeWithText("Parsing happens on your device. Nothing is sent to us.").assertExists()
    }

    @Test
    fun `options shows the selected row and the live button label`() {
        var downloaded = false
        compose.setContent {
            LoadifyTheme {
                OptionsScreen(
                    OptionsUiState(
                        loading = false,
                        header = OptionsHeader(
                            "youtu.be/Ab3kQ9",
                            "How a lens bends light",
                            "Optics Atelier · 12:48",
                            null,
                            "12:48",
                            null,
                        ),
                        tab = MediaTab.VIDEO,
                        tabs = persistentListOf(MediaTab.VIDEO, MediaTab.AUDIO),
                        rows = persistentListOf(
                            OptionRow("a", "2160p", "MP4", "412 MB", "4K", null),
                            OptionRow("b", "1080p", "MP4", "148 MB", "FHD", null),
                        ),
                        selectedKey = "b",
                        saveTo = "Movies/Loadify",
                        buttonLabel = "Download · 1080p · 148 MB",
                    ),
                    OptionsActions(onDownload = { downloaded = true }),
                )
            }
        }
        compose.onNodeWithText("Video").assertIsSelected()
        compose.onNodeWithText("Download · 1080p · 148 MB").performClick()
        downloaded shouldBe true
        compose.onNodeWithContentDescription("Change save location").assertExists()
    }
}
