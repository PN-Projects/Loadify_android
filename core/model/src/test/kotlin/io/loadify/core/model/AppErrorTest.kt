package io.loadify.core.model

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class AppErrorTest {

    @ParameterizedTest
    @EnumSource(ErrorCode::class)
    fun `every code round-trips through persistence`(code: ErrorCode) {
        val original = AppError.of(code, detail = "d")
        original.code shouldBe code
        AppError.fromPersisted(code.name, "d") shouldBe original
    }

    @ParameterizedTest
    @EnumSource(ErrorCode::class)
    fun `every code has user copy and a consistent retry policy`(code: ErrorCode) {
        code.title.shouldNotBeBlank()
        code.message.shouldNotBeBlank()
        // Non-retryable codes never auto-retry; retryable ones carry an explicit limit.
        if (!code.retryable) code.autoRetryLimit shouldBe 0
    }

    @Test
    fun `unknown or missing persisted codes degrade to Unknown`() {
        AppError.fromPersisted("NOT_A_CODE", null).shouldBeInstanceOf<AppError.Unknown>()
        AppError.fromPersisted(null, null).shouldBeInstanceOf<AppError.Unknown>()
    }

    @Test
    fun `specific causes outrank generic ones`() {
        val ranked = listOf(
            ErrorCode.LOGIN_REQUIRED,
            ErrorCode.NO_NETWORK,
            ErrorCode.EXTRACTOR_BROKEN,
            ErrorCode.UNSUPPORTED_URL,
            ErrorCode.UNKNOWN,
        )
        ranked.zipWithNext().forEach { (higher, lower) ->
            (higher.specificity > lower.specificity) shouldBe true
        }
        listOf(ErrorCode.DRM, ErrorCode.GEO_BLOCKED, ErrorCode.UNAVAILABLE).forEach {
            it.specificity shouldBe ErrorCode.LOGIN_REQUIRED.specificity
        }
    }

    @Test
    fun `invalid input copy matches the product text`() {
        AppError.InvalidInput().message shouldBe "That doesn't look like a web link."
    }
}
