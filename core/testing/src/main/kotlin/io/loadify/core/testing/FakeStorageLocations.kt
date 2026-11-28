package io.loadify.core.testing

import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.download.SaveLocationInfo
import io.loadify.core.download.SaveMode
import io.loadify.core.download.StorageLocations
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.download.Destination
import io.loadify.core.model.download.DestinationType
import io.loadify.core.model.media.MediaKind
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.first

/**
 * [StorageLocations] that follows [settings] like the real one, with injectable free space,
 * validation and adoption failures, and records of adopted and released folder grants.
 */
class FakeStorageLocations(private val settings: SettingsRepository) : StorageLocations {
    var free: Long? = Long.MAX_VALUE
    var invalid: AppError? = null
    var adoptError: AppError? = null
    val adopted = CopyOnWriteArrayList<String>()
    val released = CopyOnWriteArrayList<String>()
    var sweeps = 0

    override suspend fun default(): Destination {
        val s = settings.settings.first()
        val uri = s.saveLocationUri
        return if (s.saveLocationType == DestinationType.SAF_TREE && uri != null) {
            Destination.SafTree(uri)
        } else {
            Destination.MediaStoreDefault
        }
    }

    override suspend fun freeBytes(dest: Destination): Long? = free

    override suspend fun validate(dest: Destination): Outcome<Unit, AppError> =
        invalid?.let { Outcome.Err(it) } ?: Outcome.Ok(Unit)

    override suspend fun adopt(treeUri: String): Outcome<Destination.SafTree, AppError> {
        adoptError?.let { return Outcome.Err(it) }
        adopted += treeUri
        return Outcome.Ok(Destination.SafTree(treeUri))
    }

    override suspend fun info(kind: MediaKind?): SaveLocationInfo {
        val s = settings.settings.first()
        val mode = when {
            s.askEveryTime -> SaveMode.ASK
            s.saveLocationType == DestinationType.SAF_TREE -> SaveMode.FOLDER
            else -> SaveMode.DEFAULT
        }
        return SaveLocationInfo(
            mode = mode,
            defaultLabel = label(Destination.MediaStoreDefault, kind),
            folderLabel = s.saveLocationUri?.let { label(Destination.SafTree(it), kind) },
            freeBytes = if (mode == SaveMode.ASK) null else free,
            folderProblem = invalid.takeIf { mode == SaveMode.FOLDER },
        )
    }

    override suspend fun chooseDefault(): Outcome<Unit, AppError> {
        val previous = settings.settings.first().saveLocationUri
        settings.update {
            it.copy(saveLocationType = DestinationType.MEDIASTORE, saveLocationUri = null, askEveryTime = false)
        }
        previous?.let { released += it }
        return Outcome.Ok(Unit)
    }

    override suspend fun chooseFolder(treeUri: String): Outcome<Destination.SafTree, AppError> {
        val previous = settings.settings.first().saveLocationUri
        val adoptedDest = adopt(treeUri)
        if (adoptedDest is Outcome.Err) return adoptedDest
        settings.update {
            it.copy(saveLocationType = DestinationType.SAF_TREE, saveLocationUri = treeUri, askEveryTime = false)
        }
        if (previous != null && previous != treeUri) released += previous
        return adoptedDest
    }

    override suspend fun chooseAskEveryTime(): Outcome<Unit, AppError> {
        settings.update { it.copy(askEveryTime = true) }
        return Outcome.Ok(Unit)
    }

    override suspend fun releaseIfUnused(treeUri: String) {
        released += treeUri
    }

    override suspend fun releaseUnusedGrants() {
        sweeps++
    }

    override fun label(dest: Destination, kind: MediaKind?): String = when (dest) {
        is Destination.SafTree -> "Chosen folder"
        else -> if (kind == MediaKind.AUDIO) "Music/Loadify" else "Movies/Loadify"
    }
}
