package io.loadify.core.algo.schedule

import java.util.PriorityQueue

/**
 * Download scheduling with priorities, a global concurrency cap and a per-host cap.
 *
 * Structure:
 * - one priority queue per host, ordered (priority desc, createdAt asc, id asc);
 * - a "ready" heap of host heads for hosts that are below their cap and non-empty;
 * - cancel / reprioritise use lazy deletion: nodes are flagged and skipped when they surface.
 *
 * Invariants (property-tested against a naive model): never more than [maxParallel] running,
 * never more than [perHostCap] per host, never starts a lower-priority entry while a
 * higher-priority eligible one waits, FIFO within equal priority.
 *
 * Every operation is O(log n) amortised (O(log H + log n) per started job). Not thread-safe:
 * the download service confines it to one coroutine.
 */
class JobScheduler(maxParallel: Int, perHostCap: Int = DEFAULT_PER_HOST_CAP) {

    data class Entry(val id: Long, val host: String, val priority: Int, val createdAt: Long)

    private class Node(val entry: Entry) {
        var removed = false
    }

    /** A host and the head node it had when pushed; stale when the head has since changed. */
    private class HostHead(val host: String, val node: Node)

    var maxParallel: Int = maxParallel.coerceAtLeast(1)
        set(value) {
            field = value.coerceAtLeast(1)
        }

    var perHostCap: Int = perHostCap.coerceAtLeast(1)
        set(value) {
            field = value.coerceAtLeast(1)
            rebuildReady()
        }

    private val hostQueues = HashMap<String, PriorityQueue<Node>>()
    private val queued = HashMap<Long, Node>()
    private val runningByHost = HashMap<String, Int>()
    private val runningHosts = HashMap<Long, String>()
    private val ready = PriorityQueue<HostHead>(compareBy(ORDER) { it.node.entry })
    private val pushedHead = HashMap<String, Node>()

    val runningCount: Int get() = runningHosts.size
    val queuedCount: Int get() = queued.size

    fun isQueued(id: Long): Boolean = id in queued

    fun isRunning(id: Long): Boolean = id in runningHosts

    /** Adds [entry]; re-enqueueing a queued id replaces it. O(log n). */
    fun enqueue(entry: Entry) {
        require(entry.id !in runningHosts) { "job ${entry.id} is already running" }
        queued.remove(entry.id)?.let { it.removed = true }
        val node = Node(entry)
        queued[entry.id] = node
        hostQueues.getOrPut(entry.host) { PriorityQueue(compareBy(ORDER) { it.entry }) }.add(node)
        touch(entry.host)
    }

    /** Removes a queued entry. Returns false if it was not queued. O(1) + amortised cleanup. */
    fun cancel(id: Long): Boolean {
        val node = queued.remove(id) ?: return false
        node.removed = true
        touch(node.entry.host)
        return true
    }

    /** Changes a queued entry's priority. O(log n). */
    fun reprioritise(id: Long, priority: Int): Boolean {
        val node = queued[id] ?: return false
        enqueue(node.entry.copy(priority = priority))
        return true
    }

    /** Releases a running slot (completed, failed, paused or cancelled). O(log H). */
    fun finished(id: Long): Boolean {
        val host = runningHosts.remove(id) ?: return false
        val count = (runningByHost[host] ?: 1) - 1
        if (count <= 0) runningByHost.remove(host) else runningByHost[host] = count
        touch(host)
        return true
    }

    /**
     * Starts as many entries as the caps allow, best first, and returns them in start order.
     * Idempotent: calling it again without state changes starts nothing.
     */
    fun dispatch(): List<Entry> {
        val started = ArrayList<Entry>()
        while (runningHosts.size < maxParallel) {
            val head = ready.poll() ?: break
            startIfCurrent(head)?.let(started::add)
        }
        return started
    }

    /**
     * Starts [head]'s job if the snapshot is still the host's live head and the host is eligible;
     * otherwise the snapshot is stale and the host's current head is re-pushed by [touch].
     */
    private fun startIfCurrent(head: HostHead): Entry? {
        if (pushedHead[head.host] === head.node) pushedHead.remove(head.host)
        val queue = hostQueues[head.host]
        val current = queue?.let(::peekLive)
        val entry = if (current != null && current === head.node && eligible(head.host)) {
            queue.poll()
            queued.remove(current.entry.id)
            runningHosts[current.entry.id] = head.host
            runningByHost[head.host] = (runningByHost[head.host] ?: 0) + 1
            current.entry
        } else {
            null
        }
        touch(head.host)
        return entry
    }

    /** Ensures the ready heap holds [host]'s current head when the host is eligible. O(log H). */
    private fun touch(host: String) {
        val queue = hostQueues[host] ?: return
        val head = peekLive(queue)
        if (head == null) {
            hostQueues.remove(host)
            pushedHead.remove(host)
            return
        }
        if (eligible(host) && pushedHead[host] !== head) {
            pushedHead[host] = head
            ready.add(HostHead(host, head))
        }
    }

    private fun eligible(host: String): Boolean = (runningByHost[host] ?: 0) < perHostCap

    /** Pops lazily-deleted nodes off the top. Amortised O(log n). */
    private fun peekLive(queue: PriorityQueue<Node>): Node? {
        while (queue.peek()?.removed == true) queue.poll()
        return queue.peek()
    }

    private fun rebuildReady() {
        ready.clear()
        pushedHead.clear()
        hostQueues.keys.toList().forEach(::touch)
    }

    companion object {
        const val DEFAULT_PER_HOST_CAP = 2

        /** Highest priority first, then oldest, then lowest id (total order). */
        val ORDER: Comparator<Entry> = compareByDescending<Entry> { it.priority }
            .thenBy { it.createdAt }
            .thenBy { it.id }
    }
}
