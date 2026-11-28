package io.loadify.core.storage.internal

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.download.Destination
import io.loadify.core.model.media.MediaKind
import io.loadify.core.model.outcomeOf
import io.loadify.core.storage.SavedFile
import io.loadify.core.storage.StorageWriter
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.withContext

@Singleton
internal class AndroidStorageWriter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: AppDispatchers,
) : StorageWriter {
    private val resolver: ContentResolver get() = context.contentResolver

    /** Larger app-private volume first, falling back to internal storage. */
    private val stagingRoot: File by lazy {
        val external = context.getExternalFilesDir(null)
            ?.takeIf { Environment.getExternalStorageState(it) == Environment.MEDIA_MOUNTED }
        File(external ?: context.filesDir, STAGING)
    }

    override fun stagingDir(uuid: String): File {
        require(SAFE_UUID.matches(uuid)) { "unexpected staging id" }
        return File(stagingRoot, uuid).apply { mkdirs() }
    }

    override fun stagingUuids(): Set<String> = stagingRoot.list().orEmpty().toHashSet()

    override fun deleteStaging(uuid: String) {
        if (SAFE_UUID.matches(uuid)) File(stagingRoot, uuid).deleteRecursively()
    }

    override fun freeStagingBytes(): Long = stagingRoot.apply { mkdirs() }.let { StatFs(it.path).availableBytes }

    override suspend fun freeBytes(dest: Destination): Outcome<Long?, AppError> = withContext(dispatchers.io) {
        outcomeOf(StorageErrors::map) {
            when (dest) {
                Destination.MediaStoreDefault, is Destination.LegacyPath -> externalFree()
                is Destination.SafTree -> if (isPrimaryVolume(dest.treeUri.toUri())) externalFree() else null
            }
        }
    }

    override suspend fun validate(dest: Destination): Outcome<Unit, AppError> = withContext(dispatchers.io) {
        outcomeOf(StorageErrors::map) {
            when (dest) {
                is Destination.SafTree -> {
                    validateTree(dest.treeUri.toUri())
                }

                Destination.MediaStoreDefault, is Destination.LegacyPath -> {
                    if (usesLegacyStorage()) requireLegacyPermission()
                }
            }
            Unit
        }
    }

    override suspend fun save(
        src: File,
        dest: Destination,
        desiredName: String,
        kind: MediaKind?,
    ): Outcome<SavedFile, AppError> =
        withContext(dispatchers.io) {
            when (val sink = outcomeOf(StorageErrors::map) { sinkFor(dest, kind) }) {
                is Outcome.Err -> sink
                is Outcome.Ok -> Finalizer.save(sink.value, src, desiredName, mimeOf(src, kind))
            }
        }

    override suspend fun delete(uri: String): Outcome<Unit, AppError> = withContext(dispatchers.io) {
        outcomeOf(StorageErrors::map) {
            val parsed = uri.toUri()
            when (parsed.scheme) {
                ContentResolver.SCHEME_FILE -> parsed.path?.let { File(it).delete() }

                else -> if (DocumentsContract.isDocumentUri(context, parsed)) {
                    DocumentsContract.deleteDocument(resolver, parsed)
                } else {
                    resolver.delete(parsed, null, null)
                }
            }
            Unit
        }
    }

    override suspend fun exists(uri: String): Boolean = withContext(dispatchers.io) {
        val parsed = uri.toUri()
        val result = outcomeOf(StorageErrors::map) {
            when (parsed.scheme) {
                ContentResolver.SCHEME_FILE -> parsed.path?.let { File(it).exists() } == true

                else -> resolver.query(parsed, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
                    ?.use { it.moveToFirst() } == true
            }
        }
        // Revoked access or a vanished provider means "not reachable", which History shows as missing.
        (result as? Outcome.Ok)?.value == true
    }

    private fun sinkFor(dest: Destination, kind: MediaKind?): Sink = when (dest) {
        is Destination.SafTree -> {
            val tree = validateTree(dest.treeUri.toUri())
            SafSink(resolver, tree)
        }

        Destination.MediaStoreDefault -> defaultSink(kind, LOADIFY)

        is Destination.LegacyPath -> defaultSink(kind, dest.relativeDir)
    }

    private fun defaultSink(kind: MediaKind?, folder: String): Sink {
        val standardDir = when (kind) {
            MediaKind.VIDEO -> Environment.DIRECTORY_MOVIES
            MediaKind.AUDIO -> Environment.DIRECTORY_MUSIC
            null -> Environment.DIRECTORY_DOWNLOADS
        }
        val relative = "$standardDir/$folder"
        if (usesLegacyStorage()) {
            requireLegacyPermission()
            @Suppress("DEPRECATION") // The documented API for Android 8–9 public directories.
            val dir = File(Environment.getExternalStoragePublicDirectory(standardDir), folder)
            return LegacySink(context, dir, relative)
        }
        return mediaStoreSink(kind, relative)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun mediaStoreSink(kind: MediaKind?, relative: String): Sink {
        val volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
        val collection = when (kind) {
            MediaKind.VIDEO -> MediaStore.Video.Media.getContentUri(volume)
            MediaKind.AUDIO -> MediaStore.Audio.Media.getContentUri(volume)
            null -> MediaStore.Downloads.getContentUri(volume)
        }
        return MediaStoreSink(resolver, collection, relative)
    }

    /** Persisted write grant + an existing, writable tree; otherwise DEST_INVALID (re-pick prompt). */
    private fun validateTree(treeUri: Uri): DocumentFile {
        val granted = resolver.persistedUriPermissions.any { it.uri == treeUri && it.isWritePermission }
        val tree = DocumentFile.fromTreeUri(context, treeUri)
        if (!granted || tree?.isWritableDirectory() != true) throw SecurityException("Folder access lost")
        return requireNotNull(tree)
    }

    private fun DocumentFile.isWritableDirectory(): Boolean = exists() && canWrite()

    private fun usesLegacyStorage(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q

    private fun requireLegacyPermission() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) throw SecurityException("Storage permission not granted")
    }

    @Suppress("DEPRECATION") // StatFs on the primary external volume; no non-deprecated path accessor exists.
    private fun externalFree(): Long = StatFs(Environment.getExternalStorageDirectory().path).availableBytes

    private fun isPrimaryVolume(treeUri: Uri): Boolean =
        DocumentsContract.getTreeDocumentId(treeUri).startsWith("primary:")

    private fun mimeOf(file: File, kind: MediaKind?): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())
            ?: when (kind) {
                MediaKind.VIDEO -> "video/*"
                MediaKind.AUDIO -> "audio/*"
                null -> "application/octet-stream"
            }

    private companion object {
        const val STAGING = "staging"
        const val LOADIFY = "Loadify"
        val SAFE_UUID = Regex("[A-Za-z0-9-]{1,64}")
    }
}
