package io.loadify.core.algo.storage

import io.kotest.matchers.longs.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll
import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class FitToSpaceTest {
    private val mib = 1024L * 1024L

    /** Exhaustive oracle: best total value over all 2^n subsets that fit. O(2^n · n). */
    private fun bruteForce(items: List<FitToSpace.Item>, capacity: Long): Int {
        var best = 0
        for (mask in 0 until (1 shl items.size)) {
            var size = 0L
            var value = 0
            for (i in items.indices) {
                if (mask and (1 shl i) != 0) {
                    size += items[i].sizeBytes
                    value += items[i].value
                }
            }
            if (size <= capacity && value > best) best = value
        }
        return best
    }

    @Test
    fun `DP is optimal when sizes are whole MiB (quantisation exact)`() = runTest {
        checkAll(1_000, Arb.list(Arb.int(1..400), 1..16), Arb.list(Arb.int(1..3), 16..16), Arb.int(1..4000)) {
                sizes,
                values,
                capMib,
            ->
            val items = sizes.mapIndexed { i, s -> FitToSpace.Item(s * mib, values[i]) }
            val capacity = capMib * mib
            val result = FitToSpace.fit(items, capacity)
            result.totalValue shouldBe bruteForce(items, capacity)
            result.totalBytes shouldBeLessThanOrEqual capacity
            result.approximate shouldBe false
        }
    }

    @Test
    fun `arbitrary sizes never exceed real capacity (round-up quantisation)`() = runTest {
        checkAll(1_000, Arb.list(Arb.long(0L..3_000_000_000L), 1..16), Arb.long(0L..20_000_000_000L)) {
                sizes,
                capacity,
            ->
            val values = sizes.indices.map { (it % 3) + 1 }
            val items = sizes.mapIndexed { i, s -> FitToSpace.Item(s, values[i]) }
            val result = FitToSpace.fit(items, capacity)
            result.chosen.sumOf { items[it].sizeBytes } shouldBe result.totalBytes
            result.totalBytes shouldBeLessThanOrEqual capacity
            (result.totalValue <= bruteForce(items, capacity)) shouldBe true
        }
    }

    @Test
    fun `fast paths agree with the DP`() = runTest {
        checkAll(500, Arb.list(Arb.int(1..300), 1..16), Arb.int(1..3000)) { sizes, capMib ->
            val equal = sizes.map { FitToSpace.Item(it * mib, 1) }
            val capacity = capMib * mib
            val fast = FitToSpace.fit(equal, capacity)
            val dp = FitToSpace.solve(sizes.toIntArray(), IntArray(sizes.size) { 1 }, capMib)
            fast.totalValue shouldBe dp.count { it }
            fast.totalValue shouldBe bruteForce(equal, capacity)
        }
    }

    @Test
    fun `everything fits, nothing fits, zero capacity`() {
        val items = listOf(FitToSpace.Item(10, 1), FitToSpace.Item(20, 3))
        FitToSpace.fit(items, 100).chosen shouldBe listOf(0, 1)
        FitToSpace.fit(items, -5).chosen shouldBe emptyList()
        FitToSpace.fit(listOf(FitToSpace.Item(5 * mib, 2), FitToSpace.Item(6 * mib, 1)), mib).chosen shouldBe
            emptyList()
        FitToSpace.fit(emptyList(), 10).chosen shouldBe emptyList()
    }

    @Test
    fun `capacity keeps a reserve of max(200 MiB, 10 percent)`() {
        FitToSpace.capacityFor(1000 * mib) shouldBe 800 * mib
        FitToSpace.capacityFor(10_000 * mib) shouldBe 9_000 * mib
        FitToSpace.capacityFor(100 * mib) shouldBe 0
    }

    @Test
    fun `huge inputs fall back to greedy and say so`() {
        val items = (0 until 2_000).map { FitToSpace.Item((it % 97 + 1) * mib, it % 3 + 1) }
        val result = FitToSpace.fit(items, 50_000 * mib)
        result.approximate shouldBe true
        result.totalBytes shouldBeLessThanOrEqual 50_000 * mib
    }

    @Test
    fun `n = 500 solves in under 10 ms`() {
        val random = Random(42)
        val items = List(500) { FitToSpace.Item(random.nextLong(10 * mib, 900 * mib), random.nextInt(1, 4)) }
        val capacity = 60_000 * mib
        repeat(10) { FitToSpace.fit(items, capacity) } // JIT warm-up
        // Best of many runs: the bound is about the algorithm, not about a busy build machine.
        val best = (1..30).minOf {
            val start = System.nanoTime()
            FitToSpace.fit(items, capacity)
            (System.nanoTime() - start) / 1_000_000.0
        }
        (best < 10.0) shouldBe true
    }
}
