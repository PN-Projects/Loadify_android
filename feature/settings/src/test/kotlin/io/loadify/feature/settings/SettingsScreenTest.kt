package io.loadify.feature.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.kotest.matchers.shouldBe
import io.loadify.core.model.settings.Settings
import io.loadify.core.ui.theme.LoadifyTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `rows show current values and toggles are switches`() {
        val toggles = mutableListOf<Pair<Toggle, Boolean>>()
        var picker: PickerKind? = null
        compose.setContent {
            LoadifyTheme {
                SettingsScreen(
                    SettingsUiState(
                        settings = Settings(wifiOnly = true, turboAria2c = false),
                        saveTo = "Movies, Music/Loadify",
                    ),
                    SettingsActions(onToggle = { t, on -> toggles += t to on }, onPicker = { picker = it }),
                )
            }
        }
        compose.onNodeWithText("Movies, Music/Loadify").assertExists()
        compose.onNodeWithText("Wi-Fi only").performScrollTo()
        compose.onNodeWithText("More settings").performScrollTo().performClick()
        compose.onNodeWithText("Turbo").performScrollTo()
        compose.onNodeWithText("Quality").performScrollTo().performClick()
        picker shouldBe PickerKind.QUALITY
        compose.onNodeWithText("Wi-Fi only").performScrollTo().performClick()
        toggles shouldBe listOf(Toggle.WIFI_ONLY to false)
    }

    @Test
    fun `toggle rows expose their state to accessibility`() {
        compose.setContent {
            LoadifyTheme { SettingsScreen(SettingsUiState(settings = Settings(wifiOnly = true)), SettingsActions()) }
        }
        compose.onNodeWithText("Wi-Fi only").performScrollTo().assertIsOn()
        compose.onNodeWithText("Ask every time").assertIsOff()
    }

    @Test
    @Config(qualifiers = "w390dp-h3000dp-xhdpi")
    fun `check for updates is the last row and always visible`() {
        var checked = 0
        compose.setContent {
            LoadifyTheme {
                SettingsScreen(
                    SettingsUiState(appUpdate = AppUpdateRow("Update", "Version 1.2.0 is available")),
                    SettingsActions(onCheckUpdates = { checked++ }),
                )
            }
        }
        compose.onNodeWithText("Version 1.2.0 is available").assertIsDisplayed()
        compose.onNodeWithText("Check for updates").performClick()
        checked shouldBe 1
        compose.onNodeWithText("More settings").performClick()
        compose.onNodeWithText("App updates").assertIsDisplayed()
        val updates = compose.onNodeWithText("Check for updates").fetchSemanticsNode().boundsInRoot
        val housekeeping = compose.onNodeWithText("Clear cache").fetchSemanticsNode().boundsInRoot
        (updates.top > housekeeping.bottom) shouldBe true
    }
}
