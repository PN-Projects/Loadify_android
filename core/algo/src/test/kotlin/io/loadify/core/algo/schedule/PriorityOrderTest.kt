package io.loadify.core.algo.schedule

import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class PriorityOrderTest {
    private fun items(vararg p: Int) = p.mapIndexed { i, v -> PriorityOrder.Item(i.toLong(), v) }

    @Test
    fun `a move into a gap is a single write at the midpoint`() {
        PriorityOrder.move(items(3000, 2000, 1000, 0), from = 3, to = 1) shouldBe mapOf(3L to 2500)
    }

    @Test
    fun `moves to either end step one gap past the end`() {
        PriorityOrder.move(items(10, 5, 0), from = 2, to = 0) shouldBe mapOf(2L to 10 + PriorityOrder.GAP)
        PriorityOrder.move(items(10, 5, 0), from = 0, to = 2) shouldBe mapOf(0L to 0 - PriorityOrder.GAP)
    }

    @Test
    fun `no room renumbers with even gaps`() {
        val changes = PriorityOrder.move(items(0, 0, 0), from = 2, to = 1)
        // New order 0, 2, 1 gets 1024, 0, -1024; item 2 already has 0, so it is not rewritten.
        changes shouldBe mapOf(0L to 1024, 1L to -1024)
    }

    @Test
    fun `same index changes nothing`() {
        PriorityOrder.move(items(5, 4), 1, 1) shouldBe emptyMap()
    }

    @Test
    fun `after any move the list reads in the new order`() = runTest {
        checkAll(Arb.list(Arb.int(-50..50), 1..30), Arb.int(0..29), Arb.int(0..29)) { raw, a, b ->
            val start = raw.sortedDescending().mapIndexed { i, p -> PriorityOrder.Item(i.toLong(), p) }
            val from = a % start.size
            val to = b % start.size
            val changes = PriorityOrder.move(start, from, to)
            val expected = start.toMutableList().apply { add(to, removeAt(from)) }
            val priorities = expected.map { changes[it.id] ?: it.priority }
            // Non-increasing along the intended order, and the moved item strictly between neighbours.
            priorities.zipWithNext().forEach { (x, y) -> x shouldBeGreaterThanOrEqual y }
            if (from != to) {
                priorities.getOrNull(to - 1)?.let { it shouldBeGreaterThan priorities[to] }
                priorities.getOrNull(to + 1)?.let { it shouldBeLessThan priorities[to] }
            }
        }
    }
}
