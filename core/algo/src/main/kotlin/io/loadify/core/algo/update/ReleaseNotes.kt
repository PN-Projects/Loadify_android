package io.loadify.core.algo.update

/**
 * Turns GitHub's generated release notes into short plain lines for the update prompt.
 *
 * Takes the bullet items (`* ` or `- `) of the notes, drops the `by @user in <PR link>` suffix
 * and the Conventional Commits prefix (`feat(ui): `), and capitalises. Tables, headings, links
 * and "New Contributors" are not changes and are skipped. O(L) in the notes length.
 */
object ReleaseNotes {
    private val BULLET = Regex("""^\s*[*-]\s+(.+)$""")
    private val ATTRIBUTION = Regex("""\s+by\s+@[\w-]+(?:\[bot])?\s+in\s+\S+\s*$""")
    private val CONVENTIONAL = Regex("""^[a-z]+(?:\([^)]*\))?!?:\s*""")
    private val SECTION = Regex("""^\s*#+\s*(.*)$""")
    private const val SKIPPED_SECTION = "new contributors"

    fun highlights(notes: String, max: Int = 8): List<String> {
        val out = ArrayList<String>()
        var skipping = false
        for (line in notes.lineSequence()) {
            val heading = SECTION.matchEntire(line)
            if (heading != null) {
                skipping = heading.groupValues[1].trim().lowercase() == SKIPPED_SECTION
            } else if (!skipping) {
                itemOf(line)?.let(out::add)
            }
            if (out.size == max) break
        }
        return out
    }

    /** A bullet line as plain text, or null when the line is not a (non-empty) change item. */
    private fun itemOf(line: String): String? {
        val item = BULLET.matchEntire(line)?.groupValues?.get(1) ?: return null
        val text = item.replace(ATTRIBUTION, "").replace(CONVENTIONAL, "").trim()
        return text.takeIf { it.isNotEmpty() }?.replaceFirstChar { it.uppercaseChar() }
    }
}
