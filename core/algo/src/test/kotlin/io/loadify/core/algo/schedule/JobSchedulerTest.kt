package io.loadify.core.algo.schedule

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class JobSchedulerTest {

    /** Naive O(n) reference: scan all queued entries for the best eligible one. */
    private class Reference(var maxParallel: Int, val cap: Int) {
        val queued = LinkedHashMap<Long, JobScheduler.Entry>()
        val running = HashMap<Long, String>()

        fun dispatch(): List<JobScheduler.Entry> {
            val started = ArrayList<JobScheduler.Entry>()
            while (running.size < maxParallel) {
                val next = queued.values
                    .filter { e -> running.values.count { it == e.host } < cap }
                    .minWithOrNull(JobScheduler.ORDER) ?: break
                queued.remove(next.id)
                running[next.id] = next.host
                started += next
            }
            return started
        }
    }

    @Test
    fun `random operation sequences match the naive reference model`() = runTest {
        checkAll(1_000, Arb.list(Arb.int(0..99), 1..120), Arb.int(1..4), Arb.int(1..3)) { ops, parallel, cap ->
            val sut = JobScheduler(parallel, cap)
            val ref = Reference(parallel, cap)
            val random = Random(ops.sum().toLong())
            var nextId = 1L
            var clock = 0L
            val hosts = listOf("youtube.com", "instagram.com", "vimeo.com", "x.com")
            for (op in ops) {
                when {
                    op < 45 -> {
                        val e = JobScheduler.Entry(
                            nextId++,
                            hosts[random.nextInt(hosts.size)],
                            random.nextInt(0, 3),
                            clock++,
                        )
                        sut.enqueue(e)
                        ref.queued[e.id] = e
                    }

                    op < 60 && ref.queued.isNotEmpty() -> {
                        val id = ref.queued.keys.elementAt(random.nextInt(ref.queued.size))
                        sut.cancel(id) shouldBe true
                        ref.queued.remove(id)
                    }

                    op < 70 && ref.queued.isNotEmpty() -> {
                        val id = ref.queued.keys.elementAt(random.nextInt(ref.queued.size))
                        val p = random.nextInt(0, 3)
                        sut.reprioritise(id, p) shouldBe true
                        ref.queued[id] = ref.queued.getValue(id).copy(priority = p)
                    }

                    op < 90 && ref.running.isNotEmpty() -> {
                        val id = ref.running.keys.elementAt(random.nextInt(ref.running.size))
                        sut.finished(id) shouldBe true
                        ref.running.remove(id)
                    }

                    op < 93 -> {
                        val p = random.nextInt(1, 5)
                        sut.maxParallel = p
                        ref.maxParallel = p
                    }

                    else -> Unit
                }
                sut.dispatch() shouldBe ref.dispatch()
                sut.runningCount shouldBe ref.running.size
                sut.queuedCount shouldBe ref.queued.size
                (sut.runningCount <= sut.maxParallel || ref.running.size > ref.maxParallel) shouldBe true
            }
        }
    }

    @Test
    fun `priority first, FIFO within priority, per-host cap`() {
        val s = JobScheduler(maxParallel = 3, perHostCap = 2)
        s.enqueue(JobScheduler.Entry(1, "a", 0, 1))
        s.enqueue(JobScheduler.Entry(2, "a", 0, 2))
        s.enqueue(JobScheduler.Entry(3, "a", 5, 3))
        s.enqueue(JobScheduler.Entry(4, "b", 0, 4))
        s.dispatch().map { it.id } shouldBe listOf(3, 1, 4)
        s.dispatch() shouldBe emptyList()
        s.finished(3)
        s.dispatch().map { it.id } shouldBe listOf(2)
    }

    @Test
    fun `lowering per-host cap and re-enqueueing behave`() {
        val s = JobScheduler(maxParallel = 4, perHostCap = 2)
        (1L..4L).forEach { s.enqueue(JobScheduler.Entry(it, "a", 0, it)) }
        s.perHostCap = 1
        s.dispatch().map { it.id } shouldBe listOf(1)
        s.isRunning(1) shouldBe true
        s.isQueued(2) shouldBe true
        s.cancel(99) shouldBe false
        s.reprioritise(99, 1) shouldBe false
        s.finished(99) shouldBe false
        shouldThrow<IllegalArgumentException> { s.enqueue(JobScheduler.Entry(1, "a", 0, 9)) }
    }
}
