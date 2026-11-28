package io.loadify.core.storage.internal

import android.content.ContentResolver
import androidx.documentfile.provider.DocumentFile
import java.io.IOException
import java.io.OutputStream

/**
 * A folder the user picked through SAF. Children are listed once for collision handling. SAF has
 * no "pending" flag, so the document is created under its final name and deleted on any failure
 *; the copy is verified before it is reported as saved.
 */
internal class SafSink(
    private val resolver: ContentResolver,
    private val tree: DocumentFile,
) : Sink {
    override val displayDir: String get() = tree.name ?: "Selected folder"

    override fun existingNames(): Set<String> =
        tree.listFiles().mapNotNullTo(HashSet()) { it.name?.lowercase() }

    override fun create(name: String, mime: String): PendingEntry {
        val doc = tree.createFile(mime, name) ?: throw IOException("Folder refused the new file")
        return Entry(doc, name)
    }

    private inner class Entry(private val doc: DocumentFile, private val requestedName: String) : PendingEntry {
        override fun open(): OutputStream =
            SyncingOutputStream(resolver.openFileDescriptor(doc.uri, "w") ?: throw IOException("Cannot open document"))

        override fun publish(): Published = Published(doc.uri.toString(), doc.name ?: requestedName)

        @Suppress("SwallowedException", "TooGenericExceptionCaught")
        override fun discard() {
            try {
                doc.delete()
            } catch (e: RuntimeException) {
                // Access may already be gone (that may be why we failed); nothing more can be done.
            }
        }
    }
}
