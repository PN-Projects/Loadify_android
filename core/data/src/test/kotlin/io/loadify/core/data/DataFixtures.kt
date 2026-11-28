package io.loadify.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.loadify.core.data.db.LoadifyDatabase
import io.loadify.core.data.repository.NewJob
import io.loadify.core.model.download.Destination
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.MediaKind

internal object DataFixtures {
    fun db(): LoadifyDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        LoadifyDatabase::class.java,
    ).allowMainThreadQueries().build()

    fun job(
        i: Int,
        kind: MediaKind = MediaKind.VIDEO,
        title: String = "Title $i",
        host: String = "youtube.com",
        destination: Destination = Destination.MediaStoreDefault,
        key: String = "https://youtube.com/watch?v=$i",
    ) = NewJob(
        uuid = "uuid-$i",
        sourceUrl = "https://youtu.be/$i",
        probeUrl = "https://www.youtube.com/watch?v=$i",
        canonicalKey = key,
        host = host,
        extractor = "Youtube",
        title = title,
        uploader = "Uploader $i",
        thumbnailUrl = null,
        durationSec = 60,
        mediaKind = kind,
        selection = FormatSelection(kind = kind, qualityLabel = "1080p", videoFormatId = "137", audioFormatId = "140"),
        engineArgs = listOf("--force-ipv4"),
        playlistItem = null,
        destination = destination,
        estimatedBytes = 1_000L * i,
    )
}
