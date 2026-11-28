package io.loadify.core.download.internal

import io.loadify.core.model.media.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Test

class SaveLabelsTest {
    @Test
    fun `default folders follow the media kind`() {
        assertEquals("Movies/Loadify", SaveLabels.default(MediaKind.VIDEO, "Loadify"))
        assertEquals("Music/Loadify", SaveLabels.default(MediaKind.AUDIO, "Loadify"))
        assertEquals("Movies or Music/Loadify", SaveLabels.default(null, "Loadify"))
    }

    @Test
    fun `tree ids become readable paths`() {
        assertEquals("Movies/Clips", SaveLabels.tree("primary:Movies/Clips"))
        assertEquals("Internal storage", SaveLabels.tree("primary:"))
        assertEquals("SD card/Videos", SaveLabels.tree("1A2B-3C4D:Videos/"))
        assertEquals("SD card", SaveLabels.tree("1A2B-3C4D:"))
    }

    @Test
    fun `opaque provider ids get a generic label`() {
        assertEquals("Chosen folder", SaveLabels.tree("acc=1;doc=encoded"))
        assertEquals("Chosen folder", SaveLabels.tree(null))
        assertEquals("Chosen folder", SaveLabels.tree(":x"))
    }
}
