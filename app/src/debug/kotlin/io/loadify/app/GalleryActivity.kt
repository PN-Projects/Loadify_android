package io.loadify.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import io.loadify.core.ui.gallery.ComponentGallery
import io.loadify.core.ui.theme.LoadifyTheme

/** Debug-only host for the component gallery: `adb shell am start -n io.loadify/io.loadify.app.GalleryActivity`. */
class GalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { LoadifyTheme { ComponentGallery(Modifier.fillMaxSize().safeDrawingPadding()) } }
    }
}
