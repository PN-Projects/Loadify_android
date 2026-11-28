package io.loadify.core.engine.internal

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.loadify.core.model.AppError
import io.loadify.core.model.ErrorCode
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Test

/**
 * Every stderr sample in `src/test/resources/stderr/<CODE>__<name>.txt` must map to
 * `<CODE>`. Samples follow yt-dlp's message formats; real captures from liveSmoke runs are added
 * to the same folder.
 */
class AppErrorMapperTest {

    private val samples: List<File> by lazy {
        val dir = File(requireNotNull(javaClass.getResource("/stderr")) { "stderr fixtures missing" }.toURI())
        dir.listFiles { f -> f.extension == "txt" }.orEmpty().sortedBy { it.name }
    }

    @Test
    fun `every captured sample maps to the code in its file name`() {
        (samples.size >= 20) shouldBe true
        val mismatches = samples.mapNotNull { f ->
            val expected = ErrorCode.valueOf(f.name.substringBefore("__"))
            val actual = AppErrorMapper.fromEngineText(f.readText()).code
            if (actual != expected) "${f.name}: expected $expected, got $actual" else null
        }
        mismatches shouldBe emptyList()
    }

    @Test
    fun `bot checks are login errors flagged as recoverable`() {
        val error = AppErrorMapper.fromEngineText("ERROR: [youtube] abc: Sign in to confirm you're not a bot.")
        error.shouldBeInstanceOf<AppError.LoginRequired>()
        error.isBotCheck shouldBe true
    }

    @Test
    fun `only ERROR lines are considered when present`() {
        val text = "[youtube] abc: Downloading webpage for 'Live at the Apollo'\nERROR: Unsupported URL: https://x.org/"
        AppErrorMapper.fromEngineText(text).code shouldBe ErrorCode.UNSUPPORTED_URL
    }

    @Test
    fun `details are redacted`() {
        val error = AppErrorMapper.fromEngineText(
            "ERROR: HTTP Error 403: Forbidden https://cdn.x.org/v?sig=SECRET123&e=9",
        )
        error.detail.orEmpty() shouldNotContain "SECRET123"
    }

    @Test
    fun `transport exceptions map to no network`() {
        AppErrorMapper.fromThrowable(UnknownHostException("x")).code shouldBe ErrorCode.NO_NETWORK
        AppErrorMapper.fromThrowable(SocketTimeoutException("t")).code shouldBe ErrorCode.NO_NETWORK
        AppErrorMapper.fromThrowable(IOException("No space left on device")).code shouldBe ErrorCode.NO_SPACE
        AppErrorMapper.fromThrowable(SecurityException("revoked")).code shouldBe ErrorCode.DEST_INVALID
    }

    @Test
    fun `unknown text degrades to UNKNOWN with the cause kept`() {
        val cause = IllegalStateException("boom")
        val error = AppErrorMapper.fromEngineText("something odd happened", cause)
        error.code shouldBe ErrorCode.UNKNOWN
        error.cause shouldBe cause
    }
}
