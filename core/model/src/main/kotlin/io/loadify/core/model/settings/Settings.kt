package io.loadify.core.model.settings

import io.loadify.core.model.download.DestinationType
import io.loadify.core.model.media.AudioFormat
import io.loadify.core.model.media.QualityPreset
import io.loadify.core.model.media.VideoContainer

/**
 * All user settings as one immutable value. Defaults match the spec table.
 * Values read from storage pass through [validated] so corrupt preferences never crash the app.
 *
 * @property saveLocationUri persisted SAF tree URI when [saveLocationType] is SAF_TREE.
 * @property speedLimitKbps 0 disables the limit.
 * @property engineLastCheck epoch millis of the last engine update check.
 * @property extractorArgs "Advanced" yt-dlp `--extractor-args` value, appended to every attempt.
 * @property notificationPromptShown the one-time notification rationale was shown (Android 13+).
 * @property appUpdateAutoCheck look for a new Loadify release at most once a day.
 * @property appUpdateLastCheck epoch millis of the last app update check.
 * @property appUpdateSnoozedVersion release the user answered "Later" to; not prompted again until
 *   [appUpdateSnoozedUntil] (Settings still shows it).
 */
data class Settings(
    val saveLocationType: DestinationType = DestinationType.MEDIASTORE,
    val saveLocationUri: String? = null,
    val askEveryTime: Boolean = false,
    val filenameTemplate: FilenameTemplate = FilenameTemplate.TITLE,
    val defaultQuality: QualityPreset = QualityPreset.P1080,
    val defaultVideoContainer: VideoContainer = VideoContainer.MP4,
    val defaultAudioFormat: AudioFormat = AudioFormat.M4A,
    val embedMetadata: Boolean = true,
    val subtitleLangs: String = "",
    val wifiOnly: Boolean = true,
    val maxParallel: Int = DEFAULT_PARALLEL,
    val speedLimitKbps: Int = 0,
    val turboAria2c: Boolean = false,
    val engineChannel: EngineChannel = EngineChannel.STABLE,
    val engineAutoCheck: Boolean = true,
    val engineLastCheck: Long = 0,
    val autoResume: Boolean = true,
    val trueBlack: Boolean = true,
    val probeTimeoutSec: Int = DEFAULT_PROBE_TIMEOUT_SEC,
    val extractorArgs: String = "",
    val notificationPromptShown: Boolean = false,
    val appUpdateAutoCheck: Boolean = true,
    val appUpdateLastCheck: Long = 0,
    val appUpdateSnoozedVersion: String = "",
    val appUpdateSnoozedUntil: Long = 0,
) {
    /**
     * Clamps numeric ranges and repairs inconsistent combinations. Idempotent. O(L) in the
     * length of the free-text fields.
     */
    fun validated(): Settings = copy(
        saveLocationType = if (saveLocationType == DestinationType.SAF_TREE && saveLocationUri.isNullOrBlank()) {
            DestinationType.MEDIASTORE
        } else {
            saveLocationType
        },
        maxParallel = maxParallel.coerceIn(MIN_PARALLEL, MAX_PARALLEL),
        speedLimitKbps = speedLimitKbps.coerceIn(0, MAX_SPEED_LIMIT_KBPS),
        probeTimeoutSec = probeTimeoutSec.coerceIn(MIN_PROBE_TIMEOUT_SEC, MAX_PROBE_TIMEOUT_SEC),
        engineLastCheck = engineLastCheck.coerceAtLeast(0),
        appUpdateLastCheck = appUpdateLastCheck.coerceAtLeast(0),
        appUpdateSnoozedUntil = appUpdateSnoozedUntil.coerceAtLeast(0),
        appUpdateSnoozedVersion = appUpdateSnoozedVersion.take(MAX_VERSION_LENGTH),
        subtitleLangs = subtitleLangs.take(MAX_TEXT_LENGTH),
        extractorArgs = extractorArgs.take(MAX_TEXT_LENGTH),
    )

    companion object {
        const val DEFAULT_PARALLEL = 2
        const val MIN_PARALLEL = 1
        const val MAX_PARALLEL = 4
        const val DEFAULT_PROBE_TIMEOUT_SEC = 45
        const val MIN_PROBE_TIMEOUT_SEC = 10
        const val MAX_PROBE_TIMEOUT_SEC = 120
        const val MAX_SPEED_LIMIT_KBPS = 1_000_000
        const val MAX_TEXT_LENGTH = 512
        const val MAX_VERSION_LENGTH = 64
    }
}
