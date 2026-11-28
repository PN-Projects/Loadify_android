package io.loadify.core.engine.internal

import io.kotest.matchers.shouldBe
import io.loadify.core.model.ErrorCode
import io.loadify.core.model.errorOrNull
import io.loadify.core.model.getOrNull
import io.loadify.core.model.settings.EngineChannel
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EngineUpdaterTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val server = MockWebServer()
    private lateinit var binary: File
    private val newBinary = "print('new yt-dlp')".toByteArray()

    @Before
    fun setUp() {
        server.start()
        binary = File(temp.newFolder("yt-dlp"), "yt-dlp").apply { writeText("old") }
    }

    @After
    fun tearDown() = server.close()

    private fun updater() = EngineUpdater(OkHttpClient(), binary, apiBase = server.url("").toString().trimEnd('/'))

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
        "%02x".format(it)
    }

    private fun enqueueRelease(tag: String, checksum: String) {
        val release = """{"tag_name":"$tag","assets":[
            {"name":"yt-dlp","browser_download_url":"${server.url("/bin")}"},
            {"name":"SHA2-256SUMS","browser_download_url":"${server.url("/sums")}"}]}"""
        server.enqueue(MockResponse.Builder().body(release).build())
        server.enqueue(MockResponse.Builder().body("$checksum  yt-dlp\nabc  yt-dlp.exe\n").build())
        server.enqueue(MockResponse.Builder().body(okio.Buffer().write(newBinary)).build())
    }

    @Test
    fun `verified update replaces the binary and removes the backup`() = runTest {
        enqueueRelease("2026.11.20", sha(newBinary))
        val result = updater().update(EngineChannel.STABLE, currentVersion = "2026.01.01") { "2026.11.20" }.getOrNull()
        result?.updated shouldBe true
        result?.previous shouldBe "2026.01.01"
        binary.readBytes().contentEquals(newBinary) shouldBe true
        File(binary.parentFile, "yt-dlp.bak").exists() shouldBe false
        File(binary.parentFile, "yt-dlp.new").exists() shouldBe false
    }

    @Test
    fun `checksum mismatch never installs the download`() = runTest {
        enqueueRelease("2026.11.20", "0".repeat(64))
        val error = updater().update(EngineChannel.STABLE, "2026.01.01") { "2026.11.20" }.errorOrNull()
        error?.code shouldBe ErrorCode.ENGINE_UPDATE_FAILED
        binary.readText() shouldBe "old"
    }

    @Test
    fun `failed self-test restores the previous engine`() = runTest {
        enqueueRelease("2026.11.20", sha(newBinary))
        val error = updater().update(EngineChannel.STABLE, "2026.01.01") { null }.errorOrNull()
        error?.code shouldBe ErrorCode.ENGINE_UPDATE_FAILED
        binary.readText() shouldBe "old"
        File(binary.parentFile, "yt-dlp.bak").exists() shouldBe false
    }

    @Test
    fun `already current is a no-op`() = runTest {
        server.enqueue(MockResponse.Builder().body("""{"tag_name":"2026.11.20","assets":[]}""").build())
        val result = updater().update(EngineChannel.STABLE, "2026.11.20") { error("must not self-test") }.getOrNull()
        result?.updated shouldBe false
        server.requestCount shouldBe 1
    }

    @Test
    fun `releases without checksums are refused`() = runTest {
        server.enqueue(
            MockResponse.Builder().body(
                """{"tag_name":"2026.11.20","assets":[{"name":"yt-dlp","browser_download_url":"${server.url(
                    "/bin",
                )}"}]}""",
            ).build(),
        )
        updater().update(EngineChannel.STABLE, "2026.01.01") { "x" }.errorOrNull()?.code shouldBe
            ErrorCode.ENGINE_UPDATE_FAILED
        binary.readText() shouldBe "old"
    }

    @Test
    fun `github allow-list`() {
        GitHubOnlyInterceptor.isAllowed("api.github.com") shouldBe true
        GitHubOnlyInterceptor.isAllowed("release-assets.githubusercontent.com") shouldBe true
        GitHubOnlyInterceptor.isAllowed("github.com.evil.example") shouldBe false
        GitHubOnlyInterceptor.isAllowed("evilgithubusercontent.com") shouldBe false
    }

    @Test
    fun `checksum file parsing`() {
        val sums = "${"a".repeat(64)}  yt-dlp\n${"b".repeat(64)} *yt-dlp_linux\n"
        ReleaseInfo.checksumFor(sums, "yt-dlp") shouldBe "a".repeat(64)
        ReleaseInfo.checksumFor(sums, "yt-dlp_linux") shouldBe "b".repeat(64)
        ReleaseInfo.checksumFor("short  yt-dlp", "yt-dlp") shouldBe null
    }
}
