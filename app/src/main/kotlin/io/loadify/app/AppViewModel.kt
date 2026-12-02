package io.loadify.app

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.download.DownloadManager
import io.loadify.core.model.download.JobStatus
import io.loadify.core.update.AppUpdates
import io.loadify.core.update.UpdateState
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * App-level state: the Active tab's dot, incoming share/notification intents (buffered until the
 * navigation graph is ready), the one-time notification rationale, and the app-update prompt.
 */
@HiltViewModel
class AppViewModel @Inject constructor(
    manager: DownloadManager,
    private val settings: SettingsRepository,
    private val updates: AppUpdates,
) : ViewModel() {
    /** True while anything is queued or running: the Active tab shows a dot. */
    val busy: StateFlow<Boolean> = manager.observeActive()
        .map { jobs -> jobs.any { it.job.status == JobStatus.QUEUED || it.job.status.isInFlight } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    private val incoming = Channel<Incoming>(Channel.BUFFERED)
    val links: Flow<Incoming> = incoming.receiveAsFlow()

    private val prompt = MutableStateFlow(false)
    val notificationPrompt: StateFlow<Boolean> = prompt.asStateFlow()

    fun onIncoming(value: Incoming?) {
        value?.let(incoming::trySend)
    }

    /**
     * After the first queued download, explain notifications once if they are off (Android 13+).
     * [granted] comes from the UI, which owns the permission check.
     */
    fun onQueued(needsPermission: Boolean) {
        if (!needsPermission) return
        viewModelScope.launch {
            if (!settings.settings.first().notificationPromptShown) prompt.value = true
        }
    }

    /** Either answer ("Allow" or "Not now") means the rationale is never shown again. */
    fun onPromptAnswered() {
        prompt.value = false
        viewModelScope.launch { settings.update { it.copy(notificationPromptShown = true) } }
    }

    /** The update pipeline, shown in the update sheet. */
    val update: StateFlow<UpdateState> = updates.state

    private val updateSheetVisible = MutableStateFlow(false)
    val updateSheet: StateFlow<Boolean> = updateSheetVisible.asStateFlow()

    /** Android's install confirmation, to be started by the activity. */
    val installConfirmations: Flow<Intent> = updates.installConfirmations

    val releasesPageUrl: String get() = updates.releasesPageUrl

    init {
        viewModelScope.launch { updates.prompts.collect { updateSheetVisible.value = true } }
        updates.checkAutomatically()
    }

    fun onUpdate() = updates.update()

    fun onCancelUpdate() = updates.cancel()

    /** "Later", or the sheet closed without updating: no automatic prompt for this release for a while. */
    fun onUpdateSheetClosed() {
        updateSheetVisible.value = false
        if (update.value is UpdateState.Available) updates.later()
    }

    /** Hides the sheet without snoozing (download continues, or the person went to GitHub). */
    fun onHideUpdateSheet() {
        updateSheetVisible.value = false
    }

    fun onResumed() = updates.onAppResumed()

    fun installPermissionSettings(): Intent = updates.installPermissionSettings()

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
