package io.loadify.core.engine.internal

import javax.inject.Qualifier

/** OkHttp client for link resolution: no redirects, no cookies, [io.loadify.core.engine.resolve.SafeDns]. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class ResolverHttp

/** OkHttp client for engine updates: redirects allowed, GitHub hosts only. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class EngineUpdateHttp
