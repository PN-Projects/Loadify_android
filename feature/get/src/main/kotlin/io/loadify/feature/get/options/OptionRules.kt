package io.loadify.feature.get.options

import io.loadify.core.algo.media.QualityOption
import io.loadify.core.algo.progress.Formatters
import io.loadify.core.download.NetworkState
import io.loadify.core.model.media.AudioFormat
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.MediaInfo
import io.loadify.core.model.media.MediaKind
import io.loadify.core.model.media.QualityPreset
import io.loadify.core.model.media.SubtitleSelection
import io.loadify.core.model.media.VideoContainer
import io.loadify.core.model.settings.Settings
import java.util.Locale

/** One subtitle language on offer. [key] is unique even when a language has both kinds. */
data class SubtitleChoice(val key: String, val code: String, val label: String, val automatic: Boolean)

/**
 * The Options screen's decisions as pure functions, so the ViewModel
 * only wires state and every rule here is unit-tested without Android.
 */
internal object OptionRules {
    /** On mobile data, mention sizes above this. */
    const val MOBILE_DATA_HINT_BYTES = 200L * 1000 * 1000
    private const val ORIGINAL_SUFFIX = "-orig"

    /** Row size text: "148 MB", "~148 MB" (estimate) or "~" when nothing is known. */
    fun rowSize(bytes: Long?, estimate: Boolean): String = when {
        bytes == null -> "~"
        estimate -> "~" + Formatters.bytes(bytes)
        else -> Formatters.bytes(bytes)
    }

    /** "Download · 1080p · 148 MB" / "Download · M4A · ~4.1 MB" / "Download · 720p · size unknown". */
    fun buttonLabel(quality: String, bytes: Long?, estimate: Boolean, count: Int = 1): String {
        val size = if (bytes == null) "size unknown" else rowSize(bytes, estimate)
        val action = if (count > 1) "Download $count" else "Download"
        return "$action · $quality · $size"
    }

    /** The output container a video row really produces; unknown families use the user default. */
    fun containerOf(option: QualityOption, fallback: VideoContainer): VideoContainer =
        VideoContainer.entries.firstOrNull { it.label.equals(option.container, ignoreCase = true) } ?: fallback

    /** Selection for one probed item. */
    fun selection(option: QualityOption, settings: Settings, subtitles: SubtitleSelection?): FormatSelection =
        when (option.kind) {
            MediaKind.VIDEO -> FormatSelection(
                kind = MediaKind.VIDEO,
                qualityLabel = option.label,
                videoFormatId = option.videoFormatId,
                audioFormatId = option.audioFormatId,
                container = containerOf(option, settings.defaultVideoContainer),
                subtitles = subtitles,
                embedMetadata = settings.embedMetadata,
                embedThumbnail = settings.embedMetadata,
                estimatedBytes = option.sizeBytes,
            )

            MediaKind.AUDIO -> FormatSelection(
                kind = MediaKind.AUDIO,
                qualityLabel = option.label,
                audioFormatId = option.audioFormatId,
                audioFormat = option.audioFormat ?: settings.defaultAudioFormat,
                subtitles = subtitles?.copy(embed = false),
                embedMetadata = settings.embedMetadata,
                embedThumbnail = settings.embedMetadata,
                estimatedBytes = option.sizeBytes,
            )
        }

    /** Video presets offered for a playlist (formats are resolved per item at download time). */
    val videoPresets: List<QualityPreset> = QualityPreset.entries.filter { it != QualityPreset.AUDIO_ONLY }

    /** Audio outputs offered for a playlist, the user's default first. */
    fun audioPresets(default: AudioFormat): List<AudioFormat> =
        listOf(default) + AudioFormat.entries.filter { it != default }

    fun presetSelection(preset: QualityPreset, settings: Settings, subtitles: SubtitleSelection?) = FormatSelection(
        kind = MediaKind.VIDEO,
        qualityLabel = preset.label,
        presetMaxHeight = preset.maxHeight,
        container = settings.defaultVideoContainer,
        subtitles = subtitles,
        embedMetadata = settings.embedMetadata,
        embedThumbnail = settings.embedMetadata,
    )

    fun audioPresetSelection(format: AudioFormat, settings: Settings, subtitles: SubtitleSelection?) =
        FormatSelection(
            kind = MediaKind.AUDIO,
            qualityLabel = format.label,
            audioFormat = format,
            subtitles = subtitles?.copy(embed = false),
            embedMetadata = settings.embedMetadata,
            embedThumbnail = settings.embedMetadata,
        )

    /** Preferred subtitle languages: Settings, else the device language. Lowercase base codes. */
    fun preferredLanguages(settings: Settings, device: Locale = Locale.getDefault()): List<String> =
        settings.subtitleLangs.split(',', ' ').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            .ifEmpty { listOf(device.language.lowercase()) }

    /**
     * Languages on offer: every manual track, plus auto-generated ones that are either the
     * original-language track (`en-orig`) or a preferred language. Auto-translations into ~100
     * other languages are left out: they bury the useful choices. Preferred languages first.
     * O(t log t) for t tracks.
     */
    fun subtitleChoices(info: MediaInfo, preferred: List<String>): List<SubtitleChoice> {
        val rank = preferred.withIndex().associate { (i, code) -> code to i }
        fun order(code: String) = rank[baseOf(code)] ?: Int.MAX_VALUE
        val manual = info.subtitles.keys.map { SubtitleChoice("m:$it", it, labelOf(it, false), automatic = false) }
        val auto = info.automaticCaptions.keys
            .filter { it.endsWith(ORIGINAL_SUFFIX) || baseOf(it) in rank }
            .map { SubtitleChoice("a:$it", it, labelOf(it, true), automatic = true) }
        return (manual + auto).sortedWith(compareBy({ order(it.code) }, { it.automatic }, { it.label }))
    }

    /** Default ticks: per preferred language the manual track if any, else its auto track. */
    fun defaultSubtitles(choices: List<SubtitleChoice>, preferred: List<String>): Set<String> {
        val picked = preferred.mapNotNull { lang ->
            val matches = choices.filter { baseOf(it.code) == lang }
            (matches.firstOrNull { !it.automatic } ?: matches.firstOrNull())?.key
        }
        return picked.ifEmpty { listOfNotNull(choices.firstOrNull()?.key) }.toSet()
    }

    fun subtitleSelection(choices: List<SubtitleChoice>, selected: Set<String>, embed: Boolean): SubtitleSelection? {
        val chosen = choices.filter { it.key in selected }
        if (chosen.isEmpty()) return null
        return SubtitleSelection(
            languages = chosen.map { it.code }.distinct(),
            includeAutomatic = chosen.any { it.automatic },
            embed = embed,
        )
    }

    /** Mobile-data line under the button, or null on Wi-Fi / offline. */
    fun dataHint(network: NetworkState, wifiOnly: Boolean, bytes: Long?): String? = when {
        !network.connected || network.unmetered -> null

        wifiOnly -> "You're on mobile data. This starts on Wi-Fi (Settings → Wi-Fi only)."

        bytes != null && bytes > MOBILE_DATA_HINT_BYTES -> "You're on mobile data. This uses about ${Formatters.bytes(
            bytes,
        )}."

        else -> null
    }

    private fun baseOf(code: String): String = code.removeSuffix(ORIGINAL_SUFFIX).substringBefore('-').lowercase()

    private fun labelOf(code: String, automatic: Boolean): String {
        val tag = code.removeSuffix(ORIGINAL_SUFFIX)
        val name = Locale.forLanguageTag(tag).getDisplayName(Locale.getDefault()).takeIf { it.isNotBlank() } ?: code
        return if (automatic) "$name (auto)" else name
    }
}
