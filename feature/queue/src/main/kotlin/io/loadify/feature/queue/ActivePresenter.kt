package io.loadify.feature.queue

import io.loadify.core.algo.progress.Formatters
import io.loadify.core.algo.url.Redactor
import io.loadify.core.download.ActiveJob
import io.loadify.core.download.JobText
import io.loadify.core.download.NetworkState
import io.loadify.core.model.ErrorCode
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.download.DownloadStage
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.media.MediaKind
import kotlinx.collections.immutable.toImmutableList

/**
 * Turns the durable queue plus live progress into Active-screen rows. Pure: one
 * pass to split cards from waiting rows and one grouping pass, O(n). The input order (priority
 * desc, then oldest first) is kept.
 */
internal object ActivePresenter {
    private const val PERCENT = 100
    private const val SECONDS_PER_MINUTE = 60L
    private const val SECONDS_PER_HOUR = 3_600L

    fun present(jobs: List<ActiveJob>, network: NetworkState, wifiOnly: Boolean): ActiveUiState {
        val cards = ArrayList<JobCard>()
        val queued = ArrayList<DownloadJob>()
        for (active in jobs) {
            if (active.job.status ==
                JobStatus.QUEUED
            ) {
                queued += active.job
            } else {
                cards += card(active, network, wifiOnly)
            }
        }
        return ActiveUiState(
            loading = false,
            runningCount = jobs.count { it.job.status.isInFlight },
            cards = cards.toImmutableList(),
            waiting = waitingRows(queued).toImmutableList(),
        )
    }

    fun card(active: ActiveJob, network: NetworkState, wifiOnly: Boolean): JobCard {
        val job = active.job
        val live = active.progress
        val total = live?.totalBytes ?: job.totalBytes
        val done = live?.downloadedBytes ?: job.downloadedBytes
        val fraction = live?.percent?.let { it / PERCENT } ?: total?.takeIf { it > 0 }?.let { done.toFloat() / it }
        val percent = fraction?.let { (it * PERCENT).toInt().coerceIn(0, PERCENT) }
        val kind = kindOf(job, network, wifiOnly, live?.stage)
        val running = kind == CardKind.RUNNING
        return JobCard(
            id = job.id.value,
            kind = kind,
            title = job.title,
            meta = JobText.meta(job),
            thumbnailUrl = job.thumbnailUrl,
            isAudio = job.mediaKind == MediaKind.AUDIO,
            progress = barFor(kind, fraction),
            percent = percent,
            statusLine = statusFor(kind, job, live?.stage, percent, network),
            speedLine = if (running) speedLine(live?.speedBytesPerSec, done) else null,
            etaLine = if (running) live?.etaSec?.let(::timeLeft) else null,
        )
    }

    /** Indeterminate while starting, or while running with an unknown size; full while processing. */
    private fun barFor(kind: CardKind, fraction: Float?): Float? = when (kind) {
        CardKind.STARTING -> null
        CardKind.PROCESSING -> fraction ?: 1f
        CardKind.RUNNING -> fraction
        else -> fraction ?: 0f
    }

    private fun statusFor(
        kind: CardKind,
        job: DownloadJob,
        stage: DownloadStage?,
        percent: Int?,
        network: NetworkState,
    ): String? = when (kind) {
        CardKind.STARTING -> "Starting…"
        CardKind.RUNNING -> null
        CardKind.PROCESSING -> stageText(job.status, stage)
        CardKind.PAUSED -> listOfNotNull("Paused", percent?.let { "$it%" }).joinToString(" · ")
        CardKind.WAITING_NETWORK -> if (network.connected) "Waiting for Wi-Fi" else "Waiting for a connection"
        CardKind.FAILED, CardKind.FOLDER_LOST -> job.error?.title ?: "Download stopped"
    }

    /** "8.4 MB/s"; bytes so far while the speed is not known yet. The card shows the percent itself. */
    private fun speedLine(speed: Double?, done: Long): String =
        speed?.let(Formatters::speed) ?: Formatters.bytes(done)

    /** Time left in plain words: "About 11 seconds left", "About 3 minutes left", "About 2 hours left". */
    private fun timeLeft(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        val (amount, unit) = when {
            s < SECONDS_PER_MINUTE -> s to "second"
            s < SECONDS_PER_HOUR -> (s + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE to "minute"
            else -> (s + SECONDS_PER_HOUR - 1) / SECONDS_PER_HOUR to "hour"
        }
        return "About $amount $unit${if (amount == 1L) "" else "s"} left"
    }

    private fun kindOf(job: DownloadJob, network: NetworkState, wifiOnly: Boolean, stage: DownloadStage?): CardKind =
        when (job.status) {
            JobStatus.PREPARING -> CardKind.STARTING

            JobStatus.RUNNING -> if (stage?.isPostProcessing == true) CardKind.PROCESSING else CardKind.RUNNING

            JobStatus.POST_PROCESSING, JobStatus.FINALIZING -> CardKind.PROCESSING

            JobStatus.PAUSED -> if (job.error?.code == ErrorCode.DEST_INVALID) CardKind.FOLDER_LOST else CardKind.PAUSED

            JobStatus.INTERRUPTED ->
                if (!network.connected ||
                    (wifiOnly && !network.unmetered)
                ) {
                    CardKind.WAITING_NETWORK
                } else {
                    CardKind.PAUSED
                }

            JobStatus.FAILED -> CardKind.FAILED

            JobStatus.QUEUED, JobStatus.COMPLETED, JobStatus.CANCELED -> CardKind.PAUSED
        }

    private fun stageText(status: JobStatus, stage: DownloadStage?): String = when {
        status == JobStatus.FINALIZING -> "Saving to your folder"
        stage == DownloadStage.CONVERTING -> "Converting audio"
        stage == DownloadStage.EMBEDDING_META -> "Adding tags and cover"
        else -> "Merging audio and video"
    }

    /** Consecutive queued items of one playlist group become one row. */
    fun waitingRows(queued: List<DownloadJob>): List<WaitingRow> {
        val byGroup = LinkedHashMap<String, MutableList<DownloadJob>>()
        for (job in queued) byGroup.getOrPut(job.groupId?.let { "g$it" } ?: "j${job.id.value}") { ArrayList() } += job
        return byGroup.map { (key, members) ->
            val first = members.first()
            val more = members.size - 1
            WaitingRow(
                key = key,
                ids = members.map { it.id.value }.toImmutableList(),
                title = if (more > 0) "${first.title} + $more more" else first.title,
                meta = if (more > 0) "${members.size} from a playlist" else JobText.meta(first),
                thumbnailUrl = first.thumbnailUrl,
                isAudio = first.mediaKind == MediaKind.AUDIO,
                priority = members.maxOf { it.priority },
            )
        }
    }

    fun failure(job: DownloadJob): FailureDetails? {
        val error = job.error ?: return null
        return FailureDetails(
            id = job.id.value,
            title = job.title,
            errorTitle = error.title,
            message = error.message,
            action = error.action,
            details = buildString {
                append(error.code.name).append(" · ").append(Redactor.redactUrl(job.sourceUrl))
                error.detail?.let { append('\n').append(Redactor.redactText(it)) }
            },
            logTail = job.errorLog?.takeIf { it.isNotBlank() },
        )
    }
}
