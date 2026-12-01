package io.loadify.core.model

/**
 * Every expected failure in the app. The UI shows [title] + [message] and offers
 * [action]; "Copy details" shows [detail] (already redacted by the mapping site) and [code].
 *
 * Subclasses exist per code so call sites can match exhaustively and so codes that carry extra
 * facts (retry-after, byte counts, engine version) can do so in a typed way.
 *
 * @property cause the original throwable, kept for logs; never shown to the user.
 * @property detail short, redacted technical context (stderr line, HTTP status, path).
 */
sealed class AppError(
    val code: ErrorCode,
    val cause: Throwable?,
    val detail: String?,
) {
    val title: String get() = code.title
    val message: String get() = code.message
    val action: ErrorAction get() = code.action
    val retryable: Boolean get() = code.retryable

    override fun toString(): String = "AppError(${code.name}${detail?.let { ", $it" } ?: ""})"

    override fun equals(other: Any?): Boolean =
        other is AppError && other.javaClass == javaClass && other.code == code && other.detail == detail

    override fun hashCode(): Int = 31 * code.hashCode() + (detail?.hashCode() ?: 0)

    class UnsupportedUrl(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.UNSUPPORTED_URL, cause, detail)

    /**
     * @property isBotCheck the site asked to prove we're not a bot (YouTube "Sign in to confirm
     *   you're not a bot"). Unlike a real login wall this is often cured by another player
     *   client or an engine update, so the resolver keeps trying.
     */
    class LoginRequired(val isBotCheck: Boolean = false, cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.LOGIN_REQUIRED, cause, detail)

    class EngineBusy(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.ENGINE_BUSY, cause, detail)

    class UpdateCheckFailed(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.UPDATE_CHECK_FAILED, cause, detail)

    class UpdateNoApk(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.UPDATE_NO_APK, cause, detail)

    class UpdateVerifyFailed(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.UPDATE_VERIFY_FAILED, cause, detail)

    /** The installed app is signed with another key than the releases (e.g. a developer build). */
    class UpdateKeyMismatch(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.UPDATE_KEY_MISMATCH, cause, detail)

    class UpdateInstallFailed(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.UPDATE_INSTALL_FAILED, cause, detail)

    class EngineUpdateFailed(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.ENGINE_UPDATE_FAILED, cause, detail)

    class Unavailable(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.UNAVAILABLE, cause, detail)

    class GeoBlocked(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.GEO_BLOCKED, cause, detail)

    class Drm(cause: Throwable? = null, detail: String? = null) : AppError(ErrorCode.DRM, cause, detail)

    class LiveUnsupported(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.LIVE_UNSUPPORTED, cause, detail)

    class PhotoOnly(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.PHOTO_ONLY, cause, detail)

    /** @property retryAfterSec server-provided `Retry-After`, when known (clamped by the backoff policy). */
    class RateLimited(val retryAfterSec: Long? = null, cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.RATE_LIMITED, cause, detail)

    class Forbidden(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.FORBIDDEN, cause, detail)

    class NoNetwork(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.NO_NETWORK, cause, detail)

    class FormatUnavailable(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.FORMAT_UNAVAILABLE, cause, detail)

    class NoFormats(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.NO_FORMATS, cause, detail)

    /** @property requiredBytes bytes needed incl. margin; @property availableBytes bytes free, when known. */
    class NoSpace(
        val requiredBytes: Long? = null,
        val availableBytes: Long? = null,
        cause: Throwable? = null,
        detail: String? = null,
    ) : AppError(ErrorCode.NO_SPACE, cause, detail)

    class DestInvalid(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.DEST_INVALID, cause, detail)

    class PostprocessFailed(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.POSTPROCESS_FAILED, cause, detail)

    /** @property engineVersion yt-dlp version that failed, shown in details. */
    class ExtractorBroken(val engineVersion: String? = null, cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.EXTRACTOR_BROKEN, cause, detail)

    class EngineInitFailed(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.ENGINE_INIT_FAILED, cause, detail)

    class TimeoutProbe(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.TIMEOUT_PROBE, cause, detail)

    class InvalidInput(cause: Throwable? = null, detail: String? = null) :
        AppError(ErrorCode.INVALID_INPUT, cause, detail)

    class Unknown(cause: Throwable? = null, detail: String? = null) : AppError(ErrorCode.UNKNOWN, cause, detail)

    companion object {
        /**
         * Rebuilds an error from a persisted [code] (Room stores `error_code` + `error_detail`).
         * Unknown names fall back to [Unknown] instead of throwing. O(k), k = number of codes (constant).
         */
        fun fromPersisted(code: String?, detail: String?): AppError {
            val parsed = code?.let { name -> ErrorCode.entries.firstOrNull { it.name == name } }
            return of(parsed ?: ErrorCode.UNKNOWN, detail)
        }

        /** Creates the canonical subclass for [code] without a cause. */
        fun of(code: ErrorCode, detail: String? = null): AppError = when (code) {
            ErrorCode.UNSUPPORTED_URL -> UnsupportedUrl(detail = detail)
            ErrorCode.LOGIN_REQUIRED -> LoginRequired(detail = detail)
            ErrorCode.UNAVAILABLE -> Unavailable(detail = detail)
            ErrorCode.GEO_BLOCKED -> GeoBlocked(detail = detail)
            ErrorCode.DRM -> Drm(detail = detail)
            ErrorCode.LIVE_UNSUPPORTED -> LiveUnsupported(detail = detail)
            ErrorCode.PHOTO_ONLY -> PhotoOnly(detail = detail)
            ErrorCode.RATE_LIMITED -> RateLimited(detail = detail)
            ErrorCode.FORBIDDEN -> Forbidden(detail = detail)
            ErrorCode.NO_NETWORK -> NoNetwork(detail = detail)
            ErrorCode.FORMAT_UNAVAILABLE -> FormatUnavailable(detail = detail)
            ErrorCode.NO_FORMATS -> NoFormats(detail = detail)
            ErrorCode.NO_SPACE -> NoSpace(detail = detail)
            ErrorCode.DEST_INVALID -> DestInvalid(detail = detail)
            ErrorCode.POSTPROCESS_FAILED -> PostprocessFailed(detail = detail)
            ErrorCode.EXTRACTOR_BROKEN -> ExtractorBroken(detail = detail)
            ErrorCode.ENGINE_INIT_FAILED -> EngineInitFailed(detail = detail)
            ErrorCode.ENGINE_BUSY -> EngineBusy(detail = detail)
            ErrorCode.ENGINE_UPDATE_FAILED -> EngineUpdateFailed(detail = detail)
            ErrorCode.UPDATE_CHECK_FAILED -> UpdateCheckFailed(detail = detail)
            ErrorCode.UPDATE_NO_APK -> UpdateNoApk(detail = detail)
            ErrorCode.UPDATE_VERIFY_FAILED -> UpdateVerifyFailed(detail = detail)
            ErrorCode.UPDATE_KEY_MISMATCH -> UpdateKeyMismatch(detail = detail)
            ErrorCode.UPDATE_INSTALL_FAILED -> UpdateInstallFailed(detail = detail)
            ErrorCode.TIMEOUT_PROBE -> TimeoutProbe(detail = detail)
            ErrorCode.INVALID_INPUT -> InvalidInput(detail = detail)
            ErrorCode.UNKNOWN -> Unknown(detail = detail)
        }
    }
}
