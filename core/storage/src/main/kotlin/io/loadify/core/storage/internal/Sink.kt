package io.loadify.core.storage.internal

import java.io.OutputStream

/**
 * One destination strategy (MediaStore, SAF tree, legacy path). [Finalizer] drives every sink
 * through the same protocol, so the failure handling is written and tested once:
 *
 * `existingNames` → `create` → write via `open` → `publish`, or `discard` on any failure.
 */
internal interface Sink {
    /** Names already present at the target, fetched with one listing. Lower-case. */
    fun existingNames(): Set<String>

    /** Creates a pending (invisible or temporary) entry named [name]. */
    fun create(name: String, mime: String): PendingEntry

    /** Description of the target for display, e.g. "Movies/Loadify". */
    val displayDir: String
}

internal interface PendingEntry {
    /** Opens the entry for writing; implementations must durably flush (fsync) on close. */
    fun open(): OutputStream

    /** Makes the entry visible under its final name; returns its URI and the name actually used. */
    fun publish(): Published

    /** Removes the entry. Must be idempotent and never throw. */
    fun discard()
}

internal data class Published(val uri: String, val displayName: String)
