package io.loadify.core.model.common

/**
 * Identity of the running build, provided by the app module from `BuildConfig`.
 *
 * @property versionName e.g. "1.4.2", or "1.0.0-local" for builds made outside CI.
 * @property versionCode `10000 × major + 100 × minor + patch`, the value Android compares on update.
 * @property applicationId the package name updates must carry.
 * @property releasesRepo `owner/name` of the GitHub repository that publishes releases.
 */
data class AppBuildInfo(
    val versionName: String,
    val versionCode: Int,
    val applicationId: String,
    val releasesRepo: String,
) {
    /** The page people can always update from by hand. */
    val releasesPageUrl: String get() = "https://github.com/$releasesRepo/releases/latest"
}
