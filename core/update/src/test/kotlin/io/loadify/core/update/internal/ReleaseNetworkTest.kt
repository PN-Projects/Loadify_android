package io.loadify.core.update.internal

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.loadify.core.model.AppError
import io.loadify.core.model.errorOrNull
import io.loadify.core.model.getOrNull
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** GitHub metadata parsing, the HTTP source, the host allow-list and the resumable downloader. */
class ReleaseNetworkTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val server = MockWebServer()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    private val hex = "c".repeat(64)

    private fun releaseJson(extra: String = "") = """{"tag_name":"v1.2.0","html_url":"https://github.com/o/r/releases/tag/v1.2.0",
        "body":"Fixes","draft":false,"prerelease":false$extra,"assets":[
        {"name":"Loadify-1.2.0-x86_64.apk","browser_download_url":"https://github.com/o/r/a.apk","size":10,
         "digest":"sha256:$hex"},
        {"name":"no-size.apk","browser_download_url":"https://github.com/o/r/b.apk"},
        {"name":"plain-http.apk","browser_download_url":"http://github.com/o/r/c.apk","size":5},
        {"name":"SHA256SUMS.txt","browser_download_url":"https://github.com/o/r/SHA256SUMS.txt","size":90}]}"""

    // --- LatestRelease.parse ---

    @Test
    fun `parses a release and drops unusable assets`() {
        val release = LatestRelease.parse(releaseJson()).getOrNull()
        release?.tag shouldBe "v1.2.0"
        release?.notes shouldBe "Fixes"
        release?.assets?.map { it.name } shouldBe listOf("Loadify-1.2.0-x86_64.apk", "SHA256SUMS.txt")
        release?.assets?.first()?.digest shouldBe "sha256:$hex"
    }

    @Test
    fun `refuses drafts, pre-releases and junk`() {
        LatestRelease.parse(releaseJson().replace("\"draft\":false", "\"draft\":true")).errorOrNull()
            .shouldBeInstanceOf<AppError.UpdateCheckFailed>()
        LatestRelease.parse(releaseJson().replace("\"prerelease\":false", "\"prerelease\":true")).errorOrNull()
            .shouldBeInstanceOf<AppError.UpdateCheckFailed>()
        listOf("not json", "[]", "{}", """{"tag_name":"v1.0.0"}""", """{"tag_name":"","html_url":"https://x"}""")
            .forEach { LatestRelease.parse(it).errorOrNull().shouldBeInstanceOf<AppError.UpdateCheckFailed>() }
    }

    @Test
    fun `caps release notes`() {
        val long = "n".repeat(10_000)
        LatestRelease.parse(releaseJson().replace("\"Fixes\"", "\"$long\"")).getOrNull()?.notes?.length shouldBe 4_000
    }

    // --- GitHubReleaseSource ---

    private fun source() = GitHubReleaseSource(
        OkHttpClient(),
        repo = "o/r",
        userAgent = "Loadify-Android/1.0.0",
        apiBase = server.url("").toString().trimEnd('/'),
    )

    @Test
    fun `asks the latest-release endpoint with GitHub headers`() = runTest {
        server.enqueue(MockResponse.Builder().body(releaseJson()).build())
        source().latest().getOrNull()?.tag shouldBe "v1.2.0"
        val request = server.takeRequest()
        request.url.encodedPath shouldBe "/repos/o/r/releases/latest"
        request.headers["Accept"] shouldBe "application/vnd.github+json"
        request.headers["User-Agent"] shouldBe "Loadify-Android/1.0.0"
        request.headers["Cookie"].shouldBeNull()
    }

    @Test
    fun `no release yet is not an error`() = runTest {
        server.enqueue(MockResponse.Builder().code(404).build())
        source().latest() shouldBe io.loadify.core.model.Outcome.Ok(null)
    }

    @Test
    fun `rate limit and server errors are typed`() = runTest {
        server.enqueue(MockResponse.Builder().code(403).build())
        val limited = source().latest().errorOrNull()
        limited.shouldBeInstanceOf<AppError.UpdateCheckFailed>()
        limited.detail.orEmpty() shouldContain "rate limit"
        server.enqueue(MockResponse.Builder().code(500).build())
        source().latest().errorOrNull().shouldBeInstanceOf<AppError.UpdateCheckFailed>()
    }

    @Test
    fun `oversized responses are refused`() = runTest {
        server.enqueue(MockResponse.Builder().body("x".repeat(600 * 1024)).build())
        source().latest().errorOrNull().shouldBeInstanceOf<AppError.UpdateCheckFailed>()
    }

    @Test
    fun `checksum list 404 is a verification failure`() = runTest {
        server.enqueue(MockResponse.Builder().code(404).build())
        source().text(server.url("/SHA256SUMS.txt").toString()).errorOrNull()
            .shouldBeInstanceOf<AppError.UpdateCheckFailed>()
    }

    @Test
    fun `unreachable host maps to no network`() = runTest {
        val dead = GitHubReleaseSource(OkHttpClient(), "o/r", "ua", apiBase = "https://nonexistent.invalid")
        dead.latest().errorOrNull().shouldBeInstanceOf<AppError.NoNetwork>()
    }

    // --- ReleaseHostInterceptor ---

    @Test
    fun `interceptor blocks plain http and foreign hosts`() {
        val strict = OkHttpClient.Builder().addNetworkInterceptor(ReleaseHostInterceptor()).build()
        server.enqueue(MockResponse.Builder().body("ok").build())
        runCatching { strict.newCall(Request.Builder().url(server.url("/")).build()).execute() }
            .exceptionOrNull().shouldBeInstanceOf<BlockedHostException>()
        val anyHost = OkHttpClient.Builder().addNetworkInterceptor(ReleaseHostInterceptor { true }).build()
        runCatching { anyHost.newCall(Request.Builder().url(server.url("/")).build()).execute() }
            .exceptionOrNull().shouldBeInstanceOf<BlockedHostException>()
        server.requestCount shouldBe 0
    }

    // --- OkHttpApkDownloader ---

    private val payload = ByteArray(200_000) { (it % 251).toByte() }
    private val payloadSha = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
    private val downloader = OkHttpApkDownloader(OkHttpClient())
    private fun target() = File(temp.root, "Loadify-1.2.0-x86_64.apk.part")
    private fun body(bytes: ByteArray) = Buffer().write(bytes)

    @Test
    fun `downloads the whole file and reports its hash`() = runTest {
        server.enqueue(MockResponse.Builder().body(body(payload)).build())
        var last = 0L
        val sha = downloader.download(server.url("/a.apk").toString(), target(), payload.size.toLong()) { last = it }
        sha.getOrNull() shouldBe payloadSha
        last shouldBe payload.size.toLong()
        server.takeRequest().headers["Range"].shouldBeNull()
    }

    @Test
    fun `resumes a partial file with a range request`() = runTest {
        target().writeBytes(payload.copyOfRange(0, 50_000))
        server.enqueue(
            MockResponse.Builder().code(206)
                .addHeader("Content-Range", "bytes 50000-199999/200000")
                .body(body(payload.copyOfRange(50_000, payload.size))).build(),
        )
        downloader.download(server.url("/a.apk").toString(), target(), payload.size.toLong()) {}.getOrNull() shouldBe
            payloadSha
        server.takeRequest().headers["Range"] shouldBe "bytes=50000-"
    }

    @Test
    fun `restarts when the server ignores the range`() = runTest {
        target().writeBytes(ByteArray(1_000) { 9 })
        server.enqueue(MockResponse.Builder().body(body(payload)).build())
        downloader.download(server.url("/a.apk").toString(), target(), payload.size.toLong()) {}.getOrNull() shouldBe
            payloadSha
    }

    @Test
    fun `restarts once after 416`() = runTest {
        target().writeBytes(ByteArray(1_000) { 9 })
        server.enqueue(MockResponse.Builder().code(416).build())
        server.enqueue(MockResponse.Builder().body(body(payload)).build())
        downloader.download(server.url("/a.apk").toString(), target(), payload.size.toLong()) {}.getOrNull() shouldBe
            payloadSha
        server.takeRequest().headers["Range"] shouldBe "bytes=1000-"
        server.takeRequest().headers["Range"].shouldBeNull()
    }

    @Test
    fun `refuses a mismatched content range`() = runTest {
        target().writeBytes(payload.copyOfRange(0, 50_000))
        server.enqueue(
            MockResponse.Builder().code(
                206,
            ).addHeader("Content-Range", "bytes 0-199999/200000").body(body(payload)).build(),
        )
        downloader.download(server.url("/a.apk").toString(), target(), payload.size.toLong()) {}.errorOrNull()
            .shouldBeInstanceOf<AppError.UpdateInstallFailed>()
    }

    @Test
    fun `too many or too few bytes fail`() = runTest {
        server.enqueue(MockResponse.Builder().body(body(payload)).build())
        downloader.download(server.url("/a.apk").toString(), target(), 1_000) {}.errorOrNull()
            .shouldBeInstanceOf<AppError.UpdateInstallFailed>()
        target().delete()
        server.enqueue(MockResponse.Builder().body(body(payload.copyOfRange(0, 10))).build())
        downloader.download(server.url("/a.apk").toString(), target(), payload.size.toLong()) {}.errorOrNull()
            .shouldBeInstanceOf<AppError.UpdateInstallFailed>()
    }

    @Test
    fun `a complete file is not downloaded again`() = runTest {
        target().writeBytes(payload)
        downloader.download(server.url("/a.apk").toString(), target(), payload.size.toLong()) {}.getOrNull() shouldBe
            payloadSha
        server.requestCount shouldBe 0
    }

    @Test
    fun `implausible sizes are refused before any request`() = runTest {
        downloader.download(server.url("/a.apk").toString(), target(), 0) {}.errorOrNull()
            .shouldBeInstanceOf<AppError.UpdateInstallFailed>()
        downloader.download(server.url("/a.apk").toString(), target(), Long.MAX_VALUE) {}.errorOrNull()
            .shouldBeInstanceOf<AppError.UpdateInstallFailed>()
        server.requestCount shouldBe 0
    }

    // --- ApkVerification ---

    private val installed = ApkIdentity("io.loadify", 10_001, setOf("k1"), setOf("k1"))

    @Test
    fun `verification accepts the same key and a rotated lineage`() {
        ApkVerification.check(
            ApkIdentity("io.loadify", 10_200, setOf("k1"), setOf("k1")),
            installed,
            "io.loadify",
            10_200,
        )
            .shouldBeNull()
        ApkVerification.check(
            ApkIdentity("io.loadify", 10_200, setOf("k1", "k2"), setOf("k2")),
            installed,
            "io.loadify",
            10_200,
        )
            .shouldBeNull()
    }

    @Test
    fun `verification refuses wrong package, version, key or unreadable files`() {
        val ok = ApkIdentity("io.loadify", 10_200, setOf("k1"), setOf("k1"))
        listOf(
            ApkVerification.check(null, installed, "io.loadify", 10_200),
            ApkVerification.check(ok.copy(packageName = "io.evil"), installed, "io.loadify", 10_200),
            ApkVerification.check(ok.copy(versionCode = 10_199), installed, "io.loadify", 10_200),
            ApkVerification.check(
                ok.copy(signers = emptySet(), currentSigners = emptySet()),
                installed,
                "io.loadify",
                10_200,
            ),
            ApkVerification.check(ok, null, "io.loadify", 10_200),
        ).forEach { it.shouldBeInstanceOf<AppError.UpdateVerifyFailed>() }
        ApkVerification.check(
            ok.copy(signers = setOf("k9"), currentSigners = setOf("k9")),
            installed,
            "io.loadify",
            10_200,
        )
            .shouldBeInstanceOf<AppError.UpdateKeyMismatch>()
    }
}
