package io.loadify.core.engine.internal

import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import io.loadify.core.engine.ProbeData
import io.loadify.core.model.ErrorCode
import io.loadify.core.model.Outcome
import io.loadify.core.model.errorOrNull
import io.loadify.core.model.getOrNull
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ProbeJsonParserTest {

    private val single = """
        {"id":"abcdefghijk","title":"How a lens bends light","uploader":"Optics Atelier","duration":768.0,
         "extractor_key":"Youtube","webpage_url":"https://www.youtube.com/watch?v=abcdefghijk","live_status":"not_live",
         "thumbnails":[{"url":"https://i.ytimg.com/a.jpg","width":120},{"url":"https://i.ytimg.com/b.jpg","width":1280},
                       {"url":"https://i.ytimg.com/c.jpg","width":1920}],
         "formats":[
           {"format_id":"sb0","ext":"mhtml","vcodec":"none","acodec":"none"},
           {"format_id":"140","ext":"m4a","vcodec":"none","acodec":"mp4a.40.2","abr":129.5,"filesize":12400000,"protocol":"https"},
           {"format_id":"137","ext":"mp4","vcodec":"avc1.640028","acodec":"none","height":1080,"width":1920,"fps":30,"tbr":2500.1,"filesize_approx":135000000,"protocol":"https"},
           {"format_id":"18","ext":"mp4","vcodec":"avc1.42001E","acodec":"mp4a.40.2","height":360,"protocol":"https","url":"https://rr.example/18"}
         ],
         "subtitles":{"en":[{"ext":"vtt","name":"English"},{"ext":"srv3"}]},
         "automatic_captions":{"de":[{"ext":"vtt","name":"German"}],"live_chat":[{"ext":"json"}]}}
    """.trimIndent()

    @Test
    fun `single video maps metadata, formats, thumbnails and subtitles`() {
        val result = ProbeJsonParser.parse(single, "u").getOrNull()
        result.shouldBeInstanceOf<ProbeData.Single>()
        val info = result.info
        info.title shouldBe "How a lens bends light"
        info.durationSec shouldBe 768
        info.thumbnailUrl shouldBe "https://i.ytimg.com/b.jpg"
        info.formats.map { it.id } shouldBe listOf("140", "137", "18")
        info.formats.first { it.id == "137" }.filesizeApprox shouldBe 135_000_000
        info.subtitles.keys shouldBe setOf("en")
        info.subtitles.getValue("en").formats shouldBe listOf("vtt", "srv3")
        info.automaticCaptions.keys shouldBe setOf("de")
        info.directPlayableUrl shouldBe "https://rr.example/18"
    }

    @Test
    fun `flat playlist entries keep their urls`() {
        val json = """{"_type":"playlist","id":"PL1","title":"Mix","webpage_url":"https://www.youtube.com/playlist?list=PL1",
            "entries":[{"id":"a","title":"One","url":"https://www.youtube.com/watch?v=a","duration":61},
                       {"id":"b","title":"Two","url":"https://www.youtube.com/watch?v=b"}, null]}"""
        val playlist = ProbeJsonParser.parse(json, "u").getOrNull()
        playlist.shouldBeInstanceOf<ProbeData.Playlist>()
        playlist.info.entries shouldHaveSize 2
        playlist.info.entries[0].durationSec shouldBe 61
        playlist.info.entries[0].requiresPlaylistIndex shouldBe false
    }

    @Test
    fun `carousel slides without own url are addressed by source index, images skipped`() {
        val post = "https://www.instagram.com/p/C1/"
        val json = """{"_type":"playlist","id":"C1","title":"Post","webpage_url":"$post","entries":[
            {"id":"1","ext":"jpg","formats":[{"format_id":"0","ext":"jpg","vcodec":"none","acodec":"none"}]},
            {"id":"2","title":"Clip","webpage_url":"$post",
             "formats":[{"format_id":"v","ext":"mp4","vcodec":"h264","acodec":"aac"}]}]}"""
        val playlist = ProbeJsonParser.parse(json, post).getOrNull()
        playlist.shouldBeInstanceOf<ProbeData.Playlist>()
        playlist.info.entries shouldHaveSize 1
        playlist.info.entries[0].index shouldBe 2
        playlist.info.entries[0].requiresPlaylistIndex shouldBe true
        playlist.info.entries[0].url shouldBe post
    }

    @Test
    fun `typed failures for live, photo-only and empty results`() {
        ProbeJsonParser.parse("""{"id":"x","is_live":true,"formats":[]}""", "u").errorOrNull()?.code shouldBe
            ErrorCode.LIVE_UNSUPPORTED
        ProbeJsonParser.parse("""{"id":"x","live_status":"is_upcoming"}""", "u").errorOrNull()?.code shouldBe
            ErrorCode.LIVE_UNSUPPORTED
        ProbeJsonParser.parse("""{"id":"x","ext":"jpg","formats":[]}""", "u").errorOrNull()?.code shouldBe
            ErrorCode.PHOTO_ONLY
        ProbeJsonParser.parse("""{"_type":"playlist","entries":[{"ext":"jpg"},{"ext":"png"}]}""", "u")
            .errorOrNull()?.code shouldBe ErrorCode.PHOTO_ONLY
        ProbeJsonParser.parse("""{"id":"x","formats":[]}""", "u").errorOrNull()?.code shouldBe ErrorCode.NO_FORMATS
    }

    @Test
    fun `single-format results without a formats array use root fields`() {
        val json = """{"id":"video","title":"video","format_id":"mp4","ext":"mp4",
            "url":"https://cdn.x.org/video.mp4","filesize":1000}"""
        val info = (ProbeJsonParser.parse(json, "u").getOrNull() as ProbeData.Single).info
        info.formats.single().filesize shouldBe 1000
    }

    @Test
    fun `wrong types, huge strings and garbage never throw`() = runTest {
        val weird = """{"id":5,"title":"${"t".repeat(
            5_000,
        )}","duration":"12","formats":[{"format_id":1,"ext":"mp4","height":"720"}],"thumbnails":"nope"}"""
        val info = (ProbeJsonParser.parse(weird, "u").getOrNull() as ProbeData.Single).info
        info.title.length shouldBe 300
        info.durationSec shouldBe 12
        info.formats.single().height shouldBe 720
        checkAll(1_000, Arb.string(0..200)) { s ->
            val r = ProbeJsonParser.parse(s, "u")
            if (r is Outcome.Ok) r.value.shouldBeInstanceOf<ProbeData>()
        }
    }
}
