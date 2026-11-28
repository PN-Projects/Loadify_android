package io.loadify.core.engine

/**
 * Marks instrumented tests that hit real sites. They run only via `./gradlew liveSmoke`
 * (or `-Ploadify.liveSmoke`), never in CI, and flakiness is expected.
 */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
annotation class LiveSmoke
