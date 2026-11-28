package io.loadify.core.storage.internal

import io.loadify.core.model.AppError
import java.io.FileNotFoundException
import java.io.IOException

/** Storage boundary mapping: full disk, lost folder access, everything else. */
internal object StorageErrors {
    private val NO_SPACE = Regex("ENOSPC|No space left|not enough space|disk full", RegexOption.IGNORE_CASE)

    fun map(t: Throwable): AppError = when {
        t is SecurityException -> AppError.DestInvalid(t, "access revoked")

        t is IllegalArgumentException || t is IllegalStateException -> AppError.DestInvalid(t, t.javaClass.simpleName)

        t is FileNotFoundException -> AppError.DestInvalid(t, "destination missing")

        t is IOException && NO_SPACE.containsMatchIn(
            t.message.orEmpty(),
        ) -> AppError.NoSpace(cause = t, detail = "ENOSPC")

        t is IOException -> AppError.Unknown(t, "write failed: ${t.message?.take(MAX_DETAIL)}")

        else -> AppError.Unknown(t, t.javaClass.simpleName)
    }

    private const val MAX_DETAIL = 200
}
