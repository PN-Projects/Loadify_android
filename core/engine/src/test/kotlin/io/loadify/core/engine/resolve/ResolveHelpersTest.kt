package io.loadify.core.engine.resolve

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.model.Outcome
import io.loadify.core.model.isOk
import java.io.File
import java.net.InetAddress
import java.net.UnknownHostException
import okhttp3.Dns
import org.junit.Test

class ResolveHelpersTest {

    @Test
    fun `retry profiles asset parses and resolves by host suffix with a cap of three`() {
        val profiles = (RetryProfiles.parse(File("src/main/assets/retry_profiles.json").readText()) as Outcome.Ok).value
        profiles.forHost("music.youtube.com").map { it.name } shouldBe
            listOf("youtube-tv", "youtube-mobile", "youtube-embedded-slow")
        profiles.forHost("www.instagram.com").map { it.name } shouldBe listOf("instagram-mobile-ua", "ipv4")
        profiles.forHost("unknown.example").map { it.name } shouldBe listOf("ipv4")
        profiles.forHost("x").all { p ->
            p.args.none { it.startsWith("--cookies") || it == "--no-check-certificates" }
        } shouldBe
            true
    }

    @Test
    fun `broken profile files are reported, not thrown`() {
        RetryProfiles.parse("{not json").isOk shouldBe false
        RetryProfiles.EMPTY.forHost("youtube.com") shouldBe emptyList()
    }

    @Test
    fun `direct media detection by extension and content type`() {
        val mp4 = requireNotNull(WebUrl.parse("https://x.org/a/b.MP4?sig=1"))
        val page = requireNotNull(WebUrl.parse("https://x.org/watch"))
        DirectMedia.hasMediaExtension(mp4) shouldBe true
        DirectMedia.hasMediaExtension(page) shouldBe false
        DirectMedia.isMediaResponse("audio/mpeg; charset=x", page) shouldBe true
        DirectMedia.isMediaResponse("application/vnd.apple.mpegurl", page) shouldBe true
        DirectMedia.isMediaResponse("application/octet-stream", mp4) shouldBe true
        DirectMedia.isMediaResponse("application/octet-stream", page) shouldBe false
        DirectMedia.isMediaResponse("text/html", mp4) shouldBe false
    }

    @Test
    fun `content-disposition filenames and safe percent decoding`() {
        DirectMedia.filenameFrom("attachment; filename*=UTF-8''r%C3%A9sum%C3%A9.mp3") shouldBe "résumé.mp3"
        DirectMedia.filenameFrom("inline; filename=\"../../etc/passwd\"") shouldBe "passwd"
        DirectMedia.filenameFrom(null) shouldBe null
        DirectMedia.decode("100%") shouldBe "100%"
        DirectMedia.decode("%zz%4") shouldBe "%zz%4"
    }

    @Test
    fun `safe dns refuses private, loopback and link-local answers`() {
        fun dns(vararg ips: String) = SafeDns(Dns { ips.map(InetAddress::getByName) })
        dns("93.184.216.34").lookup("example.com").size shouldBe 1
        listOf("127.0.0.1", "10.0.0.5", "192.168.1.1", "172.16.0.1", "169.254.1.1", "::1", "fd00::1").forEach { ip ->
            shouldThrow<UnknownHostException> { dns("93.184.216.34", ip).lookup("rebind.example") }
        }
    }
}
