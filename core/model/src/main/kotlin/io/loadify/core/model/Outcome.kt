package io.loadify.core.model

import kotlin.coroutines.cancellation.CancellationException

/**
 * Result of an operation whose failures are expected and typed.
 *
 * Expected failures travel as [Err] values; exceptions are reserved for programmer errors and
 * for [CancellationException], which must always propagate.
 */
sealed interface Outcome<out T, out E : AppError> {
    /** Success carrying [value]. */
    data class Ok<out T>(val value: T) : Outcome<T, Nothing>

    /** Expected failure carrying a typed [error]. */
    data class Err<out E : AppError>(val error: E) : Outcome<Nothing, E>
}

/** True when this is [Outcome.Ok]. */
val Outcome<*, *>.isOk: Boolean get() = this is Outcome.Ok

/** The success value, or `null` on failure. */
fun <T> Outcome<T, *>.getOrNull(): T? = (this as? Outcome.Ok)?.value

/** The error, or `null` on success. */
fun <E : AppError> Outcome<*, E>.errorOrNull(): E? = (this as? Outcome.Err)?.error

/** Transforms the success value; errors pass through untouched. O(1). */
inline fun <T, E : AppError, R> Outcome<T, E>.map(transform: (T) -> R): Outcome<R, E> = when (this) {
    is Outcome.Ok -> Outcome.Ok(transform(value))
    is Outcome.Err -> this
}

/** Chains a dependent operation that can itself fail. */
inline fun <T, E : AppError, R> Outcome<T, E>.flatMap(transform: (T) -> Outcome<R, E>): Outcome<R, E> =
    when (this) {
        is Outcome.Ok -> transform(value)
        is Outcome.Err -> this
    }

/** Collapses both branches into one value. */
inline fun <T, E : AppError, R> Outcome<T, E>.fold(onOk: (T) -> R, onErr: (E) -> R): R = when (this) {
    is Outcome.Ok -> onOk(value)
    is Outcome.Err -> onErr(error)
}

/** Runs [action] on success and returns this outcome unchanged. */
inline fun <T, E : AppError> Outcome<T, E>.onOk(action: (T) -> Unit): Outcome<T, E> {
    if (this is Outcome.Ok) action(value)
    return this
}

/** Runs [action] on failure and returns this outcome unchanged. */
inline fun <T, E : AppError> Outcome<T, E>.onErr(action: (E) -> Unit): Outcome<T, E> {
    if (this is Outcome.Err) action(error)
    return this
}

/**
 * Boundary adapter: runs [block] and maps any thrown failure to an [AppError] via [mapError].
 *
 * - [CancellationException] is always rethrown so structured concurrency keeps working.
 * - [VirtualMachineError] (OOM, stack overflow) is rethrown: the process is not in a state where
 *   a friendly message helps, and swallowing it would hide the real defect.
 *
 * Use only at boundaries (engine, storage, DB, intents, parsing), never deep inside pure code.
 * `inline` so [block] may suspend when called from a coroutine.
 */
inline fun <T> outcomeOf(mapError: (Throwable) -> AppError, block: () -> T): Outcome<T, AppError> =
    try {
        Outcome.Ok(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: VirtualMachineError) {
        throw e
    } catch (e: Throwable) {
        Outcome.Err(mapError(e))
    }
