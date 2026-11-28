package io.loadify.core.algo.media

import io.loadify.core.model.media.AudioFormat
import io.loadify.core.model.media.MediaKind
import io.loadify.core.model.media.QualityPreset
import io.loadify.core.model.media.RawFormat

/**
 * The Options screen's quality choices.
 *
 * @property video one row per standard height present, highest first.
 * @property moreVideo remaining distinct formats ("More formats": codec / fps variants).
 * @property audio Original, M4A, MP3, Opus (those that can be produced).
 */
data class QualityLadder(
    val video: List<QualityOption>,
    val moreVideo: List<QualityOption>,
    val audio: List<QualityOption>,
) {
    /**
     * Row matching the user's default quality: the highest rung not above the preset, else the
     * lowest rung. Binary search over the descending ladder: O(log n).
     */
    fun defaultVideoIndex(preset: QualityPreset): Int {
        val cap = preset.maxHeight ?: return 0
        if (video.isEmpty()) return 0
        var lo = 0
        var hi = video.size - 1
        var found = video.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val height = video[mid].height ?: 0
            if (height <= cap) {
                found = mid
                hi = mid - 1
            } else {
                lo = mid + 1
            }
        }
        return found
    }

    companion object {
        private const val MP3_V0_KBPS = 245.0
        private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "mhtml")

        private data class Key(val rung: Int, val fps: Int, val container: String, val codec: FormatTraits.Codec)

        /**
         * Builds the ladder in O(n log n): one classification pass, one hash-map de-duplication
         * pass keyed by (rung, fps bucket, container, codec), one sort, one scan.
         */
        fun build(formats: List<RawFormat>, durationSec: Long?): QualityLadder {
            val usable = formats.filterNot { it.id.startsWith("sb") || it.ext.lowercase() in IMAGE_EXTS }
            val audioOnly = usable.filter { it.isAudioOnly }
            val visual = usable.filter { !it.isAudioOnly && FormatTraits.shortSide(it) != null && it.vcodec != "none" }

            val bestAac = audioOnly.filter(FormatTraits::isAacAudio).maxWithOrNull(audioOrder)
            val bestAny = audioOnly.maxWithOrNull(audioOrder)

            val deduped = HashMap<Key, RawFormat>(visual.size * 2)
            for (f in visual) {
                val key = Key(
                    rung = FormatTraits.rungFor(requireNotNull(FormatTraits.shortSide(f))),
                    fps = FormatTraits.fpsBucket(f.fps),
                    container = FormatTraits.containerFamily(f.ext),
                    codec = FormatTraits.codecOf(f.vcodec),
                )
                val current = deduped[key]
                if (current == null || videoTieBreak.compare(f, current) > 0) deduped[key] = f
            }
            val sorted = deduped.values.sortedWith(ladderOrder)

            val seenRungs = HashSet<Int>()
            val ladder = ArrayList<QualityOption>()
            val more = ArrayList<QualityOption>()
            for (f in sorted) {
                val option = videoOption(f, pairFor(f, bestAac, bestAny), durationSec)
                if (seenRungs.add(option.height ?: 0)) ladder += option else more += option
            }
            if (ladder.isEmpty()) originalOption(usable, durationSec)?.let(ladder::add)

            return QualityLadder(ladder, more, audioOptions(audioOnly, bestAac, bestAny, usable, durationSec))
        }

        /** Highest audio bitrate first; then known size; then AAC. */
        private val audioOrder: Comparator<RawFormat> = compareBy<RawFormat> { it.abr ?: it.tbr ?: 0.0 }
            .thenBy { it.filesize != null }
            .thenBy { FormatTraits.isAacAudio(it) }

        /** Within one de-dup key: greatest bitrate, then known size, then H.264. */
        private val videoTieBreak: Comparator<RawFormat> = compareBy<RawFormat> { it.tbr ?: 0.0 }
            .thenBy { it.filesize != null }
            .thenBy { FormatTraits.codecOf(it.vcodec) == FormatTraits.Codec.AVC }

        /** Ladder order: (height desc, fps desc, compatibility, tbr desc). */
        private val ladderOrder: Comparator<RawFormat> = compareByDescending<RawFormat> {
            FormatTraits.rungFor(requireNotNull(FormatTraits.shortSide(it)))
        }
            .thenByDescending { FormatTraits.fpsBucket(it.fps) }
            .thenBy(FormatTraits::compatibilityRank)
            .thenByDescending { it.tbr ?: 0.0 }

        /** MP4 video pairs with AAC so it stays playable everywhere; otherwise the best audio. */
        private fun pairFor(video: RawFormat, bestAac: RawFormat?, bestAny: RawFormat?): RawFormat? = when {
            !video.isVideoOnly -> null
            FormatTraits.containerFamily(video.ext) == "mp4" -> bestAac ?: bestAny
            else -> bestAny ?: bestAac
        }

        private fun videoOption(v: RawFormat, audio: RawFormat?, durationSec: Long?): QualityOption {
            val rung = FormatTraits.rungFor(requireNotNull(FormatTraits.shortSide(v)))
            val fps = v.fps?.toInt()
            val videoSize = SizeEstimate.of(v, durationSec)
            val audioSize = audio?.let { SizeEstimate.of(it, durationSec) }
            val total = when {
                videoSize == null -> null
                audio == null -> videoSize
                audioSize == null -> videoSize.copy(isEstimate = true)
                else -> videoSize + audioSize
            }
            val container = FormatTraits.containerFamily(v.ext).let { if (it == "mp4") "MP4" else it.uppercase() }
            val detail = listOfNotNull(
                FormatTraits.codecOf(v.vcodec).name.lowercase(),
                fps?.let { "${it}fps" },
                v.tbr?.let { "${it.toInt()} kbps" },
            ).joinToString(" · ")
            return QualityOption(
                key = "v:${v.id}+${audio?.id.orEmpty()}",
                kind = MediaKind.VIDEO,
                label = "${rung}p",
                height = rung,
                fps = fps,
                container = container,
                badge = FormatTraits.badgeFor(rung),
                videoFormatId = v.id,
                audioFormatId = audio?.id,
                sizeBytes = total?.bytes,
                isEstimate = total?.isEstimate ?: true,
                detail = detail,
            )
        }

        /** Direct files and height-less sources: one "Original" row that downloads as-is. */
        private fun originalOption(usable: List<RawFormat>, durationSec: Long?): QualityOption? {
            val best = usable.filterNot { it.isAudioOnly }.maxByOrNull { it.filesize ?: it.filesizeApprox ?: 0L }
                ?: return null
            val size = SizeEstimate.of(best, durationSec)
            return QualityOption(
                key = "v:original",
                kind = MediaKind.VIDEO,
                label = "Original",
                height = null,
                fps = null,
                container = best.ext.uppercase(),
                badge = null,
                videoFormatId = null,
                audioFormatId = null,
                sizeBytes = size?.bytes,
                isEstimate = size?.isEstimate ?: true,
                detail = best.formatNote.orEmpty(),
            )
        }

        private fun audioOptions(
            audioOnly: List<RawFormat>,
            bestAac: RawFormat?,
            bestAny: RawFormat?,
            usable: List<RawFormat>,
            durationSec: Long?,
        ): List<QualityOption> {
            val source = audioSource(bestAny, usable) ?: return emptyList()
            val sourceSize = if (bestAny == null) {
                // Extracted from a muxed stream: only its audio bitrate predicts the result.
                SizeEstimate.fromBitrate(source.abr, durationSec)
            } else {
                SizeEstimate.of(source, durationSec)
            }
            val converted = sourceSize?.copy(isEstimate = true)
            val bestOpus = audioOnly.filter(FormatTraits::isOpusAudio).maxWithOrNull(audioOrder)
            val m4aSize = bestAac?.let { SizeEstimate.of(it, durationSec) } ?: converted
            val opusSize = bestOpus?.let { SizeEstimate.of(it, durationSec) } ?: converted
            val mp3Size = SizeEstimate.fromBitrate(MP3_V0_KBPS, durationSec)
            return listOf(
                audioRow(AudioFormat.ORIGINAL, bestAny, bestAny, source, sourceSize, source.ext.uppercase()),
                audioRow(AudioFormat.M4A, bestAac, bestAny, source, m4aSize, "M4A"),
                audioRow(AudioFormat.MP3, null, bestAny, source, mp3Size, "MP3"),
                audioRow(AudioFormat.OPUS, bestOpus, bestAny, source, opusSize, "Opus"),
            )
        }

        /**
         * Bitrate of the stream that is kept as-is; for a converted output, say so instead of
         * showing the source's bitrate (MP3 is encoded at V0, about 245 kbps).
         */
        private fun audioDetail(format: AudioFormat, native: RawFormat?, source: RawFormat): String {
            val kept = native ?: source.takeIf { format == AudioFormat.ORIGINAL }
            return when {
                kept != null -> kept.abr?.let { "${it.toInt()} kbps" }.orEmpty()
                format == AudioFormat.MP3 -> "~${MP3_V0_KBPS.toInt()} kbps · converted"
                else -> "Converted"
            }
        }

        /** Best separate audio stream, else the best muxed stream audio can be extracted from. */
        private fun audioSource(bestAny: RawFormat?, usable: List<RawFormat>): RawFormat? =
            bestAny
                ?: usable.filter { it.acodec != null && it.acodec != "none" }.maxByOrNull { it.abr ?: it.tbr ?: 0.0 }

        private fun audioRow(
            format: AudioFormat,
            native: RawFormat?,
            bestAny: RawFormat?,
            source: RawFormat,
            size: SizeEstimate?,
            container: String,
        ) = QualityOption(
            key = "a:${format.name}",
            kind = MediaKind.AUDIO,
            label = format.label,
            height = null,
            fps = null,
            container = container,
            badge = null,
            videoFormatId = null,
            audioFormatId = (native ?: bestAny)?.id,
            sizeBytes = size?.bytes,
            isEstimate = size?.isEstimate ?: true,
            detail = audioDetail(format, native, source),
            audioFormat = format,
        )
    }
}
