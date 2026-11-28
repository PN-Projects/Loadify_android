package io.loadify.core.download

import io.loadify.core.algo.progress.Formatters
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.media.AudioFormat
import io.loadify.core.model.media.MediaKind

/**
 * Shared display text for jobs (Get "Recently kept", Active, History) so every screen formats a
 * job the same way: "1080p MP4 · 148 MB". Pure, O(1).
 */
object JobText {
    private const val SEPARATOR = " · "

    fun meta(job: DownloadJob): String {
        val parts = buildList {
            if (job.mediaKind == MediaKind.VIDEO) {
                add("${job.selection.qualityLabel} ${container(job)}")
            } else {
                add(container(job))
            }
            job.totalBytes?.takeIf { it > 0 }?.let { add(Formatters.bytes(it)) }
        }
        return parts.joinToString(SEPARATOR)
    }

    /** Container shown to people: the real file extension once saved, else what was asked for. */
    fun container(job: DownloadJob): String {
        val saved = job.finalName?.substringAfterLast('.', "")?.takeIf { it.isNotEmpty() }
        return when {
            saved != null -> saved.uppercase()
            job.mediaKind == MediaKind.VIDEO -> job.selection.container.label
            job.selection.audioFormat == AudioFormat.ORIGINAL -> "Audio"
            else -> job.selection.audioFormat.label
        }
    }

    /** MIME type for opening the saved file, from the requested output. */
    fun mime(job: DownloadJob): String = when (job.mediaKind) {
        MediaKind.VIDEO -> job.selection.container.mime
        MediaKind.AUDIO -> job.selection.audioFormat.mime
    }
}
