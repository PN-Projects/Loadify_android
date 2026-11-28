package io.loadify.feature.get.analyze

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Warms the thumbnail cache during Analyzing ("Fetching preview") so Options opens complete. */
interface PreviewLoader {
    suspend fun prefetch(url: String)
}

internal class CoilPreviewLoader @Inject constructor(
    @ApplicationContext private val context: Context,
) : PreviewLoader {
    override suspend fun prefetch(url: String) {
        // Same singleton loader as the Thumbnail composable, so the disk cache entry is shared.
        SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).build())
    }
}
