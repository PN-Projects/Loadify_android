package io.loadify.app

/** Instrumented tests that download from real sites through the full app graph (manual only). */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
annotation class LiveEndToEnd
