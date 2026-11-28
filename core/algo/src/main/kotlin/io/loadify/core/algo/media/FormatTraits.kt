package io.loadify.core.algo.media

import io.loadify.core.model.media.RawFormat

/**
 * Derived, comparable facts about a [RawFormat] used by the ladder (A2) and pairing (A3).
 * Everything is O(1) per format.
 */
internal object FormatTraits {
    private const val RUNG_4K = 2160
    private const val RUNG_QHD = 1440
    private const val RUNG_FHD = 1080
    private const val RUNG_HD = 720
    private const val RUNG_SD = 360
    private const val HIGH_FPS_BUCKET = 60
    private const val RANK_AVC_MP4 = 0
    private const val RANK_MP4 = 1
    private const val RANK_VP9 = 2
    private const val RANK_OTHER = 3
    val STANDARD_HEIGHTS = intArrayOf(RUNG_4K, RUNG_QHD, RUNG_FHD, RUNG_HD, 480, RUNG_SD, 240, 144)
    private const val HIGH_FPS = 30
    private const val TBR_CAP = 20_000.0
    private const val HEIGHT_WEIGHT = 1_000L
    private const val FPS_WEIGHT = 10L
    private const val TBR_DIVISOR = 10
    private const val AVC_BONUS = 50L
    private const val VP9_BONUS = 30L
    private const val AV1_BONUS = 20L

    enum class Codec { AVC, HEVC, VP9, AV1, OTHER }

    fun codecOf(vcodec: String?): Codec {
        val c = vcodec?.lowercase().orEmpty()
        return when {
            c.startsWith("avc") || c.startsWith("h264") -> Codec.AVC
            c.startsWith("hev") || c.startsWith("hvc") || c.startsWith("h265") -> Codec.HEVC
            c.startsWith("vp9") || c.startsWith("vp09") -> Codec.VP9
            c.startsWith("av01") || c.startsWith("av1") -> Codec.AV1
            else -> Codec.OTHER
        }
    }

    fun containerFamily(ext: String): String = when (ext.lowercase()) {
        "mp4", "m4v", "mov" -> "mp4"
        "m4a", "aac" -> "m4a"
        "webm", "weba" -> "webm"
        else -> ext.lowercase()
    }

    /** 0 is most compatible (H.264 in MP4 plays everywhere), larger is less. */
    fun compatibilityRank(f: RawFormat): Int {
        val codec = codecOf(f.vcodec)
        val mp4 = containerFamily(f.ext) == "mp4"
        return when {
            codec == Codec.AVC && mp4 -> RANK_AVC_MP4
            mp4 -> RANK_MP4
            codec == Codec.VP9 -> RANK_VP9
            else -> RANK_OTHER
        }
    }

    fun isAacAudio(f: RawFormat): Boolean =
        f.acodec?.lowercase()?.startsWith("mp4a") == true || containerFamily(f.ext) == "m4a"

    fun isOpusAudio(f: RawFormat): Boolean = f.acodec?.lowercase()?.startsWith("opus") == true

    fun fpsBucket(fps: Double?): Int = if ((fps ?: 0.0) > HIGH_FPS) HIGH_FPS_BUCKET else HIGH_FPS

    /**
     * The "p" number shown to users. Vertical videos (Shorts, Reels) report e.g. 1080×1920, which
     * is "1080p", so the short side is used when both dimensions are known.
     */
    fun shortSide(f: RawFormat): Int? {
        val w = f.width
        val h = f.height
        val bothKnown = (w ?: 0) > 0 && (h ?: 0) > 0
        return if (bothKnown) minOf(requireNotNull(w), requireNotNull(h)) else h
    }

    /** Nearest standard rung (ties go to the lower rung). O(r) with r = 8 rungs. */
    fun rungFor(shortSide: Int): Int = STANDARD_HEIGHTS.minWith(
        compareBy<Int> { kotlin.math.abs(it - shortSide) }.thenBy { it },
    )

    fun badgeFor(rung: Int): String? = when {
        rung >= RUNG_4K -> "4K"
        rung == RUNG_QHD -> null
        rung >= RUNG_FHD -> "FHD"
        rung >= RUNG_HD -> "HD"
        rung >= RUNG_SD -> "SD"
        else -> null
    }

    /**
     * `height·1000 + fps·10 + codecBonus + min(tbr, cap)/10`. Defined once; used for
     * video ranking and budget pairing. Audio formats score by bitrate only.
     */
    fun score(f: RawFormat): Long {
        val codecBonus = when (codecOf(f.vcodec)) {
            Codec.AVC -> AVC_BONUS
            Codec.VP9 -> VP9_BONUS
            Codec.AV1 -> AV1_BONUS
            Codec.HEVC, Codec.OTHER -> 0L
        }
        val tbr = (f.tbr ?: f.abr ?: 0.0).coerceIn(0.0, TBR_CAP)
        val height = (shortSide(f) ?: 0).toLong()
        val fps = (f.fps ?: 0.0).toLong()
        return height * HEIGHT_WEIGHT + fps * FPS_WEIGHT + codecBonus + (tbr / TBR_DIVISOR).toLong()
    }
}
