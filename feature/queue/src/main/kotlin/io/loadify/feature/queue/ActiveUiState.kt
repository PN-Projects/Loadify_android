package io.loadify.feature.queue

import androidx.compose.runtime.Immutable
import io.loadify.core.model.ErrorAction
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** What a card offers, which decides its buttons. */
enum class CardKind { STARTING, RUNNING, PROCESSING, PAUSED, WAITING_NETWORK, FAILED, FOLDER_LOST }

/**
 * One Active card.
 *
 * @property progress 0..1, or null for an indeterminate bar.
 * @property percent whole percent done, for the cancel confirmation; null when unknown.
 */
@Immutable
data class JobCard(
    val id: Long,
    val kind: CardKind,
    val title: String,
    val meta: String,
    val thumbnailUrl: String?,
    val isAudio: Boolean,
    val progress: Float?,
    val percent: Int?,
    val statusLine: String?,
    val speedLine: String?,
    val etaLine: String?,
)

/**
 * A Waiting row. Queued items of one playlist collapse into one row ([ids] > 1).
 * [priority] is the row's place in the queue (highest first), used for reordering.
 */
@Immutable
data class WaitingRow(
    val key: String,
    val ids: ImmutableList<Long>,
    val title: String,
    val meta: String,
    val thumbnailUrl: String?,
    val isAudio: Boolean,
    val priority: Int,
)

/** "Cancel this download? 62 % is done and will be deleted." */
@Immutable
data class CancelPrompt(val id: Long, val title: String, val percent: Int)

/** Failure sheet: cause, one suggested action, copyable details and log tail. */
@Immutable
data class FailureDetails(
    val id: Long,
    val title: String,
    val errorTitle: String,
    val message: String,
    val action: ErrorAction,
    val details: String,
    val logTail: String?,
)

@Immutable
data class ActiveUiState(
    val loading: Boolean = true,
    val runningCount: Int = 0,
    val cards: ImmutableList<JobCard> = persistentListOf(),
    val waiting: ImmutableList<WaitingRow> = persistentListOf(),
    val cancelPrompt: CancelPrompt? = null,
    val failure: FailureDetails? = null,
) {
    val isEmpty: Boolean get() = !loading && cards.isEmpty() && waiting.isEmpty()
}

sealed interface ActiveEffect {
    data class Message(val text: String) : ActiveEffect

    /** A job lost its folder: pick a new one for it. */
    data class PickFolder(val jobId: Long) : ActiveEffect

    data object OpenStorageSettings : ActiveEffect

    data object OpenSettings : ActiveEffect
}
