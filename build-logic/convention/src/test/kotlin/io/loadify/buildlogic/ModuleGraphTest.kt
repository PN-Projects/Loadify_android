package io.loadify.buildlogic

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ModuleGraphTest {

    @Test
    fun `pure modules may not depend on Android modules`() {
        assertNotNull(ModuleGraph.violation(":core:model", ":core:algo", inTestConfiguration = false))
        assertNotNull(ModuleGraph.violation(":core:algo", ":core:ui", inTestConfiguration = false))
        assertNull(ModuleGraph.violation(":core:algo", ":core:model", inTestConfiguration = false))
    }

    @Test
    fun `features never reach engine, storage or other features`() {
        assertNotNull(ModuleGraph.violation(":feature:get", ":core:engine", inTestConfiguration = false))
        assertNotNull(ModuleGraph.violation(":feature:get", ":core:storage", inTestConfiguration = false))
        assertNotNull(ModuleGraph.violation(":feature:get", ":feature:queue", inTestConfiguration = false))
        assertNull(ModuleGraph.violation(":feature:get", ":core:download", inTestConfiguration = false))
    }

    @Test
    fun `core testing is only allowed from test configurations`() {
        assertNotNull(ModuleGraph.violation(":core:data", ":core:testing", inTestConfiguration = false))
        assertNull(ModuleGraph.violation(":core:data", ":core:testing", inTestConfiguration = true))
        assertNotNull(ModuleGraph.violation(":app", ":core:testing", inTestConfiguration = false))
    }

    @Test
    fun `download core composes engine storage and data`() {
        listOf(":core:engine", ":core:storage", ":core:data", ":core:algo", ":core:model").forEach {
            assertNull(ModuleGraph.violation(":core:download", it, inTestConfiguration = false))
        }
        assertNotNull(ModuleGraph.violation(":core:engine", ":core:download", inTestConfiguration = false))
    }

    @Test
    fun `app updates reach only model, algo and data`() {
        listOf(":core:data", ":core:algo", ":core:model").forEach {
            assertNull(ModuleGraph.violation(":core:update", it, inTestConfiguration = false))
        }
        listOf(":core:engine", ":core:storage", ":core:download", ":core:ui").forEach {
            assertNotNull(ModuleGraph.violation(":core:update", it, inTestConfiguration = false))
        }
        assertNull(ModuleGraph.violation(":feature:settings", ":core:update", inTestConfiguration = false))
    }

    @Test
    fun `every module in settings has a rule`() {
        val modules = listOf(
            ":app", ":feature:get", ":feature:queue", ":feature:history", ":feature:settings",
            ":core:ui", ":core:model", ":core:algo", ":core:engine", ":core:storage",
            ":core:data", ":core:download", ":core:update", ":core:testing",
        )
        assertEquals(emptyList<String>(), ModuleGraph.uncovered(modules))
    }

    @Test
    fun `test configuration detection`() {
        assertEquals(true, ModuleGraph.isTestConfiguration("testImplementation"))
        assertEquals(true, ModuleGraph.isTestConfiguration("androidTestImplementation"))
        assertEquals(false, ModuleGraph.isTestConfiguration("implementation"))
        assertEquals(false, ModuleGraph.isTestConfiguration("api"))
    }
}
