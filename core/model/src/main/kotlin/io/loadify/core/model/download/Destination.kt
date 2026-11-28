package io.loadify.core.model.download

import kotlinx.serialization.Serializable

/** Where a finished file goes. */
@Serializable
sealed interface Destination {
    val type: DestinationType

    /** `Download/Movies/Music` + `/Loadify` via MediaStore (API 29+). */
    @Serializable
    data object MediaStoreDefault : Destination {
        override val type: DestinationType get() = DestinationType.MEDIASTORE
    }

    /** A folder the user picked through SAF; [treeUri] is a persisted tree permission. */
    @Serializable
    data class SafTree(val treeUri: String) : Destination {
        override val type: DestinationType get() = DestinationType.SAF_TREE
    }

    /** Public directory path on API 26-28 (`WRITE_EXTERNAL_STORAGE`, maxSdk 28). */
    @Serializable
    data class LegacyPath(val relativeDir: String) : Destination {
        override val type: DestinationType get() = DestinationType.LEGACY_PATH
    }
}
