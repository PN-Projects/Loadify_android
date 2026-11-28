package io.loadify.core.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.loadify.core.ui.gallery.ComponentGallery
import io.loadify.core.ui.theme.LoadifyTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshot of every component. Record with `./gradlew :core:ui:recordRoborazziDebug`,
 * compare with `verifyRoborazziDebug`. Rendered at the reference width (390 dp).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h2600dp-xhdpi")
class GalleryScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun gallery() {
        compose.mainClock.autoAdvance = false
        compose.setContent { LoadifyTheme { ComponentGallery(Modifier.fillMaxWidth(), animate = false) } }
        compose.mainClock.advanceTimeBy(500)
        compose.onRoot().captureRoboImage("src/test/screenshots/gallery.png")
    }
}
