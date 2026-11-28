package io.loadify.core.algo.schedule

/**
 * Drag-to-reorder for the Waiting list with as few priority writes as possible.
 *
 * The list is ordered by priority, highest first. Moving one item needs a priority strictly
 * between its new neighbours: usually one write, the midpoint of the gap (O(1)). Only when no
 * integer fits (neighbours adjacent or equal) is the whole list renumbered with gaps of [GAP],
 * which makes the next many moves single writes again. Amortised O(1) writes per move; O(n) time
 * for the copy.
 */
object PriorityOrder {
    /** Spacing used when renumbering; leaves room for ~10 midpoint moves between any two items. */
    const val GAP = 1024

    data class Item(val id: Long, val priority: Int)

    /**
     * Moves the item at [from] to [to] (indices in [items], which must be sorted by priority
     * descending) and returns only the changed priorities, keyed by id. Empty when nothing moves.
     */
    fun move(items: List<Item>, from: Int, to: Int): Map<Long, Int> {
        require(from in items.indices && to in items.indices) { "index out of range" }
        if (from == to) return emptyMap()
        val order = items.toMutableList()
        val moved = order.removeAt(from)
        order.add(to, moved)
        val above = order.getOrNull(to - 1)?.priority?.toLong()
        val below = order.getOrNull(to + 1)?.priority?.toLong()
        val target: Long? = when {
            above == null && below == null -> null
            above == null -> requireNotNull(below) + GAP
            below == null -> above - GAP
            above - below >= 2 -> below + (above - below) / 2
            else -> null
        }
        return if (target != null && target in Int.MIN_VALUE..Int.MAX_VALUE) {
            mapOf(moved.id to target.toInt())
        } else {
            renumber(order)
        }
    }

    /** Evenly spaced, centred on zero so repeated moves to either end stay far from overflow. */
    private fun renumber(order: List<Item>): Map<Long, Int> {
        val top = (order.size - 1) * GAP / 2
        val changes = HashMap<Long, Int>(order.size * 2)
        order.forEachIndexed { i, item ->
            val p = top - i * GAP
            if (item.priority != p) changes[item.id] = p
        }
        return changes
    }
}
