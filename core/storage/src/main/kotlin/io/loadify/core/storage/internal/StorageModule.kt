package io.loadify.core.storage.internal

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.loadify.core.storage.StorageWriter

@Module
@InstallIn(SingletonComponent::class)
internal abstract class StorageModule {
    @Binds
    abstract fun storageWriter(impl: AndroidStorageWriter): StorageWriter
}
