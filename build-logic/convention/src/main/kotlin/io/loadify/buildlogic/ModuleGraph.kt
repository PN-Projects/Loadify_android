package io.loadify.buildlogic

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.kotlin.dsl.withType

/**
 * Executable form of the module dependency rules.
 *
 * Production configurations may only depend on the modules listed for the source module.
 * Test configurations may additionally depend on `:core:testing`. Features never depend
 * on each other, and never on `:core:engine` / `:core:storage` directly.
 *
 * Lookups are O(1) hash-set membership checks per declared project dependency.
 */
object ModuleGraph {
    private const val TESTING = ":core:testing"
    private const val FEATURE_PREFIX = ":feature:"

    private val CORE_ALL = setOf(
        ":core:model", ":core:algo", ":core:ui", ":core:engine",
        ":core:storage", ":core:data", ":core:download", ":core:update",
    )

    private val FEATURE_ALLOWED = setOf(
        ":core:ui", ":core:model", ":core:algo", ":core:data", ":core:download", ":core:update",
    )

    private val ALLOWED: Map<String, Set<String>> = mapOf(
        ":core:model" to emptySet(),
        ":core:algo" to setOf(":core:model"),
        ":core:ui" to setOf(":core:model"),
        ":core:engine" to setOf(":core:model", ":core:algo"),
        ":core:storage" to setOf(":core:model", ":core:algo"),
        ":core:data" to setOf(":core:model", ":core:algo"),
        ":core:download" to setOf(":core:model", ":core:algo", ":core:engine", ":core:storage", ":core:data"),
        // App self-update: talks to GitHub Releases and the system package installer only.
        ":core:update" to setOf(":core:model", ":core:algo", ":core:data"),
        TESTING to CORE_ALL,
    )

    /**
     * Returns a human-readable violation message, or `null` when `from -> to` is allowed.
     *
     * @param inTestConfiguration true for test / androidTest configurations.
     */
    fun violation(from: String, to: String, inTestConfiguration: Boolean): String? {
        val allowed = allowedFor(from) ?: return null // unknown module: rule table must be extended
        // AGP wires a module to itself for instrumentation tests; that is never a layering issue.
        val ok = to == from || to in allowed || (inTestConfiguration && to == TESTING)
        return if (ok) {
            null
        } else {
            "Forbidden module dependency $from -> $to. " +
                "Allowed for $from: ${allowed.sorted().joinToString()}" +
                if (inTestConfiguration) " (+ $TESTING in tests)" else ""
        }
    }

    /** Modules declared in settings must all be covered by a rule; returns those that are not. */
    fun uncovered(paths: Collection<String>): List<String> = paths.filter { allowedFor(it) == null }

    private fun allowedFor(from: String): Set<String>? = when {
        from == ":app" -> CORE_ALL + featureWildcard
        from.startsWith(FEATURE_PREFIX) -> FEATURE_ALLOWED
        else -> ALLOWED[from]
    }

    // :app may depend on every feature; features are matched by prefix below.
    private val featureWildcard = setOf(
        ":feature:get", ":feature:queue", ":feature:history", ":feature:settings",
    )

    internal fun isTestConfiguration(name: String): Boolean = name.contains("test", ignoreCase = true)
}

/**
 * Fails configuration as soon as a forbidden project dependency is declared, so a bad edit
 * can never produce a build at all.
 */
internal fun Project.enforceModuleGraph() {
    val from = path
    if (ModuleGraph.uncovered(listOf(from)).isNotEmpty()) {
        throw GradleException("Module $from has no rule in build-logic ModuleGraph; add one.")
    }
    configurations.configureEach {
        val inTest = ModuleGraph.isTestConfiguration(name)
        val configurationName = name
        dependencies.withType<ProjectDependency>().configureEach {
            val message = ModuleGraph.violation(from, this.path, inTest)
            if (message != null) {
                throw GradleException("$message [configuration '$configurationName']")
            }
        }
    }
}
