package io.loadify.core.engine.internal

import java.io.File
import java.io.IOException
import javax.inject.Inject

/**
 * Kills engine child processes (FFmpeg, aria2c) that would otherwise outlive a cancelled yt-dlp.
 *
 * youtubedl-android's `destroyProcessById` kills only the Python process (its `pstree` call is
 * given the request id, not a PID), so children are found here by a marker in their command line
 * (the job's staging path, which every child receives as an output path).
 *
 * Only this app's own processes are visible in /proc on Android, so nothing else can be touched.
 * O(P) over visible processes.
 */
internal class ProcessReaper @Inject constructor() {

    /** @return how many processes were signalled. */
    fun reap(marker: String, killer: (Int) -> Unit = android.os.Process::killProcess): Int {
        if (marker.isBlank()) return 0
        val self = android.os.Process.myPid()
        val victims = File(PROC).listFiles { f -> f.isDirectory && f.name.all(Char::isDigit) }.orEmpty()
            .asSequence()
            .mapNotNull { dir -> dir.name.toIntOrNull()?.let { pid -> pid to dir } }
            .filter { (pid, dir) -> pid != self && readCmdline(dir)?.contains(marker) == true }
            .map { it.first }
            .toList()
        victims.forEach(killer)
        return victims.size
    }

    /**
     * Arguments in /proc/<pid>/cmdline are NUL-separated. Returns null when the process exited
     * between listing and reading: an expected race whose only correct handling is to skip it.
     */
    @Suppress("SwallowedException")
    private fun readCmdline(dir: File): String? = try {
        String(File(dir, "cmdline").readBytes(), Charsets.UTF_8).replace(NUL, ' ')
    } catch (e: IOException) {
        null
    }

    private companion object {
        const val PROC = "/proc"
        const val NUL = '\u0000'
    }
}
