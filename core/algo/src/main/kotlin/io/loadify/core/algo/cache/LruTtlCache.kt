package io.loadify.core.algo.cache

import io.loadify.core.model.common.Clock

/**
 * Bounded LRU cache with a per-entry time-to-live (the probe cache: 16 entries,
 * 10 minutes). Access-ordered [LinkedHashMap] evicts the least recently used entry on overflow;
 * expired entries are dropped when read. All operations O(1); thread-safe via a monitor.
 */
class LruTtlCache<K : Any, V : Any>(
    private val capacity: Int,
    private val ttlMillis: Long,
    private val clock: Clock,
) {
    private class Entry<V>(val value: V, val expiresAt: Long)

    private val map = object : LinkedHashMap<K, Entry<V>>(INITIAL_CAPACITY, LOAD_FACTOR, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, Entry<V>>): Boolean = size > capacity
    }

    init {
        require(capacity > 0 && ttlMillis > 0)
    }

    fun get(key: K): V? = synchronized(map) {
        val entry = map[key] ?: return null
        if (clock.nowMillis() >= entry.expiresAt) {
            map.remove(key)
            null
        } else {
            entry.value
        }
    }

    fun put(key: K, value: V): Unit = synchronized(map) {
        map[key] = Entry(value, clock.nowMillis() + ttlMillis)
    }

    fun remove(key: K): V? = synchronized(map) { map.remove(key)?.value }

    fun clear(): Unit = synchronized(map) { map.clear() }

    val size: Int get() = synchronized(map) { map.size }

    private companion object {
        const val INITIAL_CAPACITY = 16
        const val LOAD_FACTOR = 0.75f
    }
}
