package io.loadify.core.update

/**
 * The APK of a release that fits this phone.
 *
 * @property name asset file name, `Loadify-<version>-<abi>.apk`.
 * @property downloadUrl HTTPS URL on GitHub; redirects stay on GitHub's release hosts.
 * @property sizeBytes size GitHub reports; the download must match it exactly.
 * @property sha256 lowercase hex SHA-256 GitHub reports for the asset, when it does.
 */
data class ReleaseApk(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String?,
)
