package io.loadify.core.algo.update

/**
 * Release-asset rules shared by the in-app updater and its tests. The release pipeline names
 * APKs `Loadify-<version>-<abi>.apk` and publishes their SHA-256 in `SHA256SUMS.txt`.
 */
object ReleaseAssets {
    const val CHECKSUMS = "SHA256SUMS.txt"
    private val SHA256_HEX = Regex("[0-9a-fA-F]{64}")

    fun apkName(version: ReleaseVersion, abi: String): String = "Loadify-$version-$abi.apk"

    /**
     * The APK for this device: the first of [supportedAbis] (the device's preference order,
     * `Build.SUPPORTED_ABIS`) that the release ships. Null when none fits, so the caller can offer
     * the releases page instead of installing a wrong build. O(a + n) with a hash set.
     */
    fun pickApk(assetNames: Collection<String>, version: ReleaseVersion, supportedAbis: List<String>): String? {
        val available = assetNames.toHashSet()
        return supportedAbis.asSequence().map { apkName(version, it) }.firstOrNull { it in available }
    }

    /**
     * Parses a `sha256sum` listing (`<hex>  <name>` or `<hex> *<name>`) into name → lowercase hex.
     * Malformed lines are skipped. A name listed twice with different hashes is ambiguous and is
     * dropped entirely, so it can never be "verified". O(L).
     */
    fun parseChecksums(text: String): Map<String, String> {
        val out = HashMap<String, String>()
        val conflicted = HashSet<String>()
        for (line in text.lineSequence()) {
            val (name, hash) = checksumLine(line) ?: continue
            val previous = out.putIfAbsent(name, hash)
            if (previous != null && previous != hash) conflicted += name
        }
        conflicted.forEach(out::remove)
        return out
    }

    /** `<hex>  <name>` or `<hex> *<name>` → (name, lowercase hex); null for anything else. O(L). */
    private fun checksumLine(raw: String): Pair<String, String>? {
        val line = raw.trim()
        val space = line.indexOf(' ')
        if (space <= 0) return null
        val hash = line.substring(0, space)
        val name = line.substring(space).trimStart().removePrefix("*").trim()
        return if (SHA256_HEX.matches(hash) && name.isNotEmpty()) name to hash.lowercase() else null
    }

    /** Normalises a GitHub asset `digest` (`sha256:<hex>`) to lowercase hex, or null. */
    fun digestSha256(digest: String?): String? {
        val hex = digest?.removePrefix("sha256:") ?: return null
        return hex.takeIf { digest.startsWith("sha256:") && SHA256_HEX.matches(it) }?.lowercase()
    }
}
