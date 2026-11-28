package io.loadify.core.ui.platform

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.File

/**
 * Opening and sharing saved files. Content URIs (MediaStore, SAF) are passed with a
 * one-shot read grant; legacy `file://` paths (Android 8–9) are converted through the app's
 * FileProvider, because exposing raw file URIs to other apps is forbidden since Android 7.
 * Every call returns false instead of throwing when no app can handle the file.
 */
object MediaIntents {
    /** Must match the `<provider>` authority in the app manifest. */
    fun authority(context: Context): String = "${context.packageName}.files"

    fun open(context: Context, uri: String, mime: String?): Boolean {
        val shareable = shareableUri(context, uri) ?: return false
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(shareable, mime ?: context.contentResolver.getType(shareable) ?: "*/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return start(context, Intent.createChooser(view, null))
    }

    fun share(context: Context, uri: String, mime: String?): Boolean {
        val shareable = shareableUri(context, uri) ?: return false
        val send = Intent(Intent.ACTION_SEND)
            .setType(mime ?: "*/*")
            .putExtra(Intent.EXTRA_STREAM, shareable)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // ClipData carries the grant to the chooser's target on every API level.
        send.clipData = ClipData.newRawUri(null, shareable)
        return start(context, Intent.createChooser(send, null))
    }

    /**
     * Plays a remote preview stream in the user's video player (Options play glyph). Only https
     * stream URLs the engine reported are passed on, and only on an explicit tap.
     */
    fun openStream(context: Context, url: String): Boolean {
        val uri = url.toUri().takeIf { it.scheme == "https" } ?: return false
        return start(context, Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/*"), null))
    }

    private fun shareableUri(context: Context, uri: String): Uri? {
        val parsed = uri.toUri()
        return when (parsed.scheme) {
            "content" -> parsed

            "file" -> parsed.path?.let { path ->
                try {
                    FileProvider.getUriForFile(context, authority(context), File(path))
                } catch (_: IllegalArgumentException) {
                    null // outside the provider's configured roots: never widen them to make it work
                }
            }

            else -> null
        }
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
