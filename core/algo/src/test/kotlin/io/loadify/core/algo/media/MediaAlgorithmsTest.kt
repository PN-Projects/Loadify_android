package io.loadify.core.algo.media

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.orNull
import io.kotest.property.checkAll
import io.loadify.core.model.media.AudioFormat
import io.loadify.core.model.media.QualityPreset
import io.loadify.core.model.media.RawFormat
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class MediaAlgorithmsTest {

    @Suppress("LongParameterList")
    private fun v(
        id: String,
        h: Int,
        ext: String = "mp4",
        vcodec: String = "avc1.640028",
        tbr: Double = 1000.0,
        size: Long? = null,
        fps: Double = 30.0,
        w: Int? = null,
    ) = RawFormat(
        id, ext, vcodec = vcodec, acodec = "none", width = w, height = h, fps = fps, tbr = tbr, filesize = size,
    )

    private fun a(id: String, ext: String, acodec: String, abr: Double, size: Long? = null) =
        RawFormat(id, ext, vcodec = "none", acodec = acodec, abr = abr, tbr = abr, filesize = size)

    private val youtube = listOf(
        RawFormat("sb0", "mhtml", vcodec = "none", acodec = "none"),
        a("140", "m4a", "mp4a.40.2", 129.0, 12_000_000),
        a("251", "webm", "opus", 160.0, 13_000_000),
        v("137", 1080, size = 135_000_000, tbr = 2500.0),
        v("248", 1080, ext = "webm", vcodec = "vp9", size = 120_000_000, tbr = 2200.0),
        v("136", 720, size = 60_000_000),
        v("313", 2160, ext = "webm", vcodec = "vp9", size = 400_000_000, tbr = 15000.0),
        v("299", 1080, fps = 60.0, size = 200_000_000, tbr = 4000.0),
        RawFormat(
            "18",
            "mp4",
            vcodec = "avc1.42001E",
            acodec = "mp4a.40.2",
            height = 360,
            tbr = 500.0,
            filesize = 20_000_000,
        ),
    )

    @Test
    fun `preset estimates scale with duration and quality, unknown duration gives none`() {
        PresetEstimate.bytes(600, QualityPreset.P1080) shouldBe 337_500_000L
        PresetEstimate.bytes(600, QualityPreset.AUDIO_ONLY) shouldBe 12_000_000L
        PresetEstimate.bytes(null, QualityPreset.P720) shouldBe null
        PresetEstimate.bytes(0, QualityPreset.P720) shouldBe null
        val ordered = QualityPreset.entries.filter { it.maxHeight != null }.map { PresetEstimate.kbps(it) }
        ordered shouldBe ordered.sortedDescending()
    }

    @Test
    fun `audio rows show the kept bitrate, and say when they convert`() {
        val audio = QualityLadder.build(youtube, durationSec = 768).audio.associate { it.label to it.detail }
        audio["Original"] shouldBe "160 kbps"
        audio["M4A"] shouldBe "129 kbps"
        audio["Opus"] shouldBe "160 kbps"
        audio["MP3"] shouldBe "~245 kbps · converted"
        val muxedOnly = listOf(RawFormat("18", "mp4", vcodec = "avc1", acodec = "mp4a.40.2", height = 360, abr = 96.0))
        QualityLadder.build(muxedOnly, 60).audio.first { it.label == "M4A" }.detail shouldBe "Converted"
    }

    @Test
    fun `ladder has one row per rung, highest first, mp4 paired with aac`() {
        val ladder = QualityLadder.build(youtube, durationSec = 768)
        ladder.video.map { it.label } shouldContainExactly listOf("2160p", "1080p", "720p", "360p")
        val p1080 = ladder.video[1]
        // 60 fps outranks 30 fps at the same height; H.264 MP4 pairs with the AAC stream.
        p1080.videoFormatId shouldBe "299"
        p1080.audioFormatId shouldBe "140"
        p1080.sizeBytes shouldBe 212_000_000
        p1080.badge shouldBe "FHD"
        ladder.video[0].audioFormatId shouldBe "251"
        ladder.video.last().audioFormatId shouldBe null
        ladder.moreVideo.map { it.videoFormatId }.toSet() shouldBe setOf("137", "248")
        ladder.audio.map { it.audioFormat } shouldBe
            listOf(AudioFormat.ORIGINAL, AudioFormat.M4A, AudioFormat.MP3, AudioFormat.OPUS)
        ladder.audio[1].audioFormatId shouldBe "140"
        ladder.audio[3].audioFormatId shouldBe "251"
    }

    @Test
    fun `vertical videos are labelled by their short side`() {
        val ladder = QualityLadder.build(listOf(v("1", 1920, w = 1080), a("a", "m4a", "mp4a", 128.0)), 30)
        ladder.video.single().label shouldBe "1080p"
    }

    @Test
    fun `missing sizes are estimated from bitrate and flagged`() {
        val ladder = QualityLadder.build(listOf(v("1", 720, tbr = 1000.0)), durationSec = 10)
        ladder.video.single().sizeBytes shouldBe 1_250_000
        ladder.video.single().isEstimate shouldBe true
    }

    @Test
    fun `direct files without heights get one original row`() {
        val direct = RawFormat("direct", "mp4", filesize = 5_000)
        val ladder = QualityLadder.build(listOf(direct), null)
        ladder.video.single().label shouldBe "Original"
        ladder.video.single().sizeBytes shouldBe 5_000
    }

    @Test
    fun `default index picks the highest rung not above the preset`() {
        val ladder = QualityLadder.build(youtube, 768)
        ladder.defaultVideoIndex(QualityPreset.P1080) shouldBe 1
        ladder.defaultVideoIndex(QualityPreset.P1440) shouldBe 1
        ladder.defaultVideoIndex(QualityPreset.BEST) shouldBe 0
        ladder.defaultVideoIndex(QualityPreset.P480) shouldBe 3
        ladder.defaultVideoIndex(QualityPreset.P360) shouldBe 3
        QualityLadder(emptyList(), emptyList(), emptyList()).defaultVideoIndex(QualityPreset.P720) shouldBe 0
    }

    private val formatArb: Arb<RawFormat> = arbitrary {
        val isAudio = Arb.int(0..3).bind() == 0
        val id = Arb.int(0..10_000).bind().toString()
        if (isAudio) {
            a(
                id,
                Arb.element(listOf("m4a", "webm")).bind(),
                Arb.element(listOf("mp4a.40.2", "opus")).bind(),
                Arb.int(32..320).bind().toDouble(),
                Arb.long(1L..50_000_000L).orNull().bind(),
            )
        } else {
            v(
                id,
                Arb.element(listOf(144, 240, 360, 480, 720, 1080, 1440, 2160, 1072, 4320)).bind(),
                ext = Arb.element(listOf("mp4", "webm")).bind(),
                vcodec = Arb.element(listOf("avc1", "vp9", "av01")).bind(),
                tbr = Arb.int(100..20_000).bind().toDouble(),
                size = Arb.long(1L..900_000_000L).orNull().bind(),
                fps = Arb.element(listOf(24.0, 30.0, 60.0)).bind(),
            )
        }
    }

    @Test
    fun `ladder invariants on random format lists`() = runTest {
        checkAll(1_000, Arb.list(formatArb, 0..40)) { formats ->
            val ladder = QualityLadder.build(formats, 300)
            val heights = ladder.video.mapNotNull { it.height }
            heights shouldBe heights.sortedDescending()
            heights.toSet().size shouldBe heights.size
            heights.all { it in FormatTraits.STANDARD_HEIGHTS } shouldBe true
            val ids = formats.map { it.id }.toSet()
            (ladder.video + ladder.moreVideo).all { it.videoFormatId == null || it.videoFormatId in ids } shouldBe true
        }
    }

    // --- A3 ---

    private fun bruteForce(
        videos: List<BudgetPairing.Candidate>,
        audios: List<BudgetPairing.Candidate>,
        budget: Long,
    ): Pair<Long, Long>? {
        var best: Pair<Long, Long>? = null
        for (x in videos) {
            for (y in audios) {
                val size = x.size + y.size
                val score = x.score + y.score
                if (size <= budget &&
                    (best == null || score > best.first || (score == best.first && size < best.second))
                ) {
                    best = score to size
                }
            }
        }
        return best
    }

    @Test
    fun `best pair matches the O(V·A) brute force`() = runTest {
        val cand =
            arbitrary {
                BudgetPairing.Candidate(
                    Arb.int(0..999).bind().toString(),
                    Arb.long(0L..1_000L).bind(),
                    Arb.long(0L..5_000L).bind(),
                )
            }
        checkAll(2_000, Arb.list(cand, 0..30), Arb.list(cand, 0..30), Arb.long(-10L..2_200L)) {
                videos,
                audios,
                budget,
            ->
            val pair = BudgetPairing.bestPair(videos, audios, budget)
            val expected = bruteForce(videos, audios, budget)
            (pair?.let { it.score to it.size }) shouldBe expected
        }
    }

    @Test
    fun `upper bound`() {
        val sizes = longArrayOf(1, 3, 3, 7)
        BudgetPairing.upperBound(sizes, 0) shouldBe 0
        BudgetPairing.upperBound(sizes, 3) shouldBe 3
        BudgetPairing.upperBound(sizes, 9) shouldBe 4
    }

    @Test
    fun `score orders by height then fps then codec`() {
        (FormatTraits.score(v("a", 1080, fps = 60.0)) > FormatTraits.score(v("b", 1080))) shouldBe true
        (FormatTraits.score(v("c", 1080)) > FormatTraits.score(v("d", 720, fps = 60.0, tbr = 20_000.0))) shouldBe true
        FormatTraits.rungFor(1072) shouldBe 1080
        FormatTraits.badgeFor(2160) shouldBe "4K"
        FormatTraits.badgeFor(1440) shouldBe null
        FormatTraits.badgeFor(480) shouldBe "SD"
        FormatTraits.badgeFor(240) shouldBe null
    }
}
