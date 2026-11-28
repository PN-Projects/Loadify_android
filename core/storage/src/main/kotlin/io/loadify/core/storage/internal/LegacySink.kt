package io.loadify.core.storage.internal

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Android 8–9 public directories (`WRITE_EXTERNAL_STORAGE`, maxSdk 28). Writes to a hidden temp
 * name in the same directory and renames on success: rename is atomic on one volume, so other
 * apps never see a partial file. The finished file is handed to the media scanner.
 */
internal class LegacySink(
    private val context: Context,
    private val dir: File,
    override val displayDir: String,
) : Sink {
    override fun existingNames(): Set<String> =
        dir.list().orEmpty().mapTo(HashSet()) { it.lowercase() }

    override fun create(name: String, mime: String): PendingEntry {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create ${dir.path}")
        return Entry(File(dir, ".$name.part"), File(dir, name), mime)
    }

    private inner class Entry(
        private val temp: File,
        private val target: File,
        private val mime: String,
    ) : PendingEntry {
        override fun open(): OutputStream {
            val stream = FileOutputStream(temp)
            return object : java.io.FilterOutputStream(stream) {
                override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)

                override fun close() {
                    try {
                        out.flush()
                        stream.fd.sync()
                    } finally {
                        out.close()
                    }
                }
            }
        }

        override fun publish(): Published {
            if (!temp.renameTo(target)) throw IOException("Could not move the file into place")
            MediaScannerConnection.scanFile(context, arrayOf(target.path), arrayOf(mime), null)
            return Published(Uri.fromFile(target).toString(), target.name)
        }

        override fun discard() {
            temp.delete()
        }
    }
}
