package io.loadify.core.update

/**
 * A published release newer than the running app.
 *
 * @property version `MAJOR.MINOR.PATCH`, without the tag's `v`.
 * @property versionCode the versionCode the release's APKs must carry.
 * @property notes release notes as published (plain text / Markdown), capped in length.
 * @property highlights the notes' change items as short plain lines, for the prompt.
 * @property pageUrl the release's GitHub page; always offered as the manual way to update.
 * @property apk the APK for this phone, or null when the release ships none for its ABIs.
 * @property checksumsUrl the release's `SHA256SUMS.txt`, when published.
 */
data class AppRelease(
    val version: String,
    val versionCode: Int,
    val notes: String,
    val highlights: List<String>,
    val pageUrl: String,
    val apk: ReleaseApk?,
    val checksumsUrl: String?,
)
