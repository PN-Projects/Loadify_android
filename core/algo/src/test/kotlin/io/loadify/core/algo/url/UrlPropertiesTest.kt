package io.loadify.core.algo.url

import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/** Property tests for URL normalisation and extraction. */
class UrlPropertiesTest {

    private val hosts = listOf(
        "youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be", "music.youtube.com",
        "instagram.com", "www.instagram.com", "x.com", "twitter.com", "www.tiktok.com", "vm.tiktok.com",
        "example.com", "www.example.org", "cdn.media.example.net", "reddit.com", "old.reddit.com",
    )
    private val segment = Arb.string(1..10, "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_")
    private val paramName = Arb.element(listOf("v", "list", "id", "a", "b", "page", "si", "utm_source", "fbclid", "x"))

    private val urlArb: Arb<WebUrl> = arbitrary { rs ->
        val segs = Arb.list(segment, 0..4).bind()
        val prefix = Arb.element(listOf("", "watch", "shorts", "reel", "p", "playlist", "@chan")).bind()
        val names = Arb.list(paramName, 0..5).bind().distinct()
        val params = names.map { QueryParam(it, segment.bind()) }
        WebUrl(
            scheme = Arb.element(listOf("http", "https")).bind(),
            host = Arb.element(hosts).bind(),
            port = null,
            path = "/" + (listOf(prefix).filter { it.isNotEmpty() } + segs).joinToString("/"),
            query = params,
            fragment = if (rs.random.nextBoolean()) "frag" else null,
        )
    }

    @Test
    fun `canonical key is idempotent`() = runTest {
        checkAll(2_000, urlArb) { url ->
            val key = UrlNormalizer.canonicalKey(url)
            UrlNormalizer.canonicalKey(key) shouldBe key
        }
    }

    @Test
    fun `canonical key ignores query parameter order`() = runTest {
        checkAll(2_000, urlArb) { url ->
            val shuffled = url.copy(query = url.query.reversed())
            UrlNormalizer.canonicalKey(shuffled) shouldBe UrlNormalizer.canonicalKey(url)
        }
    }

    @Test
    fun `rewrite is idempotent on its own output`() = runTest {
        checkAll(2_000, urlArb) { url ->
            val once = HostRules.rewrite(url).probeUrl
            HostRules.rewrite(once).probeUrl shouldBe once
        }
    }

    @Test
    fun `parsing round-trips through toUrlString`() = runTest {
        checkAll(2_000, urlArb) { url ->
            WebUrl.parse(url.toUrlString()) shouldBe url
        }
    }

    @Test
    fun `nothing throws on arbitrary input`() = runTest {
        checkAll(3_000, Arb.string(0..300)) { s ->
            UrlExtractor.extract(s)
            WebUrl.parse(s)?.let { UrlNormalizer.canonicalKey(it) }
            Redactor.redactText(s)
        }
    }

    @Test
    fun `extraction finds every url embedded in generated text`() = runTest {
        val filler = Arb.string(0..12, "abcdefghijklmnopqrstuvwxyz ,!\n")
        checkAll(1_000, Arb.list(urlArb, 1..5), filler, Arb.int(0..3)) { urls, words, punct ->
            val distinct = urls.distinctBy(UrlNormalizer::canonicalKey)
            val tail = listOf("", ".", ",", "!")[punct]
            val text = distinct.joinToString(" $words ") { it.copy(fragment = null).toUrlString() + tail }
            UrlExtractor.extract(text).map(UrlNormalizer::canonicalKey) shouldBe
                distinct.map(UrlNormalizer::canonicalKey)
        }
    }
}
