package io.loadify.feature.get.home

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * Get screen state.
 *
 * @property linkCount distinct links found in the field: 0 disables Analyze, >1 offers a batch.
 * @property showInvalid the user tried to use text that has no web link in it.
 * @property clipboardLink short label of a new link on the clipboard, or null.
 */
@Immutable
data class GetUiState(
    val linkCount: Int = 0,
    val showInvalid: Boolean = false,
    val clipboardLink: String? = null,
    val recent: ImmutableList<RecentItem> = persistentListOf(),
)

/** A "Recently kept" row: tap opens the saved file. */
@Immutable
data class RecentItem(
    val id: Long,
    val title: String,
    val meta: String,
    val thumbnailUrl: String?,
    val isAudio: Boolean,
    val uri: String,
    val mime: String,
)

sealed interface GetEffect {
    data class Analyze(val url: String) : GetEffect

    data class Batch(val urls: List<String>) : GetEffect

    data class OpenFile(val uri: String, val mime: String) : GetEffect
}
