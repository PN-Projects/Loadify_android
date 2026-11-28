package io.loadify.core.data.di

import javax.inject.Qualifier

/** Process-lifetime `CoroutineScope` (SupervisorJob) for work that outlives any screen. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

/** Debug-build flag supplied by `:app` (library modules have no BuildConfig.DEBUG of their own). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DebugBuild
