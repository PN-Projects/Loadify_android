package io.loadify.feature.get.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.loadify.feature.get.analyze.CoilPreviewLoader
import io.loadify.feature.get.analyze.PreviewLoader
import io.loadify.feature.get.home.AndroidClipboardSource
import io.loadify.feature.get.home.ClipboardSource

@Module
@InstallIn(SingletonComponent::class)
internal abstract class GetModule {
    @Binds abstract fun clipboard(impl: AndroidClipboardSource): ClipboardSource

    @Binds abstract fun preview(impl: CoilPreviewLoader): PreviewLoader
}
