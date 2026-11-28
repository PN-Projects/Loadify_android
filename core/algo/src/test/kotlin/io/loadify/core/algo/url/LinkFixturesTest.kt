package io.loadify.core.algo.url

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/** Every fixture resolves to the expected probe URL and kind. */
class LinkFixturesTest {

    private data class Fixture(
        val input: String,
        val expected: String,
        val kind: LinkKind?,
        val playlist: String?,
        val audio: Boolean,
    )

    private val fixtures: List<Fixture> by lazy {
        val text = requireNotNull(javaClass.getResource("/links.txt")) { "links.txt missing" }.readText()
        text.lines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { line ->
                val cols = line.split(" | ").map(String::trim)
                Fixture(
                    input = cols[0],
                    expected = cols[1],
                    kind = cols.getOrNull(2)?.let(LinkKind::valueOf),
                    playlist = cols.drop(3).firstOrNull { it.startsWith("playlist=") }?.removePrefix("playlist="),
                    audio = cols.drop(3).any { it == "audio" },
                )
            }
    }

    @Test
    fun `fixture file covers at least 60 variants`() {
        fixtures.size shouldBeGreaterThanOrEqual 60
    }

    @TestFactory
    fun fixtures(): List<DynamicTest> = fixtures.map { f ->
        DynamicTest.dynamicTest(f.input) {
            val urls = UrlExtractor.extract(f.input)
            if (f.expected == "INVALID") {
                urls.shouldBeEmpty()
            } else {
                val url = urls.firstOrNull()
                url shouldNotBe null
                val target = HostRules.rewrite(requireNotNull(url))
                target.probeUrl.toUrlString() shouldBe f.expected
                target.kind shouldBe f.kind
                target.playlistUrl?.toUrlString() shouldBe f.playlist
                target.preferAudio shouldBe f.audio
            }
        }
    }

    @Test
    fun `three urls in one paste are offered as a batch`() {
        val text = "a https://youtu.be/abcdefghijk b https://vimeo.com/1 c https://x.com/u/status/1 d"
        UrlExtractor.extract(text).size shouldBe 3
    }

    @Test
    fun `the same video pasted twice in different shapes is one link`() {
        val text = "https://youtu.be/abcdefghijk and https://www.youtube.com/watch?v=abcdefghijk&si=zz"
        UrlExtractor.extract(text).size shouldBe 1
    }

    @Test
    fun `redaction masks query values and tokens but keeps structure`() {
        Redactor.redactUrl("https://cdn.example.com/v.mp4?sig=abc&expire=123#frag") shouldBe
            "https://cdn.example.com/v.mp4?sig=…&expire=…"
        val text = "failed https://x.org/a?token=secret). key=" + "A".repeat(40)
        Redactor.redactText(text) shouldBe "failed https://x.org/a?token=…). key=[redacted]"
    }
}
