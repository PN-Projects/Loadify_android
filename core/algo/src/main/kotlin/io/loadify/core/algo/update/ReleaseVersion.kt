package io.loadify.core.algo.update

/**
 * A release version `MAJOR.MINOR.PATCH` as published by the release pipeline (tags `vX.Y.Z`).
 * Minor and patch are 0..99, so [versionCode] is strictly increasing with the version, which is
 * what Android compares when installing an update.
 */
data class ReleaseVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<ReleaseVersion> {
    init {
        require(major in 0..MAX_MAJOR && minor in 0 until PART_LIMIT && patch in 0 until PART_LIMIT) {
            "version out of range: $major.$minor.$patch"
        }
    }

    /** `10000 × major + 100 × minor + patch`; identical to the build's versionCode rule. O(1). */
    val versionCode: Int get() = major * MAJOR_FACTOR + minor * PART_LIMIT + patch

    override fun compareTo(other: ReleaseVersion): Int = versionCode.compareTo(other.versionCode)

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private const val PART_LIMIT = 100
        private const val MAJOR_FACTOR = 10_000
        private const val MAX_MAJOR = 200_000
        private val TAG = Regex("""v?(\d{1,6})\.(\d{1,2})\.(\d{1,2})""")

        /**
         * Parses a release tag (`v1.4.2` or `1.4.2`). Anything else (pre-release suffixes, four
         * parts, out-of-range numbers) is not a release and yields null. Never throws. O(L).
         */
        fun parseTag(tag: String): ReleaseVersion? {
            val m = TAG.matchEntire(tag.trim()) ?: return null
            val (major, minor, patch) = m.destructured
            return runCatching { ReleaseVersion(major.toInt(), minor.toInt(), patch.toInt()) }.getOrNull()
        }
    }
}
