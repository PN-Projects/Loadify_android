package io.loadify.core.engine.internal

import io.loadify.core.engine.EngineEvent

/**
 * Folds per-stream progress lines into whole-job progress. yt-dlp downloads video and audio as
 * separate files, each restarting at 0 bytes; the user sees one bar.
 *
 * Maintains running sums so each [update] is O(1) amortised (one hash-map write per line).
 * Not thread-safe: owned by the single collector of one process.
 *
 * Invariants: reported downloaded bytes never decrease; total, when known, is never below
 * downloaded.
 *
 * @param selectionEstimate size estimate chosen on the Options screen, used until real totals arrive.
 */
internal class ProgressAggregator(private val selectionEstimate: Long?) {
    private class Stream(var downloaded: Long, var total: Long?)

    private val streams = HashMap<String, Stream>()
    private var downloadedSum = 0L
    private var knownTotalSum = 0L
    private var lastReported = 0L

    fun update(line: OutputLine.Download): EngineEvent.Progress {
        val stream = streams.getOrPut(line.formatId) { Stream(0, null) }
        val newDownloaded = (line.downloadedBytes ?: stream.downloaded).coerceAtLeast(stream.downloaded)
        downloadedSum += newDownloaded - stream.downloaded
        stream.downloaded = newDownloaded

        val newTotal = line.totalBytes ?: line.totalBytesEstimate
        if (newTotal != null) {
            knownTotalSum += newTotal - (stream.total ?: 0)
            stream.total = newTotal
        }
        if (line.isFinished) {
            // The finished size is exact; fold any estimate error out of the sum.
            knownTotalSum += stream.downloaded - (stream.total ?: 0)
            stream.total = stream.downloaded
        }

        lastReported = maxOf(lastReported, downloadedSum)
        val total = listOfNotNull(knownTotalSum.takeIf { it > 0 }, selectionEstimate).maxOrNull()
        return EngineEvent.Progress(
            downloadedBytes = lastReported,
            totalBytes = total?.coerceAtLeast(lastReported),
            engineSpeed = line.speed,
            engineEtaSec = line.etaSec,
        )
    }
}
