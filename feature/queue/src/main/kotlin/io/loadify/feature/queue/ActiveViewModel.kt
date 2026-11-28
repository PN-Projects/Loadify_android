package io.loadify.feature.queue

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.loadify.core.algo.schedule.PriorityOrder
import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.download.ActiveJob
import io.loadify.core.download.DownloadManager
import io.loadify.core.download.EngineRepository
import io.loadify.core.download.NetworkMonitor
import io.loadify.core.download.StorageLocations
import io.loadify.core.model.ErrorAction
import io.loadify.core.model.Outcome
import io.loadify.core.model.download.JobId
import io.loadify.feature.queue.navigation.ActiveRoute
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Active screen: the durable queue merged with live progress, plus the cancel
 * confirmation and the Failure sheet. Every command goes through [DownloadManager], which
 * validates it against the job state machine, so a stale tap can never corrupt a job.
 */
@HiltViewModel
class ActiveViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val manager: DownloadManager,
    private val engine: EngineRepository,
    private val locations: StorageLocations,
    network: NetworkMonitor,
    settings: SettingsRepository,
) : ViewModel() {
    private val jobs: StateFlow<List<ActiveJob>?> =
        manager.observeActive().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)
    private val prompt = MutableStateFlow<CancelPrompt?>(null)

    /** Id of the job whose Failure sheet is open; seeded from a "Failed" notification tap. */
    private val failureFor = MutableStateFlow(savedState.toRoute<ActiveRoute>().failedJob)

    private val effects = Channel<ActiveEffect>(Channel.BUFFERED)
    val effect: Flow<ActiveEffect> = effects.receiveAsFlow()

    val state: StateFlow<ActiveUiState> = combine(
        jobs,
        network.state,
        settings.settings.map { it.wifiOnly },
        prompt,
        failureFor,
    ) { list, net, wifiOnly, cancel, failed ->
        if (list == null) return@combine ActiveUiState()
        ActivePresenter.present(list, net, wifiOnly).copy(
            cancelPrompt = cancel,
            failure = failed?.let { id ->
                list.firstOrNull { it.job.id.value == id }?.job?.let(ActivePresenter::failure)
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ActiveUiState())

    fun onPause(id: Long) = command { manager.pause(JobId(id)) }

    fun onResume(id: Long) = command { manager.resume(JobId(id)) }

    /** Cancel deletes partial data, so past halfway it asks first. */
    fun onCancel(id: Long) {
        val card = state.value.cards.firstOrNull { it.id == id }
        val percent = card?.percent
        if (card != null && percent != null && percent > CONFIRM_ABOVE_PERCENT) {
            prompt.value = CancelPrompt(id, card.title, percent)
        } else {
            command { manager.cancel(JobId(id)) }
        }
    }

    fun onConfirmCancel() {
        val id = prompt.value?.id ?: return
        prompt.value = null
        command { manager.cancel(JobId(id)) }
    }

    fun onDismissPrompt() {
        prompt.value = null
    }

    fun onRetry(id: Long) {
        failureFor.update { if (it == id) null else it }
        command { manager.retry(JobId(id)) }
    }

    fun onDismiss(id: Long) {
        failureFor.update { if (it == id) null else it }
        command { manager.dismiss(JobId(id)) }
    }

    fun onDetails(id: Long) {
        failureFor.value = id
    }

    fun onCloseDetails() {
        failureFor.value = null
    }

    /** The Failure sheet's suggested action. */
    fun onFailureAction() {
        val failure = state.value.failure ?: return
        when (failure.action) {
            ErrorAction.Retry -> onRetry(failure.id)

            ErrorAction.UpdateEngine -> viewModelScope.launch {
                when (val updated = engine.update()) {
                    is Outcome.Ok -> onRetry(failure.id)
                    is Outcome.Err -> effects.send(ActiveEffect.Message(updated.error.message))
                }
            }

            ErrorAction.PickNewLocation -> effects.trySend(ActiveEffect.PickFolder(failure.id))

            ErrorAction.FreeSpace -> effects.trySend(ActiveEffect.OpenStorageSettings)

            ErrorAction.OpenSettings -> effects.trySend(ActiveEffect.OpenSettings)

            ErrorAction.None -> onCloseDetails()
        }
    }

    fun onChooseFolder(id: Long) {
        effects.trySend(ActiveEffect.PickFolder(id))
    }

    /** A new folder for a job whose folder became unusable: adopt it and resume there. */
    fun onFolderPicked(id: Long, treeUri: String?) {
        if (treeUri == null) return
        viewModelScope.launch {
            when (val adopted = locations.adopt(treeUri)) {
                is Outcome.Ok -> {
                    failureFor.update { if (it == id) null else it }
                    manager.changeDestination(JobId(id), adopted.value)
                }

                is Outcome.Err -> effects.send(ActiveEffect.Message(adopted.error.message))
            }
        }
    }

    fun onRemoveWaiting(row: WaitingRow) = command { row.ids.forEach { manager.cancel(JobId(it)) } }

    /**
     * Drag-to-reorder in Waiting: [PriorityOrder] picks the fewest priority writes; a collapsed
     * playlist row moves all its items together.
     */
    fun onMove(from: Int, to: Int) {
        val rows = state.value.waiting
        if (from !in rows.indices || to !in rows.indices || from == to) return
        val items = rows.mapIndexed { i, row -> PriorityOrder.Item(i.toLong(), row.priority) }
        val changes = PriorityOrder.move(items, from, to)
        command {
            changes.forEach { (index, priority) ->
                rows[index.toInt()].ids.forEach { manager.setPriority(JobId(it), priority) }
            }
        }
    }

    private fun command(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val CONFIRM_ABOVE_PERCENT = 50
    }
}
