package io.loadify.core.data.logging

import android.content.Context
import android.os.Build
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.outcomeOf
import java.io.FileNotFoundException
import javax.inject.Inject
import kotlinx.coroutines.withContext

/** "Export logs": copies the local log to a file the user picked. Never automatic. */
interface LogExporter {
    suspend fun export(targetUri: String): Outcome<Unit, AppError>
}

/**
 * Writes a short header (Android version, lines lost) and the log files oldest first. The log
 * holds already-redacted text only, so nothing is filtered again here.
 */
internal class FileLogExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val logger: RingFileLogger,
    private val dispatchers: AppDispatchers,
) : LogExporter {
    override suspend fun export(targetUri: String): Outcome<Unit, AppError> = withContext(dispatchers.io) {
        outcomeOf({ AppError.DestInvalid(it) }) {
            val out = context.contentResolver.openOutputStream(targetUri.toUri(), "wt")
                ?: throw FileNotFoundException("no stream for the chosen file")
            out.bufferedWriter().use { writer ->
                writer.append("Loadify log · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    .append(" · lines lost: ${logger.droppedLines}\n\n")
                logger.files.asReversed().forEach { file -> file.bufferedReader().use { it.copyTo(writer) } }
            }
            Unit
        }
    }
}
