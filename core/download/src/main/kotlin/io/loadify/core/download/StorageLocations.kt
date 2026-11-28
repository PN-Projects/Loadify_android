package io.loadify.core.download

import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.download.Destination
import io.loadify.core.model.media.MediaKind

/**
 * Save locations for the Options screen and Settings.
 * Features never see `StorageWriter`; this is the narrow, UI-facing part of it, and the one place
 * that changes the save-location settings, so folder grants are handled the same way everywhere.
 */
interface StorageLocations {
    /** Where downloads go when the user does not choose (Settings → Save location). */
    suspend fun default(): Destination

    /** Free bytes at [dest], or null when the provider cannot say (non-primary SAF volumes). */
    suspend fun freeBytes(dest: Destination): Long?

    /** Checks the destination is still writable (a persisted SAF grant can be revoked). */
    suspend fun validate(dest: Destination): Outcome<Unit, AppError>

    /**
     * Takes a persistable read/write grant on a folder the user just picked in the system picker
     * and validates it, without changing settings (one-off "Ask every time" downloads).
     */
    suspend fun adopt(treeUri: String): Outcome<Destination.SafTree, AppError>

    /** What the Save-location sheet shows for [kind] (labels, free space, a lost-folder problem). */
    suspend fun info(kind: MediaKind?): SaveLocationInfo

    /** Settings → Default. Gives back the previous folder grant if nothing else needs it. */
    suspend fun chooseDefault(): Outcome<Unit, AppError>

    /** Settings → this folder (adopts it first). Gives back the previous folder grant if unused. */
    suspend fun chooseFolder(treeUri: String): Outcome<Destination.SafTree, AppError>

    /** Settings → Ask every time. The saved folder stays as the picker's starting point. */
    suspend fun chooseAskEveryTime(): Outcome<Unit, AppError>

    /**
     * Gives back the grant on [treeUri] unless a saved setting or an unfinished job still uses it
     * (least privilege: no folder access is kept that nothing needs).
     */
    suspend fun releaseIfUnused(treeUri: String)

    /**
     * Gives back every persisted folder grant that neither the saved setting nor an unfinished
     * job uses: one-off "Ask every time" folders once their downloads finish, and anything left
     * behind by a crash. A set difference over the granted list, O(g + j).
     */
    suspend fun releaseUnusedGrants()

    /** Human-readable folder, e.g. "Movies/Loadify" or "SD card/Videos". */
    fun label(dest: Destination, kind: MediaKind?): String
}

/** The three save-location modes. */
enum class SaveMode { DEFAULT, FOLDER, ASK }

/**
 * @property folderLabel label of the saved folder, or null when none was ever picked.
 * @property freeBytes free space where the current mode saves, null when unknown.
 * @property folderProblem set when the saved folder can no longer be written (grant revoked).
 */
data class SaveLocationInfo(
    val mode: SaveMode,
    val defaultLabel: String,
    val folderLabel: String?,
    val freeBytes: Long?,
    val folderProblem: AppError?,
)
