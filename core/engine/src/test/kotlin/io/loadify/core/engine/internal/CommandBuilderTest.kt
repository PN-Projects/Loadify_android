package io.loadify.core.engine.internal

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainInOrder
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.orNull
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import io.loadify.core.engine.DownloadRequest
import io.loadify.core.engine.ProbeOptions
import io.loadify.core.model.media.AudioFormat
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.MediaKind
import io.loadify.core.model.media.SubtitleSelection
import io.loadify.core.model.media.VideoContainer
import io.loadify.core.model.settings.FilenameTemplate
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Test

class CommandBuilderTest {

    private val staging = File("/data/user/0/io.loadify/files/staging/uuid-1")

    private fun request(selection: FormatSelection, block: DownloadRequest.() -> DownloadRequest = { this }) =
        DownloadRequest(
            processId = "p1",
            url = "https://www.youtube.com/watch?v=abcdefghijk",
            selection = selection,
            stagingDir = staging,
            filenameTemplate = FilenameTemplate.TITLE,
        ).block()

    private val video1080 = FormatSelection(
        kind = MediaKind.VIDEO,
        qualityLabel = "1080p",
        videoFormatId = "137",
        audioFormatId = "140",
    )

    private fun List<String>.valueAfter(option: String): String? = indexOf(option).takeIf {
        it >= 0
    }?.let { getOrNull(it + 1) }

    @Test
    fun `explicit video and audio ids with fallbacks`() {
        val args = CommandBuilder.download(request(video1080))
        args.valueAfter("-f") shouldBe "137+140/137+bestaudio/137/best"
        args.valueAfter("--merge-output-format") shouldBe "mp4/mkv"
        args shouldNotContain "-S"
    }

    @Test
    fun `preset height prefers mp4-friendly codecs after resolution`() {
        val preset = FormatSelection(kind = MediaKind.VIDEO, qualityLabel = "720p", presetMaxHeight = 720)
        val args = CommandBuilder.download(request(preset))
        args.valueAfter("-f") shouldBe "bv*[height<=720]+ba/b[height<=720]/bv*+ba/b"
        args.valueAfter("-S") shouldBe "res:720,vcodec:h264,acodec:aac"
    }

    @Test
    fun `best preset has no sort and mkv container has no fallback`() {
        val best = FormatSelection(kind = MediaKind.VIDEO, qualityLabel = "Best", container = VideoContainer.MKV)
        val args = CommandBuilder.download(request(best))
        args.valueAfter("-f") shouldBe "bv*+ba/b"
        args shouldNotContain "-S"
        args.valueAfter("--merge-output-format") shouldBe "mkv"
    }

    @Test
    fun `format fallback ignores explicit ids`() {
        val args = CommandBuilder.download(request(video1080) { copy(formatFallback = true) })
        args.valueAfter("-f") shouldBe "bv*+ba/b"
    }

    @Test
    fun `audio m4a converts at best quality and embeds cover art`() {
        val audio = FormatSelection(kind = MediaKind.AUDIO, qualityLabel = "M4A", audioFormatId = "140")
        val args = CommandBuilder.download(request(audio))
        args.valueAfter("-f") shouldBe "140/ba/b"
        args shouldContainInOrder listOf("-x", "--audio-format", "m4a", "--audio-quality", "0")
        args shouldContain "--embed-thumbnail"
    }

    @Test
    fun `original audio extracts without conversion and without thumbnail`() {
        val original =
            FormatSelection(kind = MediaKind.AUDIO, qualityLabel = "Original", audioFormat = AudioFormat.ORIGINAL)
        val args = CommandBuilder.download(request(original))
        args shouldContain "-x"
        args shouldNotContain "--audio-format"
        args shouldNotContain "--embed-thumbnail"
    }

    @Test
    fun `simplified post-processing drops thumbnail and subtitle embedding`() {
        val withSubs = video1080.copy(
            subtitles = SubtitleSelection(listOf("en"), includeAutomatic = true, embed = true),
        )
        val normal = CommandBuilder.download(request(withSubs))
        normal shouldContain "--embed-subs"
        normal shouldContain "--embed-thumbnail"
        val simple = CommandBuilder.download(request(withSubs) { copy(simplifiedPostprocessing = true) })
        simple shouldNotContain "--embed-subs"
        simple shouldNotContain "--embed-thumbnail"
        simple shouldContain "--write-subs"
        simple shouldContain "--write-auto-subs"
    }

    @Test
    fun `unsafe subtitle language tokens are dropped`() {
        val subs = video1080.copy(subtitles = SubtitleSelection(listOf("en", "--exec rm", "de-DE"), false, false))
        CommandBuilder.download(request(subs)).valueAfter("--sub-langs") shouldBe "en,de-DE"
    }

    @Test
    fun `resume, staging paths, progress templates and limits`() {
        val args = CommandBuilder.download(request(video1080) { copy(speedLimitKbps = 500, turbo = true) })
        args shouldContain "--continue"
        args shouldContain "--no-playlist"
        args.valueAfter("--limit-rate") shouldBe "500K"
        args shouldContainInOrder listOf("--downloader", "libaria2c.so", "--downloader", "dash,m3u8:native")
        args shouldContainInOrder listOf("--paths", "home:${staging.absolutePath}")
        args.valueAfter("--print-to-file") shouldBe "after_move:filepath"
        args.count { it == "--progress-template" } shouldBe 2
    }

    @Test
    fun `carousel items are addressed by playlist index`() {
        val args = CommandBuilder.download(request(video1080) { copy(playlistItem = 3) })
        args.valueAfter("--playlist-items") shouldBe "3"
        args shouldNotContain "--no-playlist"
    }

    @Test
    fun `probe arguments`() {
        val args = CommandBuilder.probe(
            ProbeOptions(allowPlaylist = false, forceGeneric = true, extractorArgs = " youtube:x=y "),
        )
        args shouldContainInOrder listOf("-J", "--flat-playlist")
        args shouldContain "--no-playlist"
        args shouldContain "--force-generic-extractor"
        args.valueAfter("--extractor-args") shouldBe "youtube:x=y"
        args.last() shouldBe "--"
    }

    @Test
    fun `invariants hold for every combination`() = runTest {
        checkAll(
            1_000,
            Arb.enum<MediaKind>(),
            Arb.enum<VideoContainer>(),
            Arb.enum<AudioFormat>(),
            Arb.int(0..2160).orNull(),
            Arb.boolean(),
            Arb.list(Arb.string(0..8), 0..3),
            Arb.int(0..100_000),
        ) { kind, container, audio, height, simplified, langs, limit ->
            val selection = FormatSelection(
                kind = kind,
                qualityLabel = "q",
                presetMaxHeight = height,
                container = container,
                audioFormat = audio,
                subtitles = SubtitleSelection(langs, includeAutomatic = simplified, embed = !simplified),
            )
            val args = CommandBuilder.download(
                request(selection) {
                    copy(simplifiedPostprocessing = simplified, speedLimitKbps = limit)
                },
            )
            // URL goes after "--" (appended by the caller), so it can never be parsed as an option.
            args.last() shouldBe "--"
            args.count { it == "--" } shouldBe 1
            args.none { it.startsWith("--cookies") } shouldBe true
            args.contains("--continue") shouldBe true
            args.contains("-f") shouldBe true
        }
    }
}
