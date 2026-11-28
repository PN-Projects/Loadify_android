package io.loadify.core.storage.internal

import android.os.ParcelFileDescriptor
import java.io.FileOutputStream
import java.io.FilterOutputStream

/**
 * Writes through a file descriptor and `fsync`s before closing (fsync before marking
 * the file done), so a published file survives a power cut right after the copy.
 */
internal class SyncingOutputStream(private val pfd: ParcelFileDescriptor) :
    FilterOutputStream(FileOutputStream(pfd.fileDescriptor)) {

    override fun write(b: ByteArray, off: Int, len: Int) {
        out.write(b, off, len)
    }

    override fun close() {
        try {
            out.flush()
            (out as FileOutputStream).fd.sync()
        } finally {
            try {
                out.close()
            } finally {
                pfd.close()
            }
        }
    }
}
