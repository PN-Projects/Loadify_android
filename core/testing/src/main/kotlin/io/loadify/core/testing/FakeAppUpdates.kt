package io.loadify.core.testing

import android.content.Intent
import io.loadify.core.update.AppRelease
import io.loadify.core.update.AppUpdates
import io.loadify.core.update.UpdateState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow

/** [AppUpdates] whose state tests set directly; commands are recorded by name. */
class FakeAppUpdates(initial: UpdateState = UpdateState.Idle) : AppUpdates {
    val current = MutableStateFlow(initial)
    val calls = mutableListOf<String>()
    private val promptChannel = Channel<AppRelease>(Channel.BUFFERED)
    private val confirmChannel = Channel<Intent>(Channel.BUFFERED)

    override val state: StateFlow<UpdateState> = current
    override val prompts: Flow<AppRelease> = promptChannel.receiveAsFlow()
    override val installConfirmations: Flow<Intent> = confirmChannel.receiveAsFlow()
    override val releasesPageUrl: String = "https://github.com/o/r/releases/latest"

    fun prompt(release: AppRelease) {
        promptChannel.trySend(release)
    }

    fun confirm(intent: Intent) {
        confirmChannel.trySend(intent)
    }

    override fun checkAutomatically() {
        calls += "checkAutomatically"
    }

    override fun checkNow() {
        calls += "checkNow"
    }

    override fun reopenPrompt() {
        calls += "reopenPrompt"
    }

    override fun update() {
        calls += "update"
    }

    override fun later() {
        calls += "later"
    }

    override fun cancel() {
        calls += "cancel"
    }

    override fun onAppResumed() {
        calls += "onAppResumed"
    }

    override fun installPermissionSettings(): Intent = Intent("permission")
}
