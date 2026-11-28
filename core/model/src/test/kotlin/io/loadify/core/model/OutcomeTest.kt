package io.loadify.core.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class OutcomeTest {

    private val ok: Outcome<Int, AppError> = Outcome.Ok(2)
    private val err: Outcome<Int, AppError> = Outcome.Err(AppError.NoNetwork(detail = "offline"))

    @Test
    fun `map transforms only success`() {
        ok.map { it * 10 } shouldBe Outcome.Ok(20)
        err.map { it * 10 } shouldBe err
    }

    @Test
    fun `flatMap chains and short-circuits`() {
        ok.flatMap { Outcome.Ok(it + 1) } shouldBe Outcome.Ok(3)
        ok.flatMap { Outcome.Err(AppError.Unknown()) }.errorOrNull()?.code shouldBe ErrorCode.UNKNOWN
        err.flatMap { Outcome.Ok(it + 1) } shouldBe err
    }

    @Test
    fun `fold getOrNull errorOrNull`() {
        ok.fold({ "v$it" }, { "e" }) shouldBe "v2"
        err.fold({ "v$it" }, { it.code.name }) shouldBe "NO_NETWORK"
        ok.getOrNull() shouldBe 2
        err.getOrNull() shouldBe null
        ok.errorOrNull() shouldBe null
        ok.isOk shouldBe true
        err.isOk shouldBe false
    }

    @Test
    fun `onOk and onErr run side effects on the matching branch only`() {
        var seen = ""
        ok.onOk { seen += "ok" }.onErr { seen += "err" }
        err.onOk { seen += "ok" }.onErr { seen += "err" }
        seen shouldBe "okerr"
    }

    @Test
    fun `outcomeOf maps ordinary failures`() {
        val result = outcomeOf({ AppError.NoNetwork(it) }) { throw IOException("reset") }
        result.errorOrNull().shouldBeInstanceOf<AppError.NoNetwork>()
        result.errorOrNull()?.cause.shouldBeInstanceOf<IOException>()
    }

    @Test
    fun `outcomeOf always rethrows cancellation`() {
        shouldThrow<CancellationException> {
            outcomeOf({ AppError.Unknown(it) }) { throw CancellationException("stop") }
        }
    }

    @Test
    fun `outcomeOf rethrows VM errors`() {
        shouldThrow<OutOfMemoryError> {
            outcomeOf({ AppError.Unknown(it) }) { throw OutOfMemoryError("boom") }
        }
    }

    @Test
    fun `outcomeOf can wrap suspending work`() = runTest {
        val result = outcomeOf({ AppError.Unknown(it) }) {
            delay(1)
            42
        }
        result shouldBe Outcome.Ok(42)
    }
}
