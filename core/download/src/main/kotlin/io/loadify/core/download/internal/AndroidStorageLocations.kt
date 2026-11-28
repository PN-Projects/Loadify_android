package io.loadify.core.download.internal

import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.loadify.core.data.repository.JobRepository
import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.download.SaveLocationInfo
import io.loadify.core.download.SaveMode
import io.loadify.core.download.StorageLocations
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.download.Destination
import io.loadify.core.model.download.DestinationType
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.errorOrNull
import io.loadify.core.model.flatMap
import io.loadify.core.model.getOrNull
import io.loadify.core.model.media.MediaKind
import io.loadify.core.model.onErr
import io.loadify.core.model.outcomeOf
import io.loadify.core.storage.StorageWriter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Singleton
internal class AndroidStorageLocations @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val storage: StorageWriter,
    private val jobs: JobRepository,
    private val dispatchers: AppDispatchers,
    private val logger: AppLogger,
) : StorageLocations {

    override suspend fun default(): Destination {
        val s = settings.settings.first()
        val uri = s.saveLocationUri
        return if (s.saveLocationType == DestinationType.SAF_TREE && uri != null) {
            Destination.SafTree(uri)
        } else {
            Destination.MediaStoreDefault
        }
    }

    override suspend fun freeBytes(dest: Destination): Long? = storage.freeBytes(dest).getOrNull()

    override suspend fun validate(dest: Destination): Outcome<Unit, AppError> = storage.validate(dest)

    override suspend fun adopt(treeUri: String): Outcome<Destination.SafTree, AppError> =
        withContext(dispatchers.io) {
            outcomeOf({ AppError.DestInvalid(it) }) {
                // Read + write only; no other flags are ever requested for picked folders.
                context.contentResolver.takePersistableUriPermission(treeUri.toUri(), GRANT_FLAGS)
            }
        }.flatMap {
            val dest = Destination.SafTree(treeUri)
            storage.validate(dest).flatMap { Outcome.Ok(dest) }
        }

    override suspend fun info(kind: MediaKind?): SaveLocationInfo {
        val s = settings.settings.first()
        val folder = s.saveLocationUri?.let(Destination::SafTree)
        val mode = when {
            s.askEveryTime -> SaveMode.ASK
            s.saveLocationType == DestinationType.SAF_TREE && folder != null -> SaveMode.FOLDER
            else -> SaveMode.DEFAULT
        }
        val current = if (mode == SaveMode.FOLDER && folder != null) folder else Destination.MediaStoreDefault
        val problem = if (mode == SaveMode.FOLDER && folder != null) validate(folder).errorOrNull() else null
        return SaveLocationInfo(
            mode = mode,
            defaultLabel = label(Destination.MediaStoreDefault, kind),
            folderLabel = folder?.let { label(it, kind) },
            freeBytes = if (mode == SaveMode.ASK || problem != null) null else freeBytes(current),
            folderProblem = problem,
        )
    }

    override suspend fun chooseDefault(): Outcome<Unit, AppError> {
        val previous = settings.settings.first().saveLocationUri
        return settings.update {
            it.copy(saveLocationType = DestinationType.MEDIASTORE, saveLocationUri = null, askEveryTime = false)
        }.flatMap {
            previous?.let { uri -> releaseIfUnused(uri) }
            Outcome.Ok(Unit)
        }
    }

    override suspend fun chooseFolder(treeUri: String): Outcome<Destination.SafTree, AppError> {
        val previous = settings.settings.first().saveLocationUri
        return adopt(treeUri).flatMap { dest ->
            settings.update {
                it.copy(saveLocationType = DestinationType.SAF_TREE, saveLocationUri = treeUri, askEveryTime = false)
            }.flatMap {
                if (previous != null && previous != treeUri) releaseIfUnused(previous)
                Outcome.Ok(dest)
            }
        }
    }

    override suspend fun chooseAskEveryTime(): Outcome<Unit, AppError> =
        settings.update { it.copy(askEveryTime = true) }.flatMap { Outcome.Ok(Unit) }

    override suspend fun releaseIfUnused(treeUri: String) {
        val s = settings.settings.first()
        if (s.saveLocationUri == treeUri) return
        val target = Destination.SafTree(treeUri)
        val stillNeeded = jobs.byStatus(UNFINISHED).any { it.destination == target }
        if (stillNeeded) return
        withContext(dispatchers.io) {
            outcomeOf({ AppError.DestInvalid(it) }) {
                context.contentResolver.releasePersistableUriPermission(treeUri.toUri(), GRANT_FLAGS)
            }.onErr { logger.warn(TAG, "Folder grant already gone", it.cause) }
        }
    }

    override suspend fun releaseUnusedGrants() {
        val keep = HashSet<String>()
        settings.settings.first().saveLocationUri?.let(keep::add)
        jobs.byStatus(UNFINISHED).mapNotNullTo(keep) { (it.destination as? Destination.SafTree)?.treeUri }
        withContext(dispatchers.io) {
            val resolver = context.contentResolver
            resolver.persistedUriPermissions
                .map { it.uri }
                .filter { it.toString() !in keep }
                .forEach { uri ->
                    outcomeOf({
                        AppError.DestInvalid(it)
                    }) { resolver.releasePersistableUriPermission(uri, GRANT_FLAGS) }
                        .onErr { logger.warn(TAG, "Could not give back a folder grant", it.cause) }
                }
        }
    }

    override fun label(dest: Destination, kind: MediaKind?): String = when (dest) {
        Destination.MediaStoreDefault -> SaveLabels.default(kind, LOADIFY)
        is Destination.LegacyPath -> SaveLabels.default(kind, dest.relativeDir)
        is Destination.SafTree -> SaveLabels.tree(treeDocumentId(dest.treeUri))
    }

    private fun treeDocumentId(treeUri: String): String? =
        runCatching { DocumentsContract.getTreeDocumentId(treeUri.toUri()) }.getOrNull()

    private companion object {
        const val TAG = "StorageLocations"
        const val LOADIFY = "Loadify"
        const val GRANT_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        /** Jobs that may still write to their destination (FAILED can be retried). */
        val UNFINISHED: Set<JobStatus> = JobStatus.ACTIVE + JobStatus.FAILED
    }
}

/** Pure folder-label rules, separated from Android so they are unit-testable. */
internal object SaveLabels {
    private const val PRIMARY = "primary"

    fun default(kind: MediaKind?, folder: String): String = when (kind) {
        MediaKind.VIDEO -> "Movies/$folder"
        MediaKind.AUDIO -> "Music/$folder"
        null -> "Movies or Music/$folder"
    }

    /**
     * Labels an external-storage document id: `primary:Movies/Clips` → "Movies/Clips",
     * `primary:` → "Internal storage", `1A2B-3C4D:Videos` → "SD card/Videos". Other providers use
     * opaque ids, so they get a generic label instead of a meaningless string.
     */
    fun tree(documentId: String?): String {
        val id = documentId ?: return "Chosen folder"
        val colon = id.indexOf(':')
        if (colon <= 0) return "Chosen folder"
        val volume = id.substring(0, colon)
        val path = id.substring(colon + 1).trim('/')
        val root = if (volume == PRIMARY) "Internal storage" else "SD card"
        return when {
            path.isEmpty() -> root
            volume == PRIMARY -> path
            else -> "$root/$path"
        }
    }
}
