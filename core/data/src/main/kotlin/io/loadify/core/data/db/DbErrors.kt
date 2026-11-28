package io.loadify.core.data.db

import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteFullException
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.outcomeOf

/**
 * Database boundary: a full or failing disk becomes NO_SPACE, anything else UNKNOWN
 * with the cause kept. Cancellation propagates (via [outcomeOf]).
 */
internal object DbErrors {
    fun map(t: Throwable): AppError = when (t) {
        is SQLiteFullException, is SQLiteDiskIOException -> AppError.NoSpace(cause = t, detail = t.javaClass.simpleName)
        else -> AppError.Unknown(t, "database: ${t.javaClass.simpleName}")
    }
}

internal suspend inline fun <T> dbCall(crossinline block: suspend () -> T): Outcome<T, AppError> =
    outcomeOf(DbErrors::map) { block() }
