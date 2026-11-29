package io.loadify.feature.settings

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
}
