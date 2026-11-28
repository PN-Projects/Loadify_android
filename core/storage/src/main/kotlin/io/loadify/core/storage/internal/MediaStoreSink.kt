package io.loadify.core.storage.internal

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.IOException
import java.io.OutputStream

/**
 * MediaStore (API 29+): the entry is inserted with `IS_PENDING = 1`, so other apps cannot see it
 * until the verified copy flips it to 0. Scoped storage needs no permission here.
 */
@RequiresApi(Build.VERSION_CODES.Q)
internal class MediaStoreSink(
    private val resolver: ContentResolver,
    private val collection: Uri,
    private val relativePath: String,
) : Sink {
    override val displayDir: String get() = relativePath

    /** Own entries in the target folder (scoped storage only shows ours, which is what collides). */
    override fun existingNames(): Set<String> {
        val names = HashSet<String>()
        resolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
            arrayOf("$relativePath/"),
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) cursor.getString(0)?.let { names += it.lowercase() }
        }
        return names
    }

    override fun create(name: String, mime: String): PendingEntry {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("MediaStore refused the new entry")
        return Entry(uri, name)
    }

    private inner class Entry(private val uri: Uri, private val requestedName: String) : PendingEntry {
        override fun open(): OutputStream =
            SyncingOutputStream(
                resolver.openFileDescriptor(uri, "w") ?: throw IOException("Cannot open MediaStore entry"),
            )

        override fun publish(): Published {
            val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            if (resolver.update(uri, values, null, null) != 1) throw IOException("Could not publish MediaStore entry")
            // MediaStore may have adjusted the name (e.g. its own collision suffix): report what it kept.
            val actual = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
            return Published(uri.toString(), actual ?: requestedName)
        }

        @Suppress("SwallowedException", "TooGenericExceptionCaught")
        override fun discard() {
            try {
                resolver.delete(uri, null, null)
            } catch (e: RuntimeException) {
                // Best-effort cleanup of a pending row; MediaStore also expires pending rows itself.
            }
        }
    }
}
