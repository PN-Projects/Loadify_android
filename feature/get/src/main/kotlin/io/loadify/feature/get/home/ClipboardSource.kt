package io.loadify.feature.get.home

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.textclassifier.TextClassifier
import androidx.core.content.getSystemService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Clipboard text for the Get screen. Called only while the Get screen is resumed and focused. */
interface ClipboardSource {
    /**
     * Text on the clipboard, or null. [explicit] is true for the Paste button (the user asked);
     * false for the passive "Link on clipboard" suggestion, which reads less aggressively.
     */
    fun readText(explicit: Boolean): String?
}

/**
 * Privacy rules: never read in the background (callers guarantee foreground +
 * window focus, which Android 10+ also enforces); skip clips the source app marked sensitive
 * (passwords, Android 13+); for the passive suggestion, skip clips the system already classified
 * as containing no URL (Android 12+), which avoids reading them at all.
 */
internal class AndroidClipboardSource @Inject constructor(
    @ApplicationContext context: Context,
) : ClipboardSource {
    private val manager: ClipboardManager? = context.getSystemService()

    override fun readText(explicit: Boolean): String? {
        val cm = manager ?: return null
        if (!cm.hasPrimaryClip()) return null
        val description = cm.primaryClipDescription ?: return null
        if (!description.hasText() || description.isSensitive()) return null
        if (!explicit && description.knownToHaveNoUrl()) return null
        val item = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0) ?: return null
        // Plain text or a URI only; coerceToText could open a content stream, which is never needed here.
        return (item.text?.toString() ?: item.uri?.toString())?.take(MAX_CHARS)
    }

    private fun ClipDescription.hasText(): Boolean =
        hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
            hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML) ||
            hasMimeType(ClipDescription.MIMETYPE_TEXT_URILIST)

    private fun ClipDescription.isSensitive(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true

    private fun ClipDescription.knownToHaveNoUrl(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            classificationStatus == ClipDescription.CLASSIFICATION_COMPLETE &&
            getConfidenceScore(TextClassifier.TYPE_URL) <= 0f

    private companion object {
        /** Long pastes are scanned for links; anything past this is never a single URL batch. */
        const val MAX_CHARS = 64 * 1024
    }
}
