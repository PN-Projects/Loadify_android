package io.loadify.core.algo

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import io.loadify.core.algo.cache.LruTtlCache
import io.loadify.core.algo.progress.CheckpointGate
import io.loadify.core.algo.progress.Formatters
import io.loadify.core.algo.progress.IntervalGate
import io.loadify.core.algo.progress.SpeedEtaEstimator
import io.loadify.core.algo.retry.Backoff
import io.loadify.core.algo.search.DayKey
import io.loadify.core.algo.search.FtsQuery
import io.loadify.core.algo.select.RangeParser
import java.time.ZoneId
import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class SmallAlgorithmsTest {

    // --- A8 RangeParser ---

    /** Naive oracle: expand each valid token to a set of ints. */
    private fun naive(text: String, n: Int): Set<Int> {
        val out = HashSet<Int>()
        for (token in text.split(',', ' ', '\t', '\n').filter { it.isNotEmpty() }) {
            val m = Regex("""(\d*)-(\d*)|(\d+)""").matchEntire(token) ?: continue
            val (a, b) = if (m.groupValues[3].isNotEmpty()) {
                m.groupValues[3].toLongOrNull() to m.groupValues[3].toLongOrNull()
            } else {
                (m.groupValues[1].ifEmpty { "1" }.toLongOrNull()) to (m.groupValues[2].ifEmpty { "$n" }.toLongOrNull())
            }
            if (m.groupValues[1].isEmpty() && m.groupValues[2].isEmpty() && m.groupValues[3].isEmpty()) continue
            if (a == null || b == null || a < 1 || b < 1 || a > b || a > n) continue
            for (i in a..minOf(b, n.toLong())) out += i.toInt()
        }
        return out
    }

    @Test
    fun `range parser matches the naive expansion`() = runTest {
        val tokens = listOf("1", "5", "1-5", "3-", "-4", "8-2", "0", "x", "99", "2-99", "-", "7,", " ", "10-12")
        checkAll(2_000, Arb.list(Arb.int(tokens.indices), 0..8), Arb.int(1..30)) { picks, n ->
            val text = picks.joinToString(", ") { tokens[it] }
            val result = RangeParser.parse(text, n)
            val selected = (0 until n).filter { result.selection[it] }.map { it + 1 }.toSet()
            selected shouldBe naive(text, n)
            result.count shouldBe selected.size
        }
    }

    @Test
    fun `range errors carry spans for highlighting`() {
        val text = "1-3, abc, 30"
        val result = RangeParser.parse(text, 24)
        result.errors.map { it.token } shouldBe listOf("abc", "30")
        result.errors.first().let { text.substring(it.start, it.end) } shouldBe "abc"
        RangeParser.merge(listOf(intArrayOf(5, 6), intArrayOf(1, 2), intArrayOf(3, 3))).map { it.toList() } shouldBe
            listOf(listOf(1, 3), listOf(5, 6))
    }

    @Test
    fun `range format is the canonical inverse of parse`() = runTest {
        RangeParser.format(RangeParser.parse("10-12, 1-5, 8, 4", 24).selection) shouldBe "1-5,8,10-12"
        RangeParser.format(java.util.BitSet()) shouldBe ""
        checkAll(Arb.list(Arb.int(0..63), 0..40)) { bits ->
            val set = java.util.BitSet().apply { bits.forEach(::set) }
            val text = RangeParser.format(set)
            val back = RangeParser.parse(text, 64)
            back.errors shouldBe emptyList()
            back.selection shouldBe set
        }
    }

    // --- A9 LruTtlCache ---

    @Test
    fun `lru evicts least recently used and ttl expires`() {
        val clock = TestClock()
        val cache = LruTtlCache<String, Int>(capacity = 2, ttlMillis = 1000, clock = clock)
        cache.put("a", 1)
        cache.put("b", 2)
        cache.get("a") shouldBe 1
        cache.put("c", 3)
        cache.get("b") shouldBe null
        cache.get("a") shouldBe 1
        clock.millis = 1000
        cache.get("a") shouldBe null
        cache.size shouldBe 1
        cache.remove("c") shouldBe 3
        cache.put("d", 4)
        cache.clear()
        cache.size shouldBe 0
    }

    // --- A10 Backoff ---

    @Test
    fun `backoff stays within full-jitter bounds and is deterministic`() = runTest {
        checkAll(1_000, Arb.int(0..4), Arb.long()) { attempt, seed ->
            val b = Backoff(random = Random(seed))
            val delay = requireNotNull(b.delayMillis(attempt))
            (delay in 0..minOf(60_000L, 2_000L shl attempt)) shouldBe true
            Backoff(random = Random(seed)).delayMillis(attempt) shouldBe delay
        }
        val b = Backoff()
        b.delayMillis(5) shouldBe null
        b.delayMillis(-1) shouldBe null
        b.delayMillis(0, retryAfterSec = 3) shouldBe 3_000
        b.delayMillis(0, retryAfterSec = 9_999) shouldBe 60_000
        Backoff(baseMillis = 1, capMillis = Long.MAX_VALUE, maxAttempts = 100).upperBound(99) shouldBe Long.MAX_VALUE
    }

    // --- A6 SpeedEtaEstimator ---

    /** Regression (manual test M11): bursty progress under a rate limit overstated the speed. */
    @Test
    fun `bursty progress reports the average rate, not the burst rate`() {
        // Each second: 500 KB arrive in 50 ms as 10 lines (10 MB/s bursts), then 950 ms of silence.
        val est = SpeedEtaEstimator()
        var speed = 0.0
        var bytes = 0L
        for (second in 0 until 30) {
            for (line in 1..10) {
                bytes += 50_000
                val t = second * 1_000_000_000L + line * 5_000_000L
                speed = est.sample(t, bytes, 100_000_000).speedBytesPerSec ?: speed
            }
        }
        // True average is 500 KB/s; allow the last burst's partial effect.
        (speed in 300_000.0..900_000.0) shouldBe true
    }

    @Test
    fun `steady input converges, eta counts down, garbage never yields NaN`() = runTest {
        val est = SpeedEtaEstimator()
        var last: SpeedEtaEstimator.Estimate? = null
        for (s in 0..10) last = est.sample(s * 1_000_000_000L, s * 1_000_000L, 20_000_000L)
        requireNotNull(last).speedBytesPerSec shouldBe 1_000_000.0
        last.etaSec shouldBe 10
        checkAll(1_000, Arb.list(Arb.long(-5L..5_000_000_000L), 1..20), Arb.list(Arb.long(-5L..50_000_000L), 20..20)) {
                times,
                bytes,
            ->
            val e = SpeedEtaEstimator()
            times.forEachIndexed { i, t ->
                val r = e.sample(t, bytes[i], 40_000_000)
                r.speedBytesPerSec?.isFinite()?.let { it shouldBe true }
                r.etaSec?.let { (it >= 0) shouldBe true }
            }
        }
    }

    @Test
    fun `eta hidden when total unknown or too slow`() {
        val e = SpeedEtaEstimator()
        e.sample(0, 0, null)
        e.sample(1_000_000_000, 100, null).etaSec shouldBe null
        val slow = SpeedEtaEstimator()
        slow.sample(0, 0, 1_000_000)
        slow.sample(1_000_000_000, 10, 1_000_000).etaSec shouldBe null
    }

    // --- A12 gates ---

    @Test
    fun `checkpoint gate writes on time, percent delta or stage change`() {
        val gate = CheckpointGate()
        gate.shouldWrite(0, 0f, "dl") shouldBe true
        gate.shouldWrite(100, 0.5f, "dl") shouldBe false
        gate.shouldWrite(200, 1.5f, "dl") shouldBe true
        gate.shouldWrite(300, 1.6f, "merge") shouldBe true
        gate.shouldWrite(400, 1.7f, "merge") shouldBe false
        gate.shouldWrite(2_000_000_400, 1.7f, "merge") shouldBe true
        val interval = IntervalGate(1_000)
        interval.tryPass(0) shouldBe true
        interval.tryPass(999) shouldBe false
        interval.tryPass(1_000) shouldBe true
    }

    // --- A7 search helpers ---

    @Test
    fun `fts query keeps only letters and digits as prefix tokens`() = runTest {
        FtsQuery.build("Lens  bends-light!") shouldBe "lens* bends* light*"
        FtsQuery.build("\"OR\" NEAR*") shouldBe "or* near*"
        FtsQuery.build("  ;; ") shouldBe null
        FtsQuery.build("Café 東京") shouldBe "café* 東京*"
        checkAll(1_000, Arb.string(0..80)) { s ->
            FtsQuery.build(s)?.let { q ->
                q shouldNotContain "\""
                q.split(' ').all { t -> t.endsWith("*") && t.dropLast(1).all { it.isLetterOrDigit() } } shouldBe true
            }
        }
    }

    @Test
    fun `day keys and relative labels`() {
        val utc = ZoneId.of("UTC")
        val today = DayKey.epochDay(1_700_000_000_000, utc)
        DayKey.relative(today, today) shouldBe DayKey.Relative.TODAY
        DayKey.relative(today - 1, today) shouldBe DayKey.Relative.YESTERDAY
        DayKey.relative(today - 5, today) shouldBe DayKey.Relative.OLDER
        DayKey.date(today).toString() shouldBe "2023-11-14"
    }

    // --- formatters ---

    @Test
    fun `formatters match the reference screens`() {
        Formatters.bytes(148_000_000) shouldBe "148 MB"
        Formatters.bytes(1_400_000_000) shouldBe "1.4 GB"
        Formatters.bytes(512) shouldBe "512 B"
        Formatters.bytes(-3) shouldBe "0 B"
        Formatters.speed(8_400_000.0) shouldBe "8.4 MB/s"
        Formatters.speed(Double.NaN) shouldBe "0.0 B/s"
        Formatters.duration(11) shouldBe "0:11"
        Formatters.duration(768) shouldBe "12:48"
        Formatters.duration(3723) shouldBe "1:02:03"
    }
}
