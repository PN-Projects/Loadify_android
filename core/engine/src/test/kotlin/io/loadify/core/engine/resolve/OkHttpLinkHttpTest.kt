package io.loadify.core.engine.resolve

import io.kotest.matchers.shouldBe
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.model.ErrorCode
import io.loadify.core.model.errorOrNull
import io.loadify.core.model.getOrNull
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Real sockets need real time: these tests use runBlocking, not virtual-time runTest. */
class OkHttpLinkHttpTest {
    private val server = MockWebServer()

    // Same settings as production (EngineModule) except that the local mock server is reachable.
    private val client = OkHttpClient.Builder()
        .cookieJar(CookieJar.NO_COOKIES)
        .followRedirects(false)
        .followSslRedirects(false)
        .dns(SafeDns(allowPrivate = true))
        .build()
    private val http = OkHttpLinkHttp(client, allowPrivateLiterals = true)

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    private fun url(path: String) = requireNotNull(WebUrl.parse(server.url(path).toString()))

    private fun redirect(to: String) = MockResponse.Builder().code(302).setHeader("Location", to).build()

    @Test
    fun `follows relative redirects to the final url and sends no cookies`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse.Builder().code(301).setHeader("Location", "/b").setHeader("Set-Cookie", "s=1").build(),
        )
        server.enqueue(redirect("/c"))
        server.enqueue(MockResponse.Builder().code(200).build())
        val final = http.followRedirects(url("/a")).getOrNull()
        final?.path shouldBe "/c"
        repeat(3) { server.takeRequest().headers["Cookie"] shouldBe null }
    }

    @Test
    fun `gives up after five hops`() = runBlocking<Unit> {
        repeat(7) { server.enqueue(redirect("/loop$it")) }
        http.followRedirects(url("/start")).errorOrNull()?.code shouldBe ErrorCode.UNKNOWN
    }

    @Test
    fun `HEAD rejected falls back to a ranged GET that reports the full size`() = runBlocking<Unit> {
        server.enqueue(MockResponse.Builder().code(405).build())
        server.enqueue(
            MockResponse.Builder().code(206)
                .setHeader("Content-Type", "video/mp4")
                .setHeader("Content-Range", "bytes 0-0/123456")
                .setHeader("Content-Disposition", "attachment; filename=\"clip.mp4\"")
                .body("x")
                .build(),
        )
        val head = http.head(url("/file")).getOrNull()
        head?.contentType shouldBe "video/mp4"
        head?.contentLength shouldBe 123_456
        head?.contentDisposition shouldBe "attachment; filename=\"clip.mp4\""
        server.takeRequest().method shouldBe "HEAD"
        val get = server.takeRequest()
        get.method shouldBe "GET"
        get.headers["Range"] shouldBe "bytes=0-0"
    }

    @Test
    fun `redirects to non-http schemes stop the walk at the last http url`() = runBlocking<Unit> {
        server.enqueue(redirect("ftp://example.com/x"))
        http.followRedirects(url("/a")).getOrNull()?.path shouldBe "/a"
    }

    @Test
    fun `private ip literals are refused in production mode`() = runBlocking<Unit> {
        val strict = OkHttpLinkHttp(client)
        strict.followRedirects(requireNotNull(WebUrl.parse("http://127.0.0.1:9/x"))).errorOrNull()?.code shouldBe
            ErrorCode.INVALID_INPUT
        strict.head(requireNotNull(WebUrl.parse("http://192.168.1.1/x"))).errorOrNull()?.code shouldBe
            ErrorCode.INVALID_INPUT
    }
}
