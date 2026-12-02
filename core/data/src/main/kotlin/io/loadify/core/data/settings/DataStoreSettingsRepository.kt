package io.loadify.core.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.outcomeOf
import io.loadify.core.model.settings.Settings
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * DataStore-backed settings. Reading is total: missing keys use defaults, unknown enum names fall
 * back to defaults, numbers are clamped by [Settings.validated], and an unreadable file emits
 * defaults (the file itself is replaced by the corruption handler in `DataModule`).
 */
internal class DataStoreSettingsRepository @Inject constructor(
    private val store: DataStore<Preferences>,
    private val logger: AppLogger,
) : SettingsRepository {

    override val settings: Flow<Settings> = store.data
        .catch { e ->
            if (e is IOException) {
                logger.warn(TAG, "settings unreadable, using defaults", e)
                emit(emptyPreferences())
            } else {
                throw e
            }
        }
        .map(::read)
        .distinctUntilChanged()

    override suspend fun update(transform: (Settings) -> Settings): Outcome<Settings, AppError> {
        var result = Settings()
        return outcomeOf({ AppError.Unknown(it, "settings write failed") }) {
            store.edit { prefs ->
                result = transform(read(prefs)).validated()
                write(prefs, result)
            }
            result
        }
    }

    internal companion object {
        private const val TAG = "Settings"
        val SAVE_LOCATION_TYPE = stringPreferencesKey("save_location_type")
        val SAVE_LOCATION_URI = stringPreferencesKey("save_location_uri")
        val ASK_EVERY_TIME = booleanPreferencesKey("ask_every_time")
        val FILENAME_TEMPLATE = stringPreferencesKey("filename_template")
        val DEFAULT_QUALITY = stringPreferencesKey("default_quality")
        val DEFAULT_VIDEO_CONTAINER = stringPreferencesKey("default_video_container")
        val DEFAULT_AUDIO_FORMAT = stringPreferencesKey("default_audio_format")
        val EMBED_METADATA = booleanPreferencesKey("embed_metadata")
        val SUBTITLE_LANGS = stringPreferencesKey("subtitle_langs")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val MAX_PARALLEL = intPreferencesKey("max_parallel")
        val SPEED_LIMIT_KBPS = intPreferencesKey("speed_limit_kbps")
        val TURBO_ARIA2C = booleanPreferencesKey("turbo_aria2c")
        val ENGINE_CHANNEL = stringPreferencesKey("engine_channel")
        val ENGINE_AUTO_CHECK = booleanPreferencesKey("engine_auto_check")
        val ENGINE_LAST_CHECK = longPreferencesKey("engine_last_check")
        val AUTO_RESUME = booleanPreferencesKey("auto_resume")
        val TRUE_BLACK = booleanPreferencesKey("true_black")
        val NOTIFICATION_PROMPT = booleanPreferencesKey("notification_prompt_shown")
        val APP_UPDATE_AUTO_CHECK = booleanPreferencesKey("app_update_auto_check")
        val APP_UPDATE_LAST_CHECK = longPreferencesKey("app_update_last_check")
        val APP_UPDATE_SNOOZED_VERSION = stringPreferencesKey("app_update_snoozed_version")
        val APP_UPDATE_SNOOZED_UNTIL = longPreferencesKey("app_update_snoozed_until")
        val PROBE_TIMEOUT_SEC = intPreferencesKey("probe_timeout_sec")
        val EXTRACTOR_ARGS = stringPreferencesKey("extractor_args")

        /**
         * Reads the raw stored value and keeps it only if it has the expected type. A key holding
         * another type (corrupt file or an older build) therefore reads as the default, and no
         * cast can throw: `as? T` with a reified type is a checked instance test.
         */
        private inline fun <reified T : Any> Preferences.getOr(key: Preferences.Key<T>, default: T): T =
            asMap()[key] as? T ?: default

        private inline fun <reified E : Enum<E>> Preferences.enumOr(key: Preferences.Key<String>, default: E): E {
            val name = getOr(key, default.name)
            return enumValues<E>().firstOrNull { it.name == name } ?: default
        }

        private fun Preferences.stringOrNull(key: Preferences.Key<String>): String? = asMap()[key] as? String

        /** Total mapping from stored preferences to a valid [Settings]. O(k) in the number of keys. */
        fun read(p: Preferences): Settings {
            val d = Settings()
            return Settings(
                saveLocationType = p.enumOr(SAVE_LOCATION_TYPE, d.saveLocationType),
                saveLocationUri = p.stringOrNull(SAVE_LOCATION_URI),
                askEveryTime = p.getOr(ASK_EVERY_TIME, d.askEveryTime),
                filenameTemplate = p.enumOr(FILENAME_TEMPLATE, d.filenameTemplate),
                defaultQuality = p.enumOr(DEFAULT_QUALITY, d.defaultQuality),
                defaultVideoContainer = p.enumOr(DEFAULT_VIDEO_CONTAINER, d.defaultVideoContainer),
                defaultAudioFormat = p.enumOr(DEFAULT_AUDIO_FORMAT, d.defaultAudioFormat),
                embedMetadata = p.getOr(EMBED_METADATA, d.embedMetadata),
                subtitleLangs = p.getOr(SUBTITLE_LANGS, d.subtitleLangs),
                wifiOnly = p.getOr(WIFI_ONLY, d.wifiOnly),
                maxParallel = p.getOr(MAX_PARALLEL, d.maxParallel),
                speedLimitKbps = p.getOr(SPEED_LIMIT_KBPS, d.speedLimitKbps),
                turboAria2c = p.getOr(TURBO_ARIA2C, d.turboAria2c),
                engineChannel = p.enumOr(ENGINE_CHANNEL, d.engineChannel),
                engineAutoCheck = p.getOr(ENGINE_AUTO_CHECK, d.engineAutoCheck),
                engineLastCheck = p.getOr(ENGINE_LAST_CHECK, d.engineLastCheck),
                autoResume = p.getOr(AUTO_RESUME, d.autoResume),
                trueBlack = p.getOr(TRUE_BLACK, d.trueBlack),
                notificationPromptShown = p.getOr(NOTIFICATION_PROMPT, d.notificationPromptShown),
                appUpdateAutoCheck = p.getOr(APP_UPDATE_AUTO_CHECK, d.appUpdateAutoCheck),
                appUpdateLastCheck = p.getOr(APP_UPDATE_LAST_CHECK, d.appUpdateLastCheck),
                appUpdateSnoozedVersion = p.getOr(APP_UPDATE_SNOOZED_VERSION, d.appUpdateSnoozedVersion),
                appUpdateSnoozedUntil = p.getOr(APP_UPDATE_SNOOZED_UNTIL, d.appUpdateSnoozedUntil),
                probeTimeoutSec = p.getOr(PROBE_TIMEOUT_SEC, d.probeTimeoutSec),
                extractorArgs = p.getOr(EXTRACTOR_ARGS, d.extractorArgs),
            ).validated()
        }

        fun write(p: MutablePreferences, s: Settings) {
            p[SAVE_LOCATION_TYPE] = s.saveLocationType.name
            val uri = s.saveLocationUri
            if (uri == null) p.remove(SAVE_LOCATION_URI) else p[SAVE_LOCATION_URI] = uri
            p[ASK_EVERY_TIME] = s.askEveryTime
            p[FILENAME_TEMPLATE] = s.filenameTemplate.name
            p[DEFAULT_QUALITY] = s.defaultQuality.name
            p[DEFAULT_VIDEO_CONTAINER] = s.defaultVideoContainer.name
            p[DEFAULT_AUDIO_FORMAT] = s.defaultAudioFormat.name
            p[EMBED_METADATA] = s.embedMetadata
            p[SUBTITLE_LANGS] = s.subtitleLangs
            p[WIFI_ONLY] = s.wifiOnly
            p[MAX_PARALLEL] = s.maxParallel
            p[SPEED_LIMIT_KBPS] = s.speedLimitKbps
            p[TURBO_ARIA2C] = s.turboAria2c
            p[ENGINE_CHANNEL] = s.engineChannel.name
            p[ENGINE_AUTO_CHECK] = s.engineAutoCheck
            p[ENGINE_LAST_CHECK] = s.engineLastCheck
            p[AUTO_RESUME] = s.autoResume
            p[TRUE_BLACK] = s.trueBlack
            p[NOTIFICATION_PROMPT] = s.notificationPromptShown
            p[APP_UPDATE_AUTO_CHECK] = s.appUpdateAutoCheck
            p[APP_UPDATE_LAST_CHECK] = s.appUpdateLastCheck
            p[APP_UPDATE_SNOOZED_VERSION] = s.appUpdateSnoozedVersion
            p[APP_UPDATE_SNOOZED_UNTIL] = s.appUpdateSnoozedUntil
            p[PROBE_TIMEOUT_SEC] = s.probeTimeoutSec
            p[EXTRACTOR_ARGS] = s.extractorArgs
        }
    }
}
