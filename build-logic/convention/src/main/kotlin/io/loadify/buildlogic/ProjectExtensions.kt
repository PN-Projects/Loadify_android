package io.loadify.buildlogic

import org.gradle.api.Project
import org.gradle.api.artifacts.MinimalExternalModuleDependency
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.getByType

/** The shared `gradle/libs.versions.toml` catalog. */
internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

/** Looks up a catalog library; fails the build with the alias name if it is missing. */
internal fun VersionCatalog.lib(alias: String): Provider<MinimalExternalModuleDependency> =
    findLibrary(alias).orElseThrow { IllegalStateException("No library '$alias' in libs.versions.toml") }

/** Looks up a catalog version string; fails the build with the alias name if it is missing. */
internal fun VersionCatalog.versionOf(alias: String): String =
    findVersion(alias)
        .orElseThrow { IllegalStateException("No version '$alias' in libs.versions.toml") }
        .requiredVersion

/** SDK levels for every Android module. */
internal object LoadifySdk {
    const val COMPILE = 37

    /** AndroidX (Compose 1.13) requires compiling against the 37.1 minor SDK release. */
    const val COMPILE_MINOR = 1
    const val TARGET = 37
    const val MIN = 26
}
