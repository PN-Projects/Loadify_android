package io.loadify.core.storage

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.loadify.core.model.ErrorCode
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.download.Destination
import io.loadify.core.model.errorOrNull
import io.loadify.core.model.getOrNull
import io.loadify.core.model.media.MediaKind
import io.loadify.core.storage.internal.AndroidStorageWriter
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** Real MediaStore on a device. */
@RunWith(AndroidJUnit4::class)
class AndroidStorageWriterTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val writer = AndroidStorageWriter(
        context,
        AppDispatchers(Dispatchers.Main, Dispatchers.Default, Dispatchers.IO, Dispatchers.IO),
    )
    private val created = mutableListOf<String>()

    @After
    fun cleanUp() = runBlocking {
        created.forEach { writer.delete(it) }
        writer.deleteStaging("test-uuid")
    }

    private fun stagedFile(name: String, bytes: Int): File =
        File(writer.stagingDir("test-uuid"), name).apply { writeBytes(ByteArray(bytes) { it.toByte() }) }

    @Test
    fun mediaStoreFinalizeIsVisibleOnlyWhenComplete_andCollisionsGetSuffixes() = runBlocking<Unit> {
        val src = stagedFile("clip.mp4", 300_000)
        val first =
            requireNotNull(
                writer.save(
                    src,
                    Destination.MediaStoreDefault,
                    "Loadify test clip.mp4",
                    MediaKind.VIDEO,
                ).getOrNull(),
            )
        created += first.uri
        first.sizeBytes shouldBe 300_000
        first.displayPath.startsWith("Movies/Loadify/") shouldBe true
        writer.exists(first.uri) shouldBe true

        val second =
            requireNotNull(
                writer.save(
                    src,
                    Destination.MediaStoreDefault,
                    "Loadify test clip.mp4",
                    MediaKind.VIDEO,
                ).getOrNull(),
            )
        created += second.uri
        second.displayName shouldNotBe first.displayName

        writer.delete(first.uri)
        writer.exists(first.uri) shouldBe false
    }

    @Test
    fun audioAndSidecarsGoToTheirCollections() = runBlocking<Unit> {
        val audio =
            requireNotNull(
                writer.save(
                    stagedFile("a.m4a", 1_000),
                    Destination.MediaStoreDefault,
                    "Loadify test.m4a",
                    MediaKind.AUDIO,
                ).getOrNull(),
            )
        created += audio.uri
        audio.displayPath.startsWith("Music/Loadify/") shouldBe true
        val subs =
            requireNotNull(
                writer.save(
                    stagedFile("a.en.vtt", 100),
                    Destination.MediaStoreDefault,
                    "Loadify test.en.vtt",
                    null,
                ).getOrNull(),
            )
        created += subs.uri
        subs.displayPath.startsWith("Download/Loadify/") shouldBe true
    }

    @Test
    fun revokedOrUnknownFolderIsDestInvalid() = runBlocking<Unit> {
        val bogus = Destination.SafTree("content://com.android.externalstorage.documents/tree/primary%3ANope")
        writer.validate(bogus).errorOrNull()?.code shouldBe ErrorCode.DEST_INVALID
        writer.save(stagedFile("x.mp4", 10), bogus, "x.mp4", MediaKind.VIDEO).errorOrNull()?.code shouldBe
            ErrorCode.DEST_INVALID
    }

    @Test
    fun freeSpaceAndStaging() = runBlocking<Unit> {
        ((writer.freeBytes(Destination.MediaStoreDefault).getOrNull() ?: 0L) > 0) shouldBe true
        (writer.freeStagingBytes() > 0) shouldBe true
        stagedFile("y.bin", 1)
        ("test-uuid" in writer.stagingUuids()) shouldBe true
        writer.deleteStaging("test-uuid")
        ("test-uuid" in writer.stagingUuids()) shouldBe false
    }
}
