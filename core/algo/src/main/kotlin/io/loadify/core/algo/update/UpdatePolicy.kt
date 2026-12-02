package io.loadify.core.algo.update

/**
 * When the app looks for a new release on its own, and when it may prompt about one. Pure and
 * O(1); times are epoch milliseconds.
 */
object UpdatePolicy {
    /** Automatic checks happen at most once a day (GitHub allows 60 unauthenticated calls an hour). */
    const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

    /** "Later" keeps that release quiet for three days; Settings still shows it. */
    const val SNOOZE_MS = 3L * 24 * 60 * 60 * 1000

    /** Due when never checked, a day has passed, or the clock moved backwards (never stuck). */
    fun isCheckDue(nowMs: Long, lastCheckMs: Long, intervalMs: Long = CHECK_INTERVAL_MS): Boolean =
        lastCheckMs <= 0 || nowMs < lastCheckMs || nowMs - lastCheckMs >= intervalMs

    /** True while the user's "Later" for exactly this [version] is still in force. */
    fun isSnoozed(version: String, snoozedVersion: String, snoozedUntilMs: Long, nowMs: Long): Boolean =
        version == snoozedVersion && nowMs < snoozedUntilMs
}
