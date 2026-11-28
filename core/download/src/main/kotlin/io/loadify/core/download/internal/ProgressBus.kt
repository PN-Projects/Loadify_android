package io.loadify.core.download.internal

import io.loadify.core.model.download.JobId
import io.loadify.core.model.download.Progress
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory live progress: high-frequency updates never touch Room. The map holds
 * only running jobs (≤ 4), so the copy-on-write update is O(1) in practice and every observer sees
 * a consistent snapshot. Room is checkpointed separately and throttled.
 */
@Singleton
internal class ProgressBus @Inject constructor() {
    private val state = MutableStateFlow<Map<JobId, Progress>>(emptyMap())

    val all: StateFlow<Map<JobId, Progress>> = state.asStateFlow()

    fun update(id: JobId, progress: Progress) = state.update { it + (id to progress) }

    fun clear(id: JobId) = state.update { it - id }
}
