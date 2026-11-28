package io.loadify.core.data.logging

import android.util.Log
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.common.Clock
import java.io.File
import java.io.FileWriter
import java.io.IOException
import java.time.Instant
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Local-only log: lines go to a bounded channel and are appended by one consumer on
 * [io], so callers never block or throw. Two files of [maxBytes]/2 rotate, keeping the total
 * under [maxBytes]. Nothing is ever sent off-device; "Export logs" copies the files on request.
 *
 * Callers pass already-redacted text. If the disk refuses a write the line is dropped and counted
 * (logging the failure to the same log would recurse).
 */
class RingFileLogger(
    private val dir: File,
    private val clock: Clock,
    scope: CoroutineScope,
    io: CoroutineDispatcher,
    private val mirrorToLogcat: Boolean,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) : AppLogger {
    private val lines = Channel<String>(CAPACITY, BufferOverflow.DROP_OLDEST)
    private val dropped = AtomicLong(0)

    /** Current log file followed by the rotated one (oldest last). */
    val files: List<File> get() = listOf(File(dir, CURRENT), File(dir, ROTATED)).filter { it.exists() }

    init {
        scope.launch(io) {
            for (line in lines) append(line)
        }
    }

    override fun debug(tag: String, message: String) = log('D', tag, message, null)

    override fun info(tag: String, message: String) = log('I', tag, message, null)

    override fun warn(tag: String, message: String, error: Throwable?) = log('W', tag, message, error)

    override fun error(tag: String, message: String, error: Throwable?) = log('E', tag, message, error)

    private fun log(level: Char, tag: String, message: String, error: Throwable?) {
        val cause = error?.let { " | ${it.javaClass.name}: ${it.message?.take(MAX_CAUSE)}" }.orEmpty()
        val line = "${Instant.ofEpochMilli(clock.nowMillis())} $level/$tag: ${message.take(MAX_LINE)}$cause"
        if (mirrorToLogcat) mirror(level, tag, line, error)
        lines.trySend(line)
    }

    private fun mirror(level: Char, tag: String, line: String, error: Throwable?) {
        when (level) {
            'E' -> Log.e(tag, line, error)
            'W' -> Log.w(tag, line, error)
            'I' -> Log.i(tag, line)
            else -> Log.d(tag, line)
        }
    }

    /** Appends one line, rotating first if the current file is full. Never throws. */
    private fun append(line: String) {
        try {
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create log dir")
            val current = File(dir, CURRENT)
            if (current.length() >= maxBytes / 2) {
                val rotated = File(dir, ROTATED)
                rotated.delete()
                current.renameTo(rotated)
            }
            FileWriter(current, true).use { it.append(line).append('\n') }
        } catch (e: IOException) {
            // The log is best-effort by design; count losses instead of recursing into the log.
            dropped.incrementAndGet().also { if (mirrorToLogcat) Log.w(TAG, "log write failed", e) }
        }
    }

    /** Lines lost to write failures since start (shown in exported logs' header). */
    val droppedLines: Long get() = dropped.get()

    companion object {
        const val DEFAULT_MAX_BYTES = 1L * 1024 * 1024
        const val CURRENT = "loadify.log"
        const val ROTATED = "loadify.1.log"
        private const val CAPACITY = 1_024
        private const val MAX_LINE = 2_000
        private const val MAX_CAUSE = 300
        private const val TAG = "RingFileLogger"
    }
}
