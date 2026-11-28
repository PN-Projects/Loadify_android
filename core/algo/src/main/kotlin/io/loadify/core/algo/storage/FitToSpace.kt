package io.loadify.core.algo.storage

import java.util.BitSet

/**
 * Pick playlist items that fit into free storage, maximising total user value.
 * This is 0/1 knapsack; exact fast paths run first, then a bounded DP.
 *
 * - All items fit → take all. O(n).
 * - All values equal → maximise count: take smallest first. Provably optimal for count. O(n log n).
 * - Otherwise DP over capacity quantised to ≤ [MAX_BUCKETS] buckets with weights rounded **up**,
 *   so the chosen set can never exceed the real capacity. O(n·W) time, O(W + n·W/8) space.
 * - If n·W would exceed [MAX_DP_CELLS], greedy by value density; the result is marked approximate.
 */
object FitToSpace {
    const val MAX_BUCKETS = 4096
    const val MAX_DP_CELLS = 5_000_000L
    private const val MIB = 1024L * 1024L
    private const val MIN_RESERVE = 200 * MIB
    private const val RESERVE_PERCENT = 10

    /** @property value user priority 1–3 (default 1). */
    data class Item(val sizeBytes: Long, val value: Int = 1)

    /**
     * @property chosen indices into the input list, ascending.
     * @property approximate true only when the greedy fallback was used.
     */
    data class Result(val chosen: List<Int>, val totalBytes: Long, val totalValue: Int, val approximate: Boolean)

    /** Usable capacity: free space minus a safety reserve of max(200 MiB, 10 % of free). */
    fun capacityFor(freeBytes: Long): Long =
        (freeBytes - maxOf(MIN_RESERVE, freeBytes / RESERVE_PERCENT)).coerceAtLeast(0)

    fun fit(items: List<Item>, capacityBytes: Long): Result {
        require(items.all { it.sizeBytes >= 0 && it.value >= 0 }) { "sizes and values must be non-negative" }
        val capacity = capacityBytes.coerceAtLeast(0)
        val total = items.sumOf { it.sizeBytes }
        return when {
            total <= capacity -> result(items, items.indices.toList(), approximate = false)
            items.map { it.value }.distinct().size <= 1 -> smallestFirst(items, capacity)
            else -> knapsack(items, capacity)
        }
    }

    private fun smallestFirst(items: List<Item>, capacity: Long): Result {
        var used = 0L
        val chosen = ArrayList<Int>()
        for (i in items.indices.sortedBy { items[it].sizeBytes }) {
            val size = items[i].sizeBytes
            if (used + size > capacity) break
            used += size
            chosen += i
        }
        return result(items, chosen.sorted(), approximate = false)
    }

    private fun knapsack(items: List<Item>, capacity: Long): Result {
        val unit = maxOf(MIB, ceilDiv(capacity, MAX_BUCKETS.toLong()))
        val buckets = (capacity / unit).toInt()
        // Round weights up: Σ w·unit ≤ buckets·unit ≤ capacity guarantees a real fit.
        val candidates = items.indices.filter { ceilDiv(items[it].sizeBytes, unit) <= buckets }
        if (candidates.isEmpty()) return result(items, emptyList(), approximate = false)
        if (candidates.size.toLong() * (buckets + 1) > MAX_DP_CELLS) return greedyByDensity(items, candidates, capacity)

        val weights = IntArray(candidates.size) { ceilDiv(items[candidates[it]].sizeBytes, unit).toInt() }
        val values = IntArray(candidates.size) { items[candidates[it]].value }
        val picked = solve(weights, values, buckets)
        return result(items, candidates.filterIndexed { k, _ -> picked[k] }, approximate = false)
    }

    /**
     * 1-D 0/1 knapsack with bit-packed reconstruction.
     * `dp[c]` = best value with capacity c; `take[i][c]` records that item i improved `dp[c]`.
     * Iterating c downwards guarantees each item is used at most once.
     */
    internal fun solve(w: IntArray, v: IntArray, capacity: Int): BooleanArray {
        val n = w.size
        val dp = IntArray(capacity + 1)
        val take = Array(n) { BitSet(capacity + 1) }
        for (i in 0 until n) {
            for (c in capacity downTo w[i]) {
                val candidate = dp[c - w[i]] + v[i]
                if (candidate > dp[c]) {
                    dp[c] = candidate
                    take[i].set(c)
                }
            }
        }
        val chosen = BooleanArray(n)
        var c = capacity
        for (i in n - 1 downTo 0) {
            if (take[i].get(c)) {
                chosen[i] = true
                c -= w[i]
            }
        }
        return chosen
    }

    private fun greedyByDensity(items: List<Item>, candidates: List<Int>, capacity: Long): Result {
        var used = 0L
        val chosen = ArrayList<Int>()
        val byDensity = candidates.sortedByDescending { items[it].value.toDouble() / maxOf(1L, items[it].sizeBytes) }
        for (i in byDensity) {
            if (used + items[i].sizeBytes <= capacity) {
                used += items[i].sizeBytes
                chosen += i
            }
        }
        return result(items, chosen.sorted(), approximate = true)
    }

    private fun result(items: List<Item>, chosen: List<Int>, approximate: Boolean) = Result(
        chosen = chosen,
        totalBytes = chosen.sumOf { items[it].sizeBytes },
        totalValue = chosen.sumOf { items[it].value },
        approximate = approximate,
    )

    private fun ceilDiv(a: Long, b: Long): Long = if (a <= 0) 0 else (a + b - 1) / b
}
