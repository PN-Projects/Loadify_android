package io.loadify.core.model.settings

/**
 * Output name presets. [ytDlpTemplate] is passed to `-o` with `.%(ext)s` appended;
 * `.150B` caps the title at 150 bytes so names stay within filesystem limits.
 */
enum class FilenameTemplate(val label: String, val ytDlpTemplate: String) {
    TITLE("Title", "%(title).150B"),
    TITLE_ID("Title + ID", "%(title).130B [%(id)s]"),
    UPLOADER_TITLE("Uploader - Title", "%(uploader).60B - %(title).90B"),
}
