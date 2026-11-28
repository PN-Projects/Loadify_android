package io.loadify.core.algo.url

/** Coarse classification of a link before any network access. */
enum class LinkKind {
    /** A single video/audio item. */
    SINGLE,

    /** A playlist, channel or profile: leads to the picker. */
    PLAYLIST,

    /** A short/share link that must be resolved by following redirects first. */
    REDIRECT,

    /** An unknown site: passed to yt-dlp unchanged (never rejected up front). */
    UNKNOWN,
}
