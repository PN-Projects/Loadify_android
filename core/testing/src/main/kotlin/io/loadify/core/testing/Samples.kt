// Sample data mirrors real yt-dlp values (ids, sizes, durations); naming each number would hide that.
@file:Suppress("MagicNumber")

package io.loadify.core.testing

import io.loadify.core.model.download.Destination
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.download.JobId
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.MediaInfo
import io.loadify.core.model.media.MediaKind
import io.loadify.core.model.media.PlaylistEntry
import io.loadify.core.model.media.PlaylistInfo
import io.loadify.core.model.media.ProbeResult
import io.loadify.core.model.media.RawFormat
import io.loadify.core.model.media.SubtitleTrack
import io.loadify.core.update.AppRelease
import io.loadify.core.update.ReleaseApk

/** Realistic sample data for feature tests: probe results shaped like yt-dlp output, and jobs. */
object Samples {
    const val MB = 1_000_000L

    /** 2160p / 1080p / 720p H.264 video-only streams plus one AAC audio stream (exact sizes). */
    val youtubeFormats: List<RawFormat> = listOf(
        RawFormat(
            "401",
            "mp4",
            vcodec = "avc1.640033",
            acodec = "none",
            width = 3840,
            height = 2160,
            fps = 30.0,
            filesize =
                404 * MB,
        ),
        RawFormat(
            "137",
            "mp4",
            vcodec = "avc1.640028",
            acodec = "none",
            width = 1920,
            height = 1080,
            fps = 30.0,
            filesize =
                140 * MB,
        ),
        RawFormat(
            "136",
            "mp4",
            vcodec = "avc1.4d401f",
            acodec = "none",
            width = 1280,
            height = 720,
            fps = 30.0,
            filesize =
                68 * MB,
        ),
        RawFormat("140", "m4a", vcodec = "none", acodec = "mp4a.40.2", abr = 129.0, filesize = 8 * MB),
    )

    fun info(
        title: String = "How a lens bends light",
        formats: List<RawFormat> = youtubeFormats,
        subtitles: Map<String, SubtitleTrack> = emptyMap(),
        automaticCaptions: Map<String, SubtitleTrack> = emptyMap(),
        directPlayableUrl: String? = null,
    ) = MediaInfo(
        id = "Ab3kQ9",
        title = title,
        uploader = "Optics Atelier",
        durationSec = 768,
        thumbnailUrl = "https://i.ytimg.com/vi/Ab3kQ9/hqdefault.jpg",
        isLive = false,
        formats = formats,
        subtitles = subtitles,
        automaticCaptions = automaticCaptions,
        extractor = "youtube",
        webpageUrl = "https://www.youtube.com/watch?v=Ab3kQ9",
        directPlayableUrl = directPlayableUrl,
    )

    fun single(
        url: String = "https://youtu.be/Ab3kQ9",
        info: MediaInfo = info(),
        preferAudio: Boolean = false,
    ) = ProbeResult.Single(
        info = info,
        sourceUrl = url,
        probeUrl = url,
        resolvedVia = "direct",
        preferAudio = preferAudio,
    )

    fun playlist(
        url: String = "https://www.youtube.com/playlist?list=PL1",
        count: Int = 5,
        sizeEach: Long? = 100 * MB,
    ) =
        ProbeResult.Playlist(
            info = PlaylistInfo(
                id = "PL1",
                title = "Optics, a short course",
                uploader = "Optics Atelier",
                webpageUrl = url,
                entries = (1..count).map {
                    PlaylistEntry(
                        index = it,
                        id = "v$it",
                        title = "Lesson $it",
                        url = "https://www.youtube.com/watch?v=v$it",
                        durationSec = 600,
                        thumbnailUrl = null,
                        sizeEstimateBytes = sizeEach,
                    )
                },
            ),
            sourceUrl = url,
            probeUrl = url,
            resolvedVia = "direct",
        )

    fun job(
        id: Long,
        title: String = "Clip $id",
        status: JobStatus = JobStatus.COMPLETED,
        kind: MediaKind = MediaKind.VIDEO,
        finishedAt: Long? = 1_000L + id,
        finalUri: String? = "content://media/external/video/media/$id",
        totalBytes: Long? = 148 * MB,
    ) = DownloadJob(
        id = JobId(id),
        uuid = "uuid-$id",
        sourceUrl = "https://example.com/v/$id",
        probeUrl = "https://example.com/v/$id",
        canonicalKey = "https://example.com/v/$id",
        host = "example.com",
        extractor = "generic",
        title = title,
        uploader = null,
        thumbnailUrl = null,
        durationSec = 60,
        mediaKind = kind,
        selection = FormatSelection(kind = kind, qualityLabel = if (kind == MediaKind.VIDEO) "1080p" else "M4A"),
        engineArgs = emptyList(),
        playlistItem = null,
        destination = Destination.MediaStoreDefault,
        finalUri = finalUri,
        finalName = finalUri?.let { if (kind == MediaKind.VIDEO) "$title.mp4" else "$title.m4a" },
        totalBytes = totalBytes,
        downloadedBytes = totalBytes ?: 0,
        status = status,
        error = null,
        errorLog = null,
        priority = 0,
        retryCount = 0,
        groupId = null,
        groupIndex = null,
        createdAt = id,
        startedAt = id,
        finishedAt = finishedAt,
    )

    /** A release newer than the 1.0.1 test build, with an x86_64 APK, like GitHub publishes. */
    fun release(version: String = "1.2.0", withApk: Boolean = true): AppRelease = AppRelease(
        version = version,
        versionCode = version.split('.').let { (a, b, c) -> a.toInt() * 10_000 + b.toInt() * 100 + c.toInt() },
        notes = "* Faster downloads",
        highlights = listOf("Faster downloads"),
        pageUrl = "https://github.com/o/r/releases/tag/v$version",
        apk = if (withApk) {
            ReleaseApk("Loadify-$version-x86_64.apk", "https://github.com/o/r/a.apk", 64 * MB, "a".repeat(64))
        } else {
            null
        },
        checksumsUrl = "https://github.com/o/r/SHA256SUMS.txt",
    )
}
