package io.loadify.core.download.internal

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.getSystemService
import dagger.hilt.android.AndroidEntryPoint
import io.loadify.core.algo.progress.IntervalGate
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.common.Clock
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps the process alive while downloads run: `dataSync` foreground service with the
 * aggregate notification (≤ 1 Hz), a partial wake lock only while something runs, and a 10 s idle
 * grace before stopping. Jobs themselves belong to [DownloadCoordinator]; this is only the shell.
 */
@AndroidEntryPoint
internal class DownloadService : Service() {
    @Inject lateinit var coordinator: DownloadCoordinator

    @Inject lateinit var bus: ProgressBus

    @Inject lateinit var notifier: Notifier

    @Inject lateinit var dispatchers: AppDispatchers

    @Inject lateinit var clock: Clock

    @Inject lateinit var logger: AppLogger

    private lateinit var scope: CoroutineScope
    private var wakeLock: PowerManager.WakeLock? = null
    private val notificationGate = IntervalGate(NOTIFY_INTERVAL_NANOS)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        scope = CoroutineScope(SupervisorJob() + dispatchers.main)
        ServiceCompat.startForeground(
            this,
            AndroidNotifier.ONGOING_ID,
            notifier.ongoing(
                OngoingSummary(running = 0, queued = 0, bytesPerSec = 0.0, downloadedBytes = 0, totalBytes = null),
            ),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        scope.launch {
            combine(coordinator.state, bus.all) { state, live -> state to live }.collect { (state, live) ->
                holdWakeLock(state.running.isNotEmpty())
                if (notificationGate.tryPass(clock.monotonicNanos())) {
                    val progress = live.values
                    notifier.updateOngoing(
                        OngoingSummary(
                            running = state.running.size,
                            queued = state.queued,
                            bytesPerSec = progress.sumOf { it.speedBytesPerSec ?: 0.0 },
                            downloadedBytes = progress.sumOf { it.downloadedBytes },
                            totalBytes = progress.takeIf { p -> p.isNotEmpty() && p.all { it.totalBytes != null } }
                                ?.sumOf { it.totalBytes ?: 0 },
                        ),
                    )
                }
            }
        }
        scope.launch {
            coordinator.state.collectLatest { state ->
                if (state.idle) {
                    delay(IDLE_GRACE_MS)
                    stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    /** Android 15+: the dataSync budget ran out. Checkpoint by interrupting jobs, tell the user, stop. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        logger.warn(TAG, "foreground service timeout ($fgsType); interrupting downloads")
        scope.launch {
            coordinator.interruptAll(CancelReason.SYSTEM_TIMEOUT)
            notifier.pausedBySystem()
            stopSelf()
        }
    }

    override fun onDestroy() {
        holdWakeLock(false)
        notifier.clearOngoing()
        scope.cancel()
        super.onDestroy()
    }

    private fun holdWakeLock(hold: Boolean) {
        val current = wakeLock
        if (hold && current == null) {
            wakeLock = getSystemService<PowerManager>()
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
                ?.apply {
                    setReferenceCounted(false)
                    acquire(MAX_WAKE_LOCK_MS)
                }
        } else if (!hold && current != null) {
            if (current.isHeld) current.release()
            wakeLock = null
        }
    }

    private companion object {
        const val TAG = "DownloadService"
        const val WAKE_LOCK_TAG = "Loadify:downloads"
        const val IDLE_GRACE_MS = 10_000L
        const val NOTIFY_INTERVAL_NANOS = 1_000_000_000L

        /** Safety cap; renewed whenever the state flips back to running. */
        const val MAX_WAKE_LOCK_MS = 60L * 60 * 1000
    }
}
