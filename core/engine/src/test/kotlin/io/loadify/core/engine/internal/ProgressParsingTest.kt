package io.loadify.core.engine.internal

import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.orNull
import io.kotest.property.checkAll
import io.loadify.core.model.download.DownloadStage
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ProgressParsingTest {

    @Test
    fun `download template line`() {
        val line = "LOADIFY_DL|downloading|1048576|10485760|NA|524288.5|17|137"
        val parsed = OutputLineParser.parse(line)
        parsed shouldBe OutputLine.Download("downloading", 1_048_576, 10_485_760, null, 524_288.5, 17, "137")
    }

    @Test
    fun `NA and garbage fields become null, never NaN or negative`() {
        val parsed = OutputLineParser.parse("LOADIFY_DL|downloading|NA|NA|1.2e7|nan|-5|140")
        parsed.shouldBeInstanceOf<OutputLine.Download>()
        parsed.downloadedBytes shouldBe null
        parsed.totalBytesEstimate shouldBe 12_000_000
        parsed.speed shouldBe null
        parsed.etaSec shouldBe null
    }

    @Test
    fun `postprocess template and log prefixes map to stages`() {
        OutputLineParser.parse("LOADIFY_PP|started|Merger") shouldBe OutputLine.Stage(DownloadStage.MERGING)
        OutputLineParser.parse("LOADIFY_PP|started|FFmpegExtractAudio") shouldBe
            OutputLine.Stage(DownloadStage.CONVERTING)
        OutputLineParser.parse("LOADIFY_PP|started|EmbedThumbnail") shouldBe
            OutputLine.Stage(DownloadStage.EMBEDDING_META)
        OutputLineParser.parse("[Merger] Merging formats into \"x.mp4\"") shouldBe
            OutputLine.Stage(DownloadStage.MERGING)
        OutputLineParser.parse("[Metadata] Adding metadata to \"x.mp4\"") shouldBe
            OutputLine.Stage(DownloadStage.EMBEDDING_META)
        OutputLineParser.parse("[youtube] abc: Downloading webpage") shouldBe null
        OutputLineParser.parse("random text") shouldBe null
        OutputLineParser.parse("LOADIFY_DL|too|few") shouldBe null
    }

    @Test
    fun `aggregator sums video and audio streams`() {
        val agg = ProgressAggregator(selectionEstimate = null)
        agg.update(dl("137", 50, 100)).downloadedBytes shouldBe 50
        val v = agg.update(dl("137", 100, 100, "finished"))
        v.downloadedBytes shouldBe 100
        val a = agg.update(dl("140", 10, 20))
        a.downloadedBytes shouldBe 110
        a.totalBytes shouldBe 120
    }

    @Test
    fun `selection estimate fills in until real totals are larger`() {
        val agg = ProgressAggregator(selectionEstimate = 1_000)
        agg.update(dl("137", 10, null)).totalBytes shouldBe 1_000
        agg.update(dl("137", 20, 2_000)).totalBytes shouldBe 2_000
    }

    @Test
    fun `progress never decreases and total never trails downloaded`() = runTest {
        val ids = Arb.element(listOf("137", "140", "251"))
        val bytes = Arb.long(0L..5_000_000L)
        checkAll(1_000, Arb.list(ids, 1..40), Arb.list(bytes, 40..40), Arb.list(bytes.orNull(), 40..40)) {
                order,
                done,
                totals,
            ->
            val agg = ProgressAggregator(selectionEstimate = null)
            var last = 0L
            order.forEachIndexed { i, id ->
                val p = agg.update(dl(id, done[i], totals[i]))
                p.downloadedBytes shouldBeGreaterThanOrEqual last
                p.totalBytes?.let { it shouldBeGreaterThanOrEqual p.downloadedBytes }
                last = p.downloadedBytes
            }
        }
    }

    private fun dl(id: String, done: Long, total: Long?, status: String = "downloading") =
        OutputLine.Download(status, done, total, null, null, null, id)
}
