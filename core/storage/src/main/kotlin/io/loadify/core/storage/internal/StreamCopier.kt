package io.loadify.core.storage.internal

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Streams with a 64 KiB buffer and verifies the copied length, so a short read or a
 * silently truncated write can never be published as a complete file. Checks for cancellation
 * between chunks. O(size) time, O(1) memory.
 */
internal object StreamCopier {
    const val BUFFER_BYTES = 64 * 1024

    suspend fun copy(input: InputStream, output: OutputStream, expectedBytes: Long): Long {
        val buffer = ByteArray(BUFFER_BYTES)
        var total = 0L
        while (true) {
            coroutineContext.ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            output.write(buffer, 0, n)
            total += n
        }
        output.flush()
        if (total != expectedBytes) throw IOException("Copied $total of $expectedBytes bytes")
        return total
    }
}
