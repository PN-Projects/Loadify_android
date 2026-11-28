package io.loadify.core.testing

import io.loadify.core.engine.DownloadRequest
import io.loadify.core.engine.EngineEvent
import io.loadify.core.engine.ProbeData
import io.loadify.core.engine.ProbeOptions
import io.loadify.core.engine.YtDlpEngine
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.settings.EngineChannel
import io.loadify.core.model.settings.EngineVersion
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow

/**
 * Scriptable [YtDlpEngine] for tests. Probes are answered by [probeHandler]; downloads
 * run [downloadHandler]; every call is recorded so tests can assert on order and arguments.
 */
class FakeEngine(
    var probeHandler: suspend (url: String, options: ProbeOptions) -> Outcome<ProbeData, AppError> =
        { _, _ -> Outcome.Err(AppError.UnsupportedUrl()) },
    /** Each call returns the flow for one engine process; tests can suspend mid-flight to pause/cancel. */
    var downloadHandler: (DownloadRequest) -> Flow<EngineEvent> = { emptyFlow() },
    var updateResult: Outcome<EngineVersion, AppError> =
        Outcome.Ok(EngineVersion(previous = "2026.01.01", current = "2026.11.20", updated = true)),
    var busy: Boolean = false,
    var installedVersion: String? = "2026.01.01",
) : YtDlpEngine {
    val probeCalls = CopyOnWriteArrayList<Pair<String, ProbeOptions>>()
    val downloadCalls = CopyOnWriteArrayList<DownloadRequest>()
    val cancelCalls = CopyOnWriteArrayList<String>()
    val updateCalls = CopyOnWriteArrayList<EngineChannel>()

    override suspend fun init(): Outcome<Unit, AppError> = Outcome.Ok(Unit)

    override suspend fun probe(url: String, options: ProbeOptions): Outcome<ProbeData, AppError> {
        probeCalls += url to options
        return probeHandler(url, options)
    }

    override fun download(request: DownloadRequest): Flow<EngineEvent> = flow {
        downloadCalls += request
        emitAll(downloadHandler(request))
    }

    override suspend fun cancel(processId: String) {
        cancelCalls += processId
    }

    override suspend fun update(channel: EngineChannel): Outcome<EngineVersion, AppError> {
        updateCalls += channel
        return updateResult
    }

    override suspend fun version(): String? = installedVersion

    override fun isBusy(): Boolean = busy
}
